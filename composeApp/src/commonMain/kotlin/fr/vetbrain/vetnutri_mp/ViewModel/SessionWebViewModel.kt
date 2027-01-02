package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Cas.ArriveeCas
import fr.vetbrain.vetnutri_mp.Cas.DeplacementFiche
import fr.vetbrain.vetnutri_mp.Compte.ClientCompte
import fr.vetbrain.vetnutri_mp.Compte.ConnexionExterne
import fr.vetbrain.vetnutri_mp.Compte.InscriptionExterne
import fr.vetbrain.vetnutri_mp.Compte.ResultatConnexionExterne
import fr.vetbrain.vetnutri_mp.Compte.TypeCompte
import fr.vetbrain.vetnutri_mp.Compte.VERSION_CONDITIONS
import fr.vetbrain.vetnutri_mp.EnLigne.ClientApiEnLigne
import fr.vetbrain.vetnutri_mp.EnLigne.MagasinEnLigne
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.ChangementEnvoye
import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.Sync.ProfilApi
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.PreuveDeTravail
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Étapes de la version web : connexion, choix de l'espace, espace ouvert. */
sealed class EtatSessionWeb {
    /** Recherche d'une session déjà ouverte dans le navigateur. */
    data object Demarrage : EtatSessionWeb()

    /** Page de connexion ; [totpDemande] : le serveur attend aussi un code. */
    data class Connexion(
            val totpDemande: Boolean = false,
            val erreur: String? = null,
            val enCours: Boolean = false,
            /** Information (inscription envoyée, compte supprimé). */
            val info: String? = null
    ) : EtatSessionWeb()

    /**
     * Retour d'une connexion par Google ou Apple (ticket de l'ancre de la page) : code de double
     * authentification ou formulaire d'inscription si le serveur les demande.
     */
    data class ConnexionExterne(
            val totpDemande: Boolean = false,
            /** Aucun compte n'utilise l'adresse du fournisseur : formulaire d'inscription. */
            val inscription: ResultatConnexionExterne.InscriptionRequise? = null,
            val erreur: String? = null,
            val enCours: Boolean = false
    ) : EtatSessionWeb()

    /** Création d'un compte (case des conditions d'utilisation obligatoire). */
    data class Inscription(
            val erreur: String? = null,
            val enCours: Boolean = false
    ) : EtatSessionWeb()

    /** Compte connecté, sans espace ouvert : choix parmi ceux du [profil]. */
    data class ChoixEspace(
            val profil: ProfilApi,
            val erreur: String? = null,
            val enCours: Boolean = false
    ) : EtatSessionWeb()

    /** Application ouverte sur un espace du compte. */
    data class EspaceOuvert(val profil: ProfilApi, val espace: EspaceApi) : EtatSessionWeb()
}

/**
 * Session de la version web : reprise de la session du navigateur (`GET /auth/me`), connexion
 * (code de double authentification si le serveur le demande), choix de l'espace puis lecture de
 * ses données en mémoire ([MagasinEnLigne.charger]). Rien n'est gardé sur le poste : un
 * rechargement de la page relit tout depuis le serveur.
 */
class SessionWebViewModel(
        private val api: ClientApiEnLigne,
        private val magasin: MagasinEnLigne,
        dispatcher: CoroutineDispatcher = AppDispatchers.Main,
        /** Oubli de ce qui appartient au compte (préférences du praticien), en fin de session. */
        private val finDeSession: suspend () -> Unit = {}
) : ViewModel(porteeViewModel(dispatcher)) {

    /** Compte de la session ouverte (une connexion par un autre compte oublie celle d'avant). */
    private var compte: String? = null

    /** Oublie le compte et ses préférences ; un oubli qui échoue n'empêche pas de fermer la session. */
    private suspend fun terminerSession() {
        compte = null
        try {
            finDeSession()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w("SessionWebViewModel", "Fin de session incomplète : ${e.message}")
        }
    }

    private val _etat = MutableStateFlow<EtatSessionWeb>(EtatSessionWeb.Demarrage)
    val etat: StateFlow<EtatSessionWeb> = _etat.asStateFlow()

    private val _rappelConditions = MutableStateFlow(false)

    /**
     * Vrai quand le compte n'a pas accepté la version publiée des conditions d'utilisation
     * (compte antérieur à la 3.4.0, nouvelle version) : la page le rappelle à l'ouverture.
     */
    val rappelConditions: StateFlow<Boolean> = _rappelConditions.asStateFlow()

    init {
        // Session expirée ou fermée ailleurs pendant qu'un espace est ouvert : retour à la
        // connexion, données de l'espace oubliées (au lieu de « Connexion requise » à chaque essai).
        viewModelScope.launch {
            api.sessionPerdue.collect { perdue ->
                val courant = _etat.value
                if (perdue && (courant is EtatSessionWeb.EspaceOuvert || courant is EtatSessionWeb.ChoixEspace)) {
                    magasin.vider()
                    terminerSession()
                    _etat.value = EtatSessionWeb.Connexion(erreur = translate("web.session.expiree"))
                }
            }
        }
    }

    private val _fournisseurs = MutableStateFlow<List<String>>(emptyList())

    /** Fournisseurs d'identité proposés par le serveur (boutons « Continuer avec Google / Apple »). */
    val fournisseurs: StateFlow<List<String>> = _fournisseurs.asStateFlow()

    private var fournisseursCharges = false

    /** Le serveur ne reconnaît plus la session : il faut se reconnecter. */
    private val Exception.sessionPerdue: Boolean
        get() = (this as? ApiException)?.authentificationRequise == true

    /**
     * Lit une fois les fournisseurs d'identité du serveur, à l'affichage du formulaire de connexion
     * (un serveur qui ne les connaît pas : aucun bouton).
     */
    fun chargerFournisseurs() {
        if (fournisseursCharges) return
        fournisseursCharges = true
        viewModelScope.launch {
            try {
                _fournisseurs.value = api.fournisseursExternes()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                fournisseursCharges = false
                AppLog.d("SessionWebViewModel", "Fournisseurs d'identité inconnus : ${e.message}")
            }
        }
    }

    /** Ticket d'une connexion par Google ou Apple, rendu par le serveur dans l'ancre de la page. */
    private var ticketExterne: String? = null

    /**
     * Reprend la session ouverte dans ce navigateur, sinon affiche la connexion. [ticketExterne] :
     * retour d'une connexion par Google ou Apple ; [erreurExterne] : code d'erreur de ce retour.
     */
    fun demarrer(ticketExterne: String? = null, erreurExterne: String? = null) {
        if (ticketExterne != null) {
            this.ticketExterne = ticketExterne
            _etat.value = EtatSessionWeb.ConnexionExterne()
            terminerConnexionExterne()
            return
        }
        viewModelScope.launch {
            _etat.value = if (erreurExterne != null) {
                EtatSessionWeb.Connexion(erreur = messageErreurExterne(erreurExterne))
            } else try {
                apresConnexion(api.profil())
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.d("SessionWebViewModel", "Pas de session à reprendre : ${e.message}")
                // Pas de session : connexion sans message ; serveur injoignable ou en erreur : dit.
                EtatSessionWeb.Connexion(erreur = if (e.sessionPerdue) null else e.message)
            }
        }
    }

    /** Connexion par adresse et mot de passe ; [codeTotp] n'est envoyé que si le serveur l'a demandé. */
    fun connecter(email: String, motDePasse: String, codeTotp: String) {
        val courant = _etat.value as? EtatSessionWeb.Connexion ?: EtatSessionWeb.Connexion()
        if (courant.enCours) return
        if (email.isBlank() || motDePasse.isEmpty()) {
            _etat.value = courant.copy(erreur = translate("web.connexion.champsManquants"))
            return
        }
        _etat.value = courant.copy(enCours = true, erreur = null)
        viewModelScope.launch {
            _etat.value = try {
                apresConnexion(api.connecter(email, motDePasse, codeTotp.takeIf { courant.totpDemande }))
            } catch (e: ApiException) {
                if (e.code == "totp_required") EtatSessionWeb.Connexion(totpDemande = true)
                else courant.copy(
                        enCours = false, erreur = e.message,
                        totpDemande = courant.totpDemande || e.code == "invalid_totp"
                )
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                courant.copy(enCours = false, erreur = e.message ?: translate("web.connexion.impossible"))
            }
        }
    }

    /** Renonce au code demandé par le serveur : retour à l'adresse et au mot de passe. */
    fun changerDeCompte() {
        val courant = _etat.value as? EtatSessionWeb.Connexion ?: return
        if (courant.totpDemande && !courant.enCours) _etat.value = EtatSessionWeb.Connexion()
    }

    /**
     * Termine la connexion par Google ou Apple : [codeTotp] si le serveur l'a demandé,
     * [inscription] si aucun compte n'utilise l'adresse du fournisseur.
     */
    fun terminerConnexionExterne(codeTotp: String = "", inscription: InscriptionExterne? = null) {
        val ticket = ticketExterne ?: return
        val courant = _etat.value as? EtatSessionWeb.ConnexionExterne ?: EtatSessionWeb.ConnexionExterne()
        if (courant.enCours) return
        inscription?.manque()?.let {
            _etat.value = courant.copy(erreur = translate(it))
            return
        }
        _etat.value = courant.copy(enCours = true, erreur = null)
        viewModelScope.launch {
            val corps = ConnexionExterne.corpsFin(
                    ticket = ticket, codeTotp = codeTotp.takeIf { courant.totpDemande }, inscription = inscription
            )
            _etat.value = try {
                val profil = api.terminerConnexionExterne(corps)
                ticketExterne = null
                apresConnexion(profil)
            } catch (e: ApiException) {
                when (val r = ConnexionExterne.resultat(e)) {
                    is ResultatConnexionExterne.CodeRequis ->
                        courant.copy(totpDemande = true, enCours = false, erreur = null)
                    is ResultatConnexionExterne.InscriptionRequise ->
                        courant.copy(inscription = r, enCours = false, erreur = null)
                    is ResultatConnexionExterne.Erreur ->
                        if (r.definitive) {
                            ticketExterne = null
                            EtatSessionWeb.Connexion(erreur = r.message)
                        } else courant.copy(
                                enCours = false, erreur = r.message,
                                totpDemande = courant.totpDemande || e.code == "invalid_totp"
                        )
                    else -> courant.copy(enCours = false, erreur = e.message)
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                courant.copy(enCours = false, erreur = e.message ?: translate("web.connexion.impossible"))
            }
        }
    }

    /** Abandon de la connexion par Google ou Apple : retour à la connexion. */
    fun annulerConnexionExterne() {
        if (_etat.value !is EtatSessionWeb.ConnexionExterne) return
        ticketExterne = null
        _etat.value = EtatSessionWeb.Connexion()
    }

    private fun messageErreurExterne(code: String): String = translate(when (code) {
        "external_login_cancelled" -> "externe.erreur.annulee"
        "external_login_expired" -> "externe.erreur.expiree"
        "external_provider_unavailable" -> "externe.erreur.indisponible"
        else -> "externe.erreur.refusee"
    })

    /** Un seul espace : ouvert directement ; sinon l'utilisateur choisit. */
    private suspend fun apresConnexion(profil: ProfilApi): EtatSessionWeb {
        if (compte != null && compte != profil.user.id) terminerSession()
        compte = profil.user.id
        _rappelConditions.value = profil.terms?.upToDate == false
        val seul = profil.workspaces.singleOrNull() ?: return EtatSessionWeb.ChoixEspace(profil)
        return ouvrir(profil, seul)
    }

    /** Lit les données de l'espace ; en cas d'échec, retour au choix de l'espace (ou à la connexion). */
    private suspend fun ouvrir(profil: ProfilApi, espace: EspaceApi): EtatSessionWeb = try {
        magasin.charger(espace.id)
        EtatSessionWeb.EspaceOuvert(profil, espace)
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        if (e.sessionPerdue) EtatSessionWeb.Connexion(erreur = e.message)
        else EtatSessionWeb.ChoixEspace(profil, erreur = e.message ?: translate("web.espace.erreurLecture"))
    }

    /** Ouvre l'espace choisi ; un échec de lecture ramène au choix. */
    fun choisirEspace(espace: EspaceApi) {
        val courant = _etat.value as? EtatSessionWeb.ChoixEspace ?: return
        if (courant.enCours) return
        _etat.value = courant.copy(enCours = true, erreur = null)
        viewModelScope.launch { _etat.value = ouvrir(courant.profil, espace) }
    }

    private val _arriveeCas = MutableStateFlow<ArriveeCas?>(null)

    /** Cas reçu à ouvrir (ou duplicata à importer) après le passage à un autre espace ([ouvrirCasDansEspace]). */
    val arriveeCas: StateFlow<ArriveeCas?> = _arriveeCas

    /**
     * Passe à l'espace [espaceId] (espace des cas reçus du compte), puis y ouvre le cas [casId] ou y
     * importe le duplicata [deplacement] (gardé ici : les écrans de l'espace quitté sont recréés).
     */
    fun ouvrirCasDansEspace(espaceId: String, casId: String, deplacement: DeplacementFiche? = null) {
        val courant = _etat.value as? EtatSessionWeb.EspaceOuvert ?: return
        viewModelScope.launch {
            val profil = profilAJour(courant.profil) ?: return@launch
            val espace = profil.workspaces.firstOrNull { it.id == espaceId } ?: return@launch
            if (_etat.value !== courant) return@launch
            _arriveeCas.value = ArriveeCas(casId, deplacement)
            _etat.value = ouvrir(profil, espace)
        }
    }

    /** Le cas ([arriveeCas]) est ouvert ou importé : il n'est plus à prendre. */
    fun arriveePrise() {
        _arriveeCas.value = null
    }

    /**
     * Retire de son espace la fiche de départ d'un déplacement, sans y retourner : suppression de la
     * fiche animale (le serveur supprime ses consultations, rations et pesées avec elle), sur la
     * version lue au départ. null si c'est fait (ou déjà fait), sinon la raison montrée.
     */
    suspend fun retirerFicheDeDepart(d: DeplacementFiche): String? = try {
        val cle = buildJsonObject { put("uuid", d.animalId) }
        val suppression = ChangementEnvoye("ANIMALS", cle, d.version, deleted = true)
        val resultat = api.envoyer(d.depuisEspace, listOf(suppression)).results.firstOrNull()
        if (resultat == null || resultat.status == "applied") null
        else translate("cas.deplacer.departGarde", d.depuisNom)
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.w("SessionWebViewModel", "Fiche de départ non retirée : ${e.message}")
        translate("cas.deplacer.departGarde", d.depuisNom)
    }

    /**
     * Retour au choix de l'espace (les données de l'espace quitté restent en mémoire jusqu'au
     * suivant). La liste des espaces est relue : une école créée ou rejointe depuis la connexion
     * y figure.
     */
    fun changerEspace() {
        val courant = _etat.value as? EtatSessionWeb.EspaceOuvert ?: return
        viewModelScope.launch {
            val profil = profilAJour(courant.profil) ?: return@launch
            if (_etat.value === courant) _etat.value = EtatSessionWeb.ChoixEspace(profil)
        }
    }

    /** Profil relu (espaces du compte) ; l'ancien si la lecture échoue ; null si la session est perdue. */
    private suspend fun profilAJour(ancien: ProfilApi): ProfilApi? = try {
        api.profil().takeIf { it.user.id == ancien.user.id } ?: ancien
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        if (e.sessionPerdue) {
            _etat.value = EtatSessionWeb.Connexion(erreur = e.message)
            null
        } else {
            AppLog.d("SessionWebViewModel", "Espaces non relus : ${e.message}")
            ancien
        }
    }

    /** Relit les changements faits ailleurs (autre poste, application installée). */
    fun actualiser(apres: () -> Unit = {}) {
        viewModelScope.launch {
            try {
                magasin.rafraichir()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                if (e.sessionPerdue) _etat.value = EtatSessionWeb.Connexion(erreur = e.message)
                else UserErrors.report(e.message ?: translate("web.erreur.lecture"), e)
            }
            // Espaces du compte relus (école créée ou rejointe : « Changer d'espace » apparaît)
            (_etat.value as? EtatSessionWeb.EspaceOuvert)?.let { ouvert ->
                val profil = profilAJour(ouvert.profil)
                if (profil != null && _etat.value === ouvert) _etat.value = ouvert.copy(profil = profil)
            }
            apres()
        }
    }

    /**
     * Ferme la session sur le serveur. Si le serveur ne l'a pas fermée (réseau coupé, serveur
     * occupé), la page reste dans l'espace et le signale : le cookie de session, que la page ne
     * peut pas effacer, ouvrirait encore l'espace au prochain rechargement (poste partagé).
     */
    fun deconnecter() {
        viewModelScope.launch {
            if (api.deconnecter()) {
                magasin.vider()
                terminerSession()
                _etat.value = EtatSessionWeb.Connexion()
            } else {
                UserErrors.report(translate("web.deconnexion.impossible"))
            }
        }
    }

    /** Inscription ouverte par le lien d'un courriel d'invitation (un cas attend le compte). */
    private var inscriptionInvitee = false

    fun ouvrirInscription() = ouvrirInscription(depuisInvitation = false)

    /** Ouvre la création d'un compte ; [depuisInvitation] : par le lien d'un courriel d'invitation. */
    fun ouvrirInscription(depuisInvitation: Boolean) {
        if (_etat.value !is EtatSessionWeb.Connexion) return
        inscriptionInvitee = depuisInvitation
        _etat.value = EtatSessionWeb.Inscription()
        preparerPreuve()
    }

    /** Abandonne l'inscription et le calcul de sa preuve. */
    fun retourConnexion() {
        if (_etat.value !is EtatSessionWeb.Inscription) return
        preuveEnCours?.cancel()
        preuveEnCours = null
        _etat.value = EtatSessionWeb.Connexion()
    }

    /** Défi résolu : à présenter entre [pretA] (délai minimal du serveur) et [expireA]. */
    private class PreuveInscription(
            val defi: String,
            val solution: String,
            val pretA: TimeMark,
            val expireA: TimeMark
    )

    /** Défi demandé à l'ouverture du formulaire et résolu pendant que la personne le remplit. */
    private var preuveEnCours: Deferred<PreuveInscription?>? = null

    private fun preparerPreuve() {
        preuveEnCours?.cancel()
        preuveEnCours = viewModelScope.async { obtenirPreuve() }
    }

    /** Demande un défi au serveur et le résout ; null si le serveur n'en demande pas. */
    private suspend fun obtenirPreuve(): PreuveInscription? {
        val defi = api.defiInscription() ?: return null
        val recu = TimeSource.Monotonic.markNow()
        val solution = withContext(AppDispatchers.IO) {
            PreuveDeTravail.resoudre(defi.challenge, defi.difficulty)
        }
        return PreuveInscription(
                defi.challenge, solution,
                pretA = recu + (defi.minDelay + 1).seconds,
                expireA = recu + (defi.expiresIn - 30).coerceAtLeast(defi.minDelay + 2).seconds
        )
    }

    /** Preuve prête à l'envoi : celle préparée si elle vaut encore, sinon une nouvelle. */
    private suspend fun preuvePourEnvoi(nouvelle: Boolean = false): PreuveInscription? {
        val preparee = preuveEnCours.takeIf { !nouvelle }
        preuveEnCours = null
        var preuve = try {
            if (preparee == null || preparee.isCancelled) obtenirPreuve() else preparee.await()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            // Préparation échouée (réseau coupé à l'ouverture du formulaire) : nouvel essai maintenant.
            obtenirPreuve()
        }
        if (preuve != null && preuve.expireA.hasPassedNow()) preuve = obtenirPreuve()
        // Le serveur refuse un défi présenté trop tôt (un formulaire ne se remplit pas en une seconde).
        preuve?.pretA?.let { if (it.hasNotPassedNow()) delay(-it.elapsedNow()) }
        return preuve
    }

    /**
     * Inscription : la case des conditions d'utilisation doit être cochée (vérifié aussi par le
     * serveur, qui note la version acceptée). Le serveur répond de la même façon que l'adresse ait
     * déjà un compte ou non : son message est affiché sur l'écran de connexion.
     *
     * Défi anti-robot : la preuve de calcul préparée à l'ouverture du formulaire part avec
     * l'inscription ; refusée (expirée, déjà utilisée), une nouvelle est calculée et l'envoi
     * repart une fois. Un défi ne sert qu'une fois : après un refus du formulaire, le suivant
     * est préparé pendant que la personne corrige.
     */
    fun inscrire(
            email: String,
            motDePasse: String,
            nom: String,
            profession: String,
            numeroOrdre: String,
            cleInvitation: String,
            conditionsAcceptees: Boolean,
            ecole: String = ""
    ) {
        val courant = _etat.value as? EtatSessionWeb.Inscription ?: return
        if (courant.enCours) return
        val manque = when {
            email.isBlank() || motDePasse.isEmpty() || nom.isBlank() -> "web.inscription.champsManquants"
            profession == TypeCompte.ENSEIGNANT && ecole.isBlank() -> "profil.ecole.requise"
            !conditionsAcceptees -> "web.inscription.caseRequise"
            else -> null
        }
        if (manque != null) {
            _etat.value = courant.copy(erreur = translate(manque))
            return
        }
        _etat.value = courant.copy(enCours = true, erreur = null)
        viewModelScope.launch {
            suspend fun envoyer(preuve: PreuveInscription?) = api.inscrire(
                    email, motDePasse, nom, profession, numeroOrdre, cleInvitation, true,
                    VERSION_CONDITIONS, ecole, preuve?.defi, preuve?.solution
            )
            _etat.value = try {
                val message = try {
                    envoyer(preuvePourEnvoi())
                } catch (e: ApiException) {
                    if (e.code != "challenge_invalid" && e.code != "challenge_required") throw e
                    envoyer(preuvePourEnvoi(nouvelle = true))
                }
                // Invitation : le cas attend la validation du compte, rien d'autre à faire
                val suite = if (inscriptionInvitee) "\n\n" + translate("web.inscription.casEnAttente") else ""
                EtatSessionWeb.Connexion(info = message + suite)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                preparerPreuve()
                courant.copy(enCours = false, erreur = e.message ?: translate("web.connexion.impossible"))
            }
        }
    }

    /** Rappel des conditions écarté pour cette page (« Plus tard ») ; il revient à la connexion suivante. */
    fun reporterConditions() {
        _rappelConditions.value = false
    }

    /** Accepte la version des conditions dont le texte est proposé par cette page. */
    fun accepterConditions() {
        viewModelScope.launch {
            try {
                ClientCompte(api).accepterConditions(VERSION_CONDITIONS)
                _rappelConditions.value = false
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                UserErrors.report(e.message ?: translate("web.erreur.enregistrement"), e)
            }
        }
    }

    /**
     * Compte supprimé (Paramètres > Mon compte) : le serveur a fermé la session ; la page oublie
     * l'espace et les préférences du compte et revient à la connexion.
     */
    fun compteSupprime() {
        viewModelScope.launch {
            magasin.vider()
            terminerSession()
            _rappelConditions.value = false
            _etat.value = EtatSessionWeb.Connexion(info = translate("web.compte.supprime"))
        }
    }
}
