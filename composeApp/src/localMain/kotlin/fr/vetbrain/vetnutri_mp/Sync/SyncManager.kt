package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Compte.ConnexionExterne
import fr.vetbrain.vetnutri_mp.Compte.DemandeConnexionExterne
import fr.vetbrain.vetnutri_mp.Compte.FournisseursIdentite
import fr.vetbrain.vetnutri_mp.Compte.InscriptionExterne
import fr.vetbrain.vetnutri_mp.Compte.PagesLegales
import fr.vetbrain.vetnutri_mp.Compte.ResultatConnexionExterne
import fr.vetbrain.vetnutri_mp.Data.LignesFiche
import fr.vetbrain.vetnutri_mp.Enumer.TextConstant
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import io.ktor.client.HttpClient
import kotlin.concurrent.Volatile
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okio.FileSystem

/**
 * Synchronisation des applications installées (compte FACULTATIF : sans compte, rien ne change).
 * Une seule instance par application, créée avec la base.
 *
 * Parcours : [definirServeur] → [connecter] → [choisirEspace] → [envoyerDonneesLocales] (première
 * fois), puis synchronisation au démarrage, sur demande et [ANTI_REBOND_MS] après chaque
 * modification locale. Un seul passage à la fois ; tout se fait sur [AppDispatchers.IO].
 *
 * Le passage en cours et l'anti-rebond sont des références atomiques, remplacées depuis plusieurs
 * coroutines. Dissociation et changement d'espace les annulent d'abord, puis effacent le suivi sous
 * le même verrou que les passages.
 */
@OptIn(ExperimentalAtomicApi::class)
class SyncManager(
        private val store: SyncLocalStore,
        private val sessions: SessionStore = FichierSessionStore(),
        private val creerClient: () -> HttpClient = ::creerClientHttpSync,
        private val scope: CoroutineScope,
        private val antiRebondMs: Long = ANTI_REBOND_MS,
        /** Temps minimal entre deux réceptions régulières ([recevoirModifications]). */
        private val ecartReceptionsMs: Long = ECART_RECEPTIONS_MS,
        private val dossierTemporaire: String = FileSystem.SYSTEM_TEMPORARY_DIRECTORY.toString(),
        /**
         * Une base locale par espace ([BasesParEspace]) : changer d'espace ouvre la base de l'autre
         * espace (l'application est reconstruite sur elle) au lieu de mettre celui-ci de côté.
         * null : une seule base (tests, outils).
         */
        private val basculer: (suspend (espace: EspaceApi, source: EtatSyncLocal) -> String?)? = null
) : SynchronisationService {
    override val basesParEspace: Boolean get() = basculer != null

    private val _etat = MutableStateFlow(EtatSynchronisation())
    override val etat: StateFlow<EtatSynchronisation> = _etat.asStateFlow()

    private val _receptions = MutableStateFlow(Reception())
    override val receptions: StateFlow<Reception> = _receptions.asStateFlow()

    private val rythme = RythmeReception()
    override val prochaineReception: StateFlow<Long> get() = rythme.prochaine

    /** Fin du dernier passage (réussi ou non), pour espacer les réceptions régulières. */
    @Volatile
    private var dernierPassage = 0L

    private val verrou = Mutex()

    private enum class ActionSync { SYNCHRONISER, ENVOI_INITIAL }

    /** Passage demandé ([precedent] : passage d'une autre nature qu'il attend). */
    private class Passage(val action: ActionSync, val job: Job, val precedent: Job?)

    private val passage = AtomicReference<Passage?>(null)
    private val antiRebond = AtomicReference<Job?>(null)
    private var surveillance: Job? = null
    private var http: HttpClient? = null
    private var api: SyncApiClient? = null

    override suspend fun demarrer() {
        rafraichir()
        val local = store.lireEtat()
        local.serverUrl?.let { client(it) }
        val session = api?.aUneSession() == true
        _etat.update { it.copy(sessionOuverte = session, reconnexionRequise = local.workspaceId != null && !session) }
        if (surveillance == null) {
            surveillance = scope.launch(AppDispatchers.IO) {
                store.changementsAttente().collect { modificationLocale() }
            }
        }
        if (session && local.workspaceId != null) rechargerEspaces()
        if (session && local.workspaceId != null && local.initialUploadDone) synchroniserMaintenant()
        // Base neuve d'un espace (ouverte par un changement d'espace) : rien à envoyer, le premier
        // passage télécharge la base partagée et les fiches de l'espace
        else if (session && local.workspaceId != null && apercuEnvoiInitial().total == 0) envoyerDonneesLocales()
    }

    override fun arreter() {
        surveillance?.cancel()
        surveillance = null
        antiRebond.exchange(null)?.cancel()
        annulerPassages()
        http?.close()
        http = null
        api = null
    }

    override suspend fun definirServeur(adresse: String): String? {
        val normalisee = try {
            SyncApiClient.normaliserAdresseServeur(adresse)
        } catch (e: AdresseServeurException) {
            return e.message
        }
        val local = store.lireEtat()
        if (local.workspaceId != null && local.serverUrl != normalisee) {
            return translate("sync.erreur.autreServeur")
        }
        store.modifierEtat { it.copy(serverUrl = normalisee) }
        client(normalisee)
        rafraichir()
        return null
    }

    /**
     * Sans adresse enregistrée, retient celle du site : se connecter ne demande que l'adresse
     * électronique et le mot de passe. Retourne un message d'erreur, ou null.
     */
    private suspend fun assurerServeur(): String? =
            if (api == null && store.lireEtat().serverUrl == null) definirServeur(PagesLegales.SITE_PAR_DEFAUT)
            else null

    override suspend fun connecter(email: String, motDePasse: String, codeTotp: String?): ResultatConnexion {
        assurerServeur()?.let { return ResultatConnexion.Erreur(it) }
        val client = clientEnregistre() ?: return ResultatConnexion.Erreur(translate("sync.erreur.adresseManquante"))
        return try {
            apresConnexion(client, client.connecter(email, motDePasse, codeTotp))
        } catch (e: ApiException) {
            if (e.code == "totp_required") ResultatConnexion.CodeRequis(e.message ?: translate("serveur.totp_required"))
            else ResultatConnexion.Erreur(messageErreur(e))
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            ResultatConnexion.Erreur(messageErreur(e))
        }
    }

    /** Client du serveur pour se connecter, celui du site par défaut. */
    private suspend fun clientDeConnexion(): SyncApiClient? = if (assurerServeur() == null) clientEnregistre() else null

    /** Session ouverte (mot de passe, Google ou Apple) : compte noté, espaces relus. */
    private suspend fun apresConnexion(client: SyncApiClient, profil: ProfilApi): ResultatConnexion {
        val local = store.lireEtat()
        if (local.workspaceId != null && local.accountId != null && local.accountId != profil.user.id) {
            client.deconnecter()
            return ResultatConnexion.Erreur(translate("sync.erreur.autreCompte"))
        }
        store.modifierEtat {
            it.copy(accountId = profil.user.id, accountEmail = profil.user.email, accountName = profil.user.displayName)
        }
        _etat.update {
            it.copy(
                    espacesDisponibles = profil.workspaces, statutCompte = profil.status ?: profil.user.status,
                    sessionOuverte = true, reconnexionRequise = false, derniereErreur = null
            )
        }
        noterRole(profil.workspaces)
        rafraichir()
        if (local.workspaceId != null && local.initialUploadDone) synchroniserMaintenant()
        return ResultatConnexion.Connecte(profil.workspaces)
    }

    override suspend fun fournisseursExternes(): List<String> =
            lireOuNull(TAG, "Fournisseurs d'identité inconnus") {
                clientDeConnexion()?.fournisseursExternes()
            }.orEmpty()

    override suspend fun commencerConnexionExterne(fournisseur: String): DemandeConnexionExterne? {
        val client = clientDeConnexion() ?: return null
        val secret = ConnexionExterne.nouveauSecret()
        val adresse = FournisseursIdentite.adresseDebut(client.baseUrl, fournisseur, ConnexionExterne.empreinte(secret))
        return DemandeConnexionExterne(fournisseur, secret, adresse)
    }

    override suspend fun terminerConnexionExterne(
            demande: DemandeConnexionExterne,
            codeTotp: String?,
            inscription: InscriptionExterne?
    ): ResultatConnexionExterne {
        val client = clientDeConnexion()
                ?: return ResultatConnexionExterne.Erreur(translate("sync.erreur.adresseManquante"), definitive = true)
        val corps = ConnexionExterne.corpsFin(
                secret = demande.secret, codeTotp = codeTotp, inscription = inscription, garderSession = true)
        return try {
            val profil = client.terminerConnexionExterne(corps)
            when (val r = apresConnexion(client, profil)) {
                is ResultatConnexion.Erreur -> ResultatConnexionExterne.Erreur(r.message, definitive = true)
                else -> ResultatConnexionExterne.Connecte(profil)
            }
        } catch (e: ApiException) {
            ConnexionExterne.resultat(e)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            // Réseau coupé pendant l'attente : la connexion peut encore aboutir.
            ResultatConnexionExterne.Erreur(messageErreur(e), definitive = false)
        }
    }

    override suspend fun rechargerEspaces(): List<EspaceApi> {
        val client = api ?: return emptyList()
        return try {
            client.espaces().also { espaces ->
                _etat.update { it.copy(espacesDisponibles = espaces) }
                noterRole(espaces)
            }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            signalerErreur(e)
            emptyList()
        }
    }

    override suspend fun choisirEspace(espaceId: String): String? {
        val espace = _etat.value.espacesDisponibles.firstOrNull { it.id == espaceId }
                ?: return translate("sync.erreur.espaceIntrouvable")
        val local = store.lireEtat()
        val dejaAssocie = local.workspaceId == espaceId
        if (local.workspaceId != null && !dejaAssocie) return translate("sync.erreur.autreEspace")
        store.modifierEtat {
            it.copy(workspaceId = espace.id, workspaceName = espace.name, workspaceType = espace.type,
                    workspaceRole = espace.role, trackingEnabled = true,
                    initialUploadDone = dejaAssocie && local.initialUploadDone,
                    lastRevision = if (dejaAssocie) local.lastRevision else 0)
        }
        rafraichir()
        return null
    }

    override fun envoyerDonneesLocales(): Job = lancer(ActionSync.ENVOI_INITIAL)

    override fun synchroniserMaintenant(): Job = lancer(ActionSync.SYNCHRONISER)

    override suspend fun recevoirModifications() {
        val local = store.lireEtat()
        if (local.workspaceId == null || !local.initialUploadDone || api?.aUneSession() != true) return
        if (maintenantMs() - dernierPassage in 0 until ecartReceptionsMs) return
        synchroniserMaintenant().join()
    }

    override fun annuler() {
        annulerPassages()
    }

    private fun annulerPassages(): List<Job> {
        val courant = passage.load() ?: return emptyList()
        courant.job.cancel()
        courant.precedent?.cancel()
        return listOfNotNull(courant.job, courant.precedent)
    }

    /** Anti-rebond annulé, passage annulé et attendu : plus rien ne tourne sur l'espace actuel. */
    private suspend fun arreterPassages() {
        antiRebond.exchange(null)?.cancel()
        annulerPassages().forEach { it.join() }
    }

    override suspend fun deconnecter() {
        annulerPassages()
        api?.deconnecter()
        _etat.update { it.copy(sessionOuverte = false, reconnexionRequise = it.espace != null, versionRequise = null) }
    }

    override suspend fun dissocier() {
        arreterPassages()
        api?.deconnecter()
        verrou.withLock { store.reinitialiser(garderServeur = true) }
        _etat.update {
            it.copy(
                    sessionOuverte = false, reconnexionRequise = false, espacesDisponibles = emptyList(),
                    statutCompte = null, versionRequise = null
            )
        }
        rafraichir()
    }

    /** Versions écartées (conflits, fiches en lecture seule, conversions). */
    suspend fun conflits(): List<ConflitSync> = store.conflits()

    override suspend fun marquerConflitsVus() {
        store.marquerConflitsVus()
        rafraichir()
    }

    /** Lignes de l'appareil, base partagée comprise. */
    private val lignesLisibles = object : LignesLisibles {
        override suspend fun lire(table: String, cle: String) = store.lireLigne(table, cle)
        override suspend fun lireEnfants(table: String, colonne: String, valeur: String) =
                store.lireEnfants(table, colonne, valeur)
    }

    override suspend fun detailConflit(conflit: ConflitSync): DetailConflit =
            ResolutionConflits.detail(conflit, lignesLisibles)

    override suspend fun trancherConflit(conflit: ConflitSync, choix: ChoixConflit, colonnes: Set<String>): String? =
            try {
        store.modifier { ResolutionConflits.trancher(conflit, choix, colonnes, this) }
        store.marquerConflitTraite(conflit.id)
        rafraichir()
        signalerReception(catalogue = TablesSynchronisees.table(conflit.table)?.catalogue == true)
        null
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.w(TAG, "Choix non enregistré : ${e.message}", e)
        translate("sync.erreur.actionRefusee")
    }

    private fun signalerReception(catalogue: Boolean) = _receptions.update { Reception(it.numero + 1, catalogue) }

    /** Modifications refusées par le serveur (code et message dans chaque élément). */
    suspend fun refus(): List<ModificationLocale> =
            store.attente(inclureBloquees = true).filter { it.blockedCode != null }

    override suspend fun reessayerRefus(): Job {
        store.debloquerTout()
        rafraichir()
        return synchroniserMaintenant()
    }

    override suspend fun conflitsAffiches(): List<ConflitAffiche> =
            conflits().map { ConflitAffiche(it, ResolutionConflits.titre(it, lignesLisibles)) }

    override suspend fun refusAffiches(): List<RefusAffiche> = refus().map { m ->
        RefusAffiche(m, LibellesSync.libelle(m.table, store.lireLigne(m.table, m.cle)) ?: m.cle)
    }

    override suspend fun catalogueGereParLeServeur(): Boolean = store.lireEtat().workspaceId != null

    override suspend fun supprimerDonneesAnciensEspaces(): Int {
        val n = verrou.withLock { store.supprimerDonneesAnciensEspaces() }
        rafraichir()
        return n
    }

    override suspend fun apercuEnvoiInitial(): ApercuEnvoiInitial {
        val comptes = LinkedHashMap<String, Int>()
        for (table in TABLES_APERCU) {
            val n = store.compterLignes(table)
            if (n > 0) comptes[table] = n
        }
        return ApercuEnvoiInitial(comptes)
    }

    override suspend fun changerEspace(espaceId: String): String? {
        val espace = _etat.value.espacesDisponibles.firstOrNull { it.id == espaceId }
                ?: return translate("sync.erreur.espaceIntrouvable")
        if (store.lireEtat().workspaceId == espaceId) return null
        // Rien ne viendrait remplir l'autre espace : on reste dans celui-ci jusqu'à la mise à jour.
        _etat.value.versionRequise?.let { return texteMiseAJour(it) }
        arreterPassages()
        basculer?.let { return it(espace, store.lireEtat()) }
        verrou.withLock {
            val local = store.lireEtat()
            store.reinitialiser(garderServeur = true)
            store.modifierEtat {
                it.copy(accountId = local.accountId, accountEmail = local.accountEmail, accountName = local.accountName)
            }
        }
        _etat.update { it.copy(derniereErreur = null, dernierBilan = null) }
        return choisirEspace(espaceId)
    }

    override suspend fun statutFiche(table: String, id: String): StatutFicheSync? {
        if (id.isBlank() || store.lireEtat().workspaceId == null) return null
        val meta = store.meta(table, CleSync.simple(id)) ?: return StatutFicheSync(PorteeFiche.LOCALE)
        val portee = when (meta.portee) {
            TablesSynchronisees.PORTEE_PARTAGEE -> PorteeFiche.PARTAGEE
            TablesSynchronisees.PORTEE_GROUPE -> PorteeFiche.GROUPE
            TablesSynchronisees.PORTEE_ANCIEN_ESPACE, TablesSynchronisees.PORTEE_ANCIEN_GROUPE ->
                PorteeFiche.ANCIEN_ESPACE
            else -> PorteeFiche.PERSONNELLE
        }
        return StatutFicheSync(
                portee, meta.serverVersion, meta.deprecated == true, meta.remplacePar?.takeIf { it.isNotBlank() }
        )
    }

    override suspend fun remplacements(table: String, ids: Collection<String>): Map<String, String> {
        if (store.lireEtat().workspaceId == null) return emptyMap()
        return suivreRemplacements(
                ids,
                successeur = { id ->
                    store.meta(table, CleSync.simple(id))?.let { remplacante(it.deprecated, it.remplacePar) }
                },
                presente = { id -> store.lireLigne(table, CleSync.simple(id)) != null }
        )
    }

    override suspend fun dupliquer(table: String, id: String): ResultatActionSync {
        val (client, espace) = clientEtEspace() ?: return ResultatActionSync(false, MESSAGE_CONNEXION)
        return action {
            val copie = client.dupliquer(espace, table, id)
            synchroniserMaintenant()
            ResultatActionSync(true, translate("sync.copieEnCours"), copie.id)
        }
    }

    override suspend fun lireFiche(table: String, id: String): LignesFiche? {
        if (TablesSynchronisees.table(table)?.versionnee != true) return null
        return CatalogueSync.lireFamille(store, table, id)
    }

    override suspend fun proposer(
            table: String,
            id: String,
            revision: Boolean,
            justification: String,
            source: String?,
            lignes: LignesFiche?
    ): ResultatActionSync {
        if (justification.isBlank()) return ResultatActionSync(false, translate("sync.justificationObligatoire"))
        val (client, espace) = clientEtEspace() ?: return ResultatActionSync(false, MESSAGE_CONNEXION)
        val contenu = if (revision) {
            lignes ?: CatalogueSync.lireFamille(store, table, id)
                    ?: return ResultatActionSync(false, translate("sync.erreur.ficheIntrouvable"))
        } else {
            val enAttente = store.attente(inclureBloquees = true).any { m ->
                m.table == table && m.cle == CleSync.simple(id) ||
                        CatalogueSync.racineDe(store, m.table, m.cle) == (table to id)
            }
            if (enAttente) return ResultatActionSync(false, translate("sync.modificationsNonEnvoyees"))
            null
        }
        return action {
            val proposition = client.proposer(corpsDeProposition(table, id, contenu, espace, justification, source))
            ResultatActionSync(true, translate("sync.propositionEnvoyee"), proposition.id)
        }
    }

    override suspend fun mesPropositions(): ResultatPropositions {
        val client = api?.takeIf { it.aUneSession() } ?: return ResultatPropositions(erreur = MESSAGE_CONNEXION)
        return try {
            ResultatPropositions(client.mesPropositions())
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            ResultatPropositions(erreur = echecAction(e).message)
        }
    }

    override suspend fun apiDuCompte(): AppelApi? = clientEnregistre()?.takeIf { it.aUneSession() }

    override suspend fun espaceCourant(): String? = store.lireEtat().workspaceId

    /** Client du serveur dont l'adresse est enregistrée ; null : aucune adresse. */
    private suspend fun clientEnregistre(): SyncApiClient? = api ?: store.lireEtat().serverUrl?.let { client(it) }

    /** Exécute [bloc] ; un refus devient un message pour l'utilisateur. */
    private suspend fun action(bloc: suspend () -> ResultatActionSync): ResultatActionSync = try {
        bloc()
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        echecAction(e)
    }

    /** Client avec une session ouverte et espace associé ; null : il manque l'un des deux. */
    private suspend fun clientEtEspace(): Pair<SyncApiClient, String>? {
        val client = api?.takeIf { it.aUneSession() } ?: return null
        val espace = store.lireEtat().workspaceId ?: return null
        return client to espace
    }

    private fun echecAction(e: Exception): ResultatActionSync {
        noterSessionEtVersion(e)
        AppLog.w(TAG, "Action refusée : ${e.message}")
        return ResultatActionSync(false, messageErreur(e))
    }

    /** Client du serveur [adresse] ; le précédent est fermé si l'adresse a changé. */
    private fun client(adresse: String): SyncApiClient {
        api?.takeIf { it.baseUrl == adresse }?.let { return it }
        http?.close()
        val nouveau = creerClient()
        http = nouveau
        return SyncApiClient(nouveau, adresse, sessions).also { api = it }
    }

    /**
     * Lance un passage : celui en cours s'il est de même nature, sinon un nouveau qui attend la
     * fin du passage en cours (un envoi initial demandé pendant une synchronisation déclenchée par
     * l'anti-rebond n'est jamais remplacé par elle).
     */
    private fun lancer(action: ActionSync): Job {
        while (true) {
            val courant = passage.load()
            if (courant != null && courant.job.isActive && courant.action == action) return courant.job
            val precedent = courant?.job?.takeIf { it.isActive }
            val job = scope.launch(AppDispatchers.IO, start = CoroutineStart.LAZY) {
                precedent?.join()
                executer(action)
            }
            if (passage.compareAndSet(courant, Passage(action, job, precedent))) {
                job.start()
                return job
            }
            job.cancel()
        }
    }

    /** Passage complet ; un échec est montré dans [etat] et gardé pour le prochain démarrage. */
    private suspend fun executer(action: ActionSync) {
        verrou.withLock {
            val client = api
            if (client == null) {
                _etat.update { it.copy(derniereErreur = translate("sync.erreur.adresseManquante")) }
                return@withLock
            }
            val local = store.lireEtat()
            // Association changée depuis la demande (anti-rebond d'avant une dissociation…) : rien à faire.
            if (action == ActionSync.SYNCHRONISER && (local.workspaceId == null || !local.initialUploadDone)) {
                return@withLock
            }
            _etat.update { it.copy(enCours = true, derniereErreur = null) }
            try {
                val moteur = SyncEngine(store, client, dossierTemporaire) { etape ->
                    _etat.update { it.copy(etape = etape) }
                }
                val bilan = when (action) {
                    ActionSync.SYNCHRONISER -> moteur.synchroniser()
                    ActionSync.ENVOI_INITIAL -> moteur.envoiInitial()
                }
                _etat.update {
                    it.copy(
                            dernierBilan = bilan, reconnexionRequise = false, sessionOuverte = true,
                            versionRequise = null
                    )
                }
                val recu = bilan.recues + bilan.conversions > 0 || bilan.catalogueRecu
                if (recu) signalerReception(bilan.catalogueRecu)
                rythme.passage(recu, bilan.autrePosteActif)
            } catch (e: CancellationException) {
                rythme.echec()
                throw e
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                rythme.echec()
                signalerErreur(e)
            } finally {
                dernierPassage = maintenantMs()
                _etat.update { it.copy(enCours = false, etape = null) }
                try {
                    rafraichir()
                } catch (e: Exception) {
                    e.rethrowIfCancellation()
                    AppLog.w(TAG, "État non relu : ${e.message}")
                }
            }
        }
    }

    /** Rôle du compte dans l'espace associé, tel que le serveur l'annonce (il a pu changer). */
    private suspend fun noterRole(espaces: List<EspaceApi>) {
        val local = store.lireEtat()
        val espace = espaces.firstOrNull { it.id == local.workspaceId } ?: return
        if (espace.role != local.workspaceRole) {
            store.modifierEtat { it.copy(workspaceRole = espace.role, workspaceName = espace.name) }
            rafraichir()
        }
    }

    private suspend fun signalerErreur(e: Exception) {
        val message = messageErreur(e)
        if (e is ApiException) {
            AppLog.w(TAG, "Synchronisation interrompue : $message (HTTP ${e.status}, code ${e.code})")
        } else {
            // Erreur locale (base, lecture de l'instantané…) : la trace dit où.
            AppLog.w(TAG, "Synchronisation interrompue : $message", e)
        }
        noterSessionEtVersion(e)
        store.modifierEtat { it.copy(lastError = message) }
        _etat.update { it.copy(derniereErreur = message) }
    }

    /**
     * Session expirée, ou application plus ancienne que le site (levé par le premier passage qui
     * aboutit) : l'état le dit.
     */
    private fun noterSessionEtVersion(e: Exception) {
        if (e !is ApiException) return
        if (e.authentificationRequise) _etat.update { it.copy(sessionOuverte = false, reconnexionRequise = true) }
        e.versionDemandee?.let { version -> _etat.update { it.copy(versionRequise = version) } }
    }

    private fun texteMiseAJour(version: String) = translate("sync.miseAJour.texte", version, TextConstant.VERSION.value)

    private fun messageErreur(e: Exception): String = when {
        e is ApiException && e.authentificationRequise -> translate("sync.erreur.sessionExpiree")
        e is ApiException && e.versionDemandee != null -> texteMiseAJour(e.versionDemandee.orEmpty())
        e is ApiException && e.status == 429 ->
            e.retryAfterSeconds?.let { translate("sync.erreur.tropDeDemandesDelai", "$it") }
                    ?: translate("sync.erreur.tropDeDemandes")
        e is SyncException -> e.message ?: translate("sync.erreur.impossible")
        else -> translate("sync.erreur.impossibleDetail", "${e.message ?: e::class.simpleName}")
    }

    /** Modification locale notée : passage [antiRebondMs] après la dernière. */
    private suspend fun modificationLocale() {
        rafraichir()
        val local = store.lireEtat()
        if (local.workspaceId == null || !local.initialUploadDone || api?.aUneSession() != true) return
        if (store.compterAttente().first == 0) return
        val nouveau = scope.launch(AppDispatchers.IO, start = CoroutineStart.LAZY) {
            delay(antiRebondMs)
            synchroniserMaintenant()
        }
        antiRebond.exchange(nouveau)?.cancel()
        nouveau.start()
    }

    /** Relit dans la base ce que montre [etat]. */
    private suspend fun rafraichir() {
        val local = store.lireEtat()
        val (enAttente, bloquees) = store.compterAttente()
        val conflits = store.conflits()
        val recuesEnInstance = store.compterRecuesEnInstance()
        val anciennes = store.compterDonneesAnciensEspaces()
        _etat.update { e ->
            e.copy(
                    adresseServeur = local.serverUrl,
                    compte = local.accountId?.let { CompteSync(it, local.accountEmail.orEmpty(), local.accountName) },
                    espace = local.workspaceId?.let {
                        EspaceApi(it, local.workspaceType.orEmpty(), local.workspaceName.orEmpty(), local.workspaceRole)
                    },
                    envoiInitialFait = local.initialUploadDone,
                    modificationsEnAttente = enAttente,
                    modificationsRefusees = bloquees,
                    derniereSynchronisation = local.lastSyncAt,
                    derniereErreur = e.derniereErreur ?: local.lastError,
                    versionCatalogue = local.catalogVersion,
                    lignesRecuesEnAttente = recuesEnInstance,
                    donneesAnciensEspaces = anciennes
            ).avecConflits(conflits)
        }
    }

    companion object {
        /** Délai entre la dernière modification locale et l'envoi automatique. */
        const val ANTI_REBOND_MS = 30_000L

        private const val TAG = "SyncManager"

        private val MESSAGE_CONNEXION get() = translate("sync.erreur.connexionRequise")

        /** Tables comptées dans l'aperçu du premier envoi, dans l'ordre d'affichage. */
        val TABLES_APERCU = listOf(
                "ANIMALS", "CONSULTATIONS", "RATIONS", "RECETTES", "FOOD", "REFERENCE_EV",
                "EQUATIONS", "BIBLIO_REFS", "HTML_SECTIONS", "MULTI_RATION_EXPLORATIONS"
        )
    }
}
