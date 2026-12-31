package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Cas.ArriveeCas
import fr.vetbrain.vetnutri_mp.Cas.BoiteDepot
import fr.vetbrain.vetnutri_mp.Cas.BoiteVerifiee
import fr.vetbrain.vetnutri_mp.Cas.CasEnvoye
import fr.vetbrain.vetnutri_mp.Cas.CommentaireCas
import fr.vetbrain.vetnutri_mp.Cas.ContactCas
import fr.vetbrain.vetnutri_mp.Cas.ContactsCas
import fr.vetbrain.vetnutri_mp.Cas.DomainesAnnuaire
import fr.vetbrain.vetnutri_mp.Cas.FicheAnnuaire
import fr.vetbrain.vetnutri_mp.Cas.FiltreReception
import fr.vetbrain.vetnutri_mp.Cas.MonAnnuaire
import fr.vetbrain.vetnutri_mp.Cas.OptionsEnvoiCas
import fr.vetbrain.vetnutri_mp.Cas.ServiceCas
import fr.vetbrain.vetnutri_mp.Cas.estLienDeDepot
import fr.vetbrain.vetnutri_mp.Cas.lienDeDepot
import fr.vetbrain.vetnutri_mp.Cas.lienDuCas
import fr.vetbrain.vetnutri_mp.Cas.nomOuInconnu
import fr.vetbrain.vetnutri_mp.Cas.nouveautes
import fr.vetbrain.vetnutri_mp.Cas.typeProposeParDefaut
import fr.vetbrain.vetnutri_mp.Compte.AuteursConsultation
import fr.vetbrain.vetnutri_mp.Data.nomResteDansLeCas
import fr.vetbrain.vetnutri_mp.Data.preparerCasAEnvoyer
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** État des cas envoyés et reçus : écran des cas, dialogue d'envoi et commentaires de la fiche animal. */
data class EcranCas(
    val chargement: Boolean = false,
    /** Faux sans compte connecté : l'écran l'explique. */
    val disponible: Boolean = true,
    val envoyes: List<CasEnvoye> = emptyList(),
    val recus: List<CasEnvoye> = emptyList(),
    /** Boîtes de dépôt du compte (liens permanents). */
    val boites: List<BoiteDepot> = emptyList(),
    /** Cas ouvert dans la fiche animal (null : aucun). */
    val ouvert: CasEnvoye? = null,
    /** Fiche animal qui montre le cas ouvert : celle de l'auteur, ou la fiche de lecture importée. */
    val animalOuvert: String? = null,
    val commentaires: List<CommentaireCas> = emptyList(),
    /** Lien du cas qui vient d'être envoyé, à transmettre (montré une seule fois). */
    val lienCree: String? = null,
    /** Boîte où le cas vient d'être déposé (son propriétaire l'a déjà reçu). */
    val depotFait: BoiteVerifiee? = null,
    /** Boîte du lien de dépôt saisi, vérifiée auprès du serveur. */
    val boiteVerifiee: BoiteVerifiee? = null,
    /** Dernier lien de dépôt utilisé ou collé : proposé au prochain envoi. */
    val dernierDepot: String = "",
    val message: String? = null,
    val erreur: String? = null,
    /** Onglet, filtre et recherche de l'écran des cas : gardés pendant l'aller-retour vers une fiche. */
    val onglet: Int = 0,
    val filtre: FiltreReception = FiltreReception.A_TRAITER,
    val recherche: String = "",
    /** Résultats de la dernière recherche dans l'annuaire. */
    val annuaire: List<FicheAnnuaire> = emptyList(),
    /** Faux : le serveur ne connaît pas l'annuaire. */
    val annuaireDisponible: Boolean = true,
    /** Inscription du compte connecté (null : pas encore lue). */
    val monAnnuaire: MonAnnuaire? = null,
    /** Courriels de suivi ([fr.vetbrain.vetnutri_mp.Cas.CourrielsCas]) ; null : pas lus, ou inconnus du serveur. */
    val courriels: String? = null,
    /** Correspondants récents et collègues proposés à l'envoi (vide : serveur sans contacts). */
    val contacts: ContactsCas = ContactsCas(),
    /** Destinataires choisis dans l'annuaire pour le prochain envoi. */
    val destinatairesChoisis: List<FicheAnnuaire> = emptyList(),
    /** Noms des comptes à qui le cas qui vient d'être envoyé a été adressé. */
    val adresseA: List<String> = emptyList(),
    /** Espace où s'ouvrent les cas reçus (null : l'espace ouvert). */
    val espaceDesCas: String? = null,
    /** Faux : le serveur ne connaît pas ce réglage. */
    val reglageDisponible: Boolean = false,
    /** Cas à ouvrir dès qu'il paraît dans la liste (changement d'espace demandé pour l'ouvrir). */
    val aOuvrir: ArriveeCas? = null,
    /** Le dernier envoi comprenait des adresses électroniques (invitation possible). */
    val adresseParCourriel: Boolean = false,
    /** Cas en cours d'ouverture (lecture et import de la fiche) : indicateur sur sa carte. */
    val ouverture: String? = null
) {
    /** Cas reçus ou envoyés qui ont du nouveau à lire (pastille de l'icône des cas). */
    val nouveautes: Int get() = recus.nouveautes() + envoyes.nouveautes()

    /** Cas vivants du compte tirés de l'animal [animalId] : à renvoyer quand sa fiche change. */
    fun casVivants(animalId: String): List<CasEnvoye> =
        envoyes.filter { it.live && !it.revoked && it.animalId == animalId }
}

/** La liste où [nouveau] remplace l'élément de même [id]. */
private fun <T> List<T>.remplacer(nouveau: T, id: (T) -> String): List<T> =
    map { if (id(it) == id(nouveau)) nouveau else it }

/** Le cas ouvert, à jour s'il s'agit de [modifie] ; [contenu] null : celui du cas ouvert. */
private fun CasEnvoye?.misAJour(modifie: CasEnvoye, contenu: String? = null): CasEnvoye? =
    if (this?.id == modifie.id) modifie.copy(content = contenu ?: content) else this

/**
 * Cas envoyés pour avis ou correction (hors examen aussi) : envoi de la fiche d'un animal (figée
 * ou vivante, par lien ou dans la boîte de dépôt d'un enseignant), ouverture dans la fiche animal,
 * commentaires accrochés aux éléments du cas. Un seul modèle pour l'application : l'écran des cas
 * et la fiche animal partagent le cas ouvert. [site] : adresse du serveur, pour écrire les liens.
 */
class CasViewModel(
    private val fournisseur: suspend () -> ServiceCas?,
    private val site: () -> String,
    dispatcher: CoroutineDispatcher = AppDispatchers.Main,
    /** Auteurs des consultations d'un animal (serveur), joints au cas pour le destinataire. */
    private val auteurs: suspend (animalId: String) -> Map<String, AuteursConsultation> = { emptyMap() }
) : ViewModel(porteeViewModel(dispatcher)) {
    private val _ecran = MutableStateFlow(EcranCas())
    val ecran: StateFlow<EcranCas> = _ecran.asStateFlow()

    private var listesLues = false

    /** Dernier contenu envoyé de chaque cas vivant : un contenu inchangé ne repart pas. */
    private val contenusEnvoyes = mutableMapOf<String, String>()

    /** Action demandée par l'utilisateur : progression, puis erreur éventuelle, montrées par l'écran. */
    private fun action(bloc: suspend (ServiceCas) -> Unit): Job = viewModelScope.launch {
        _ecran.update { it.copy(chargement = true, erreur = null, message = null) }
        try {
            val service = fournisseur()
            if (service == null) {
                listesLues = false
                _ecran.update { EcranCas(disponible = false, chargement = true) }
            } else {
                _ecran.update { it.copy(disponible = true) }
                bloc(service)
            }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            _ecran.update { it.copy(erreur = e.message ?: translate("cas.erreur")) }
        } finally {
            _ecran.update { it.copy(chargement = false) }
        }
    }

    private suspend fun lireListes(s: ServiceCas) {
        val cas = s.liste()
        val boites = s.boites()
        listesLues = true
        _ecran.update { it.copy(envoyes = cas.envoyes, recus = cas.recus, boites = boites) }
    }

    fun charger(): Job = action { lireListes(it) }

    /**
     * Relit les listes sans rien montrer (pastille de l'icône des cas, depuis la liste des
     * animaux) : ni barre de progression, ni message, et une panne ne s'affiche pas.
     */
    fun chargerEnSilence(): Job = viewModelScope.launch {
        lireOuNull("CasViewModel", "Cas non lus") { fournisseur()?.let { lireListes(it) } }
    }

    /** Le destinataire dit où il en est d'un cas reçu ([fr.vetbrain.vetnutri_mp.Cas.EtatCas]). */
    fun changerEtat(cas: CasEnvoye, etat: String): Job = action { s ->
        val modifie = s.changerEtat(cas.id, etat)
        _ecran.update { e ->
            e.copy(recus = e.recus.remplacer(modifie) { it.id }, ouvert = e.ouvert.misAJour(modifie))
        }
    }

    fun choisirOnglet(onglet: Int) = _ecran.update { it.copy(onglet = onglet, recherche = "") }

    fun choisirFiltre(filtre: FiltreReception) = _ecran.update { it.copy(filtre = filtre) }

    fun chercher(texte: String) = _ecran.update { it.copy(recherche = texte.take(RECHERCHE_MAX)) }

    fun effacerMessage() = _ecran.update { it.copy(message = null, erreur = null) }

    fun oublierLien() = _ecran.update { it.copy(lienCree = null, depotFait = null, adresseA = emptyList()) }

    fun signaler(erreur: String) = _ecran.update { it.copy(erreur = erreur, message = null, ouverture = null) }

    fun lienDeLaBoite(boite: BoiteDepot): String = lienDeDepot(site(), boite.token)

    private suspend fun lire(s: ServiceCas, casId: String): CasEnvoye {
        val cas = s.lire(casId)
        val commentaires = s.commentaires(casId)
        _ecran.update { it.copy(ouvert = cas, animalOuvert = null, commentaires = commentaires) }
        return cas
    }

    /**
     * Ouvre un cas reçu par son lien (ou son jeton) ; [onPret] reçoit le cas et son contenu, pour
     * l'afficher dans la fiche animal. Un lien de dépôt n'ouvre rien : il est gardé pour le
     * prochain envoi, et l'écran dit à qui il appartient.
     */
    fun ouvrirLien(lien: String, onPret: (CasEnvoye) -> Unit = {}): Job = action { s ->
        if (lien.isBlank()) return@action
        if (estLienDeDepot(lien)) {
            val boite = s.verifierBoite(lien)
            _ecran.update {
                it.copy(
                    dernierDepot = lien.trim(),
                    boiteVerifiee = boite,
                    message = translate("cas.depot.reconnu", boite.title, nomOuInconnu(boite.owner?.displayName))
                )
            }
            return@action
        }
        val cas = s.ouvrir(lien)
        lireListes(s)
        onPret(lire(s, cas.id))
    }

    /** Lit [cas] avec l'indicateur d'ouverture sur sa carte, retiré ici seulement en cas d'échec. */
    private fun ouverture(cas: CasEnvoye, lecture: suspend (ServiceCas) -> Unit): Job {
        _ecran.update { it.copy(ouverture = cas.id) }
        return action { s ->
            try {
                lecture(s)
            } catch (e: Exception) {
                finOuverture()
                throw e
            }
        }
    }

    /** Lit le cas et ses commentaires ; [onPret] l'affiche dans la fiche animal. */
    fun ouvrir(cas: CasEnvoye, onPret: (CasEnvoye) -> Unit = {}): Job = ouverture(cas) { onPret(lire(it, cas.id)) }

    /** Lit le contenu d'un cas sans l'ouvrir (« Dupliquer dans ma base »). */
    fun lireContenu(cas: CasEnvoye, onPret: (CasEnvoye) -> Unit): Job = ouverture(cas) { onPret(it.lire(cas.id)) }

    /** L'ouverture d'un cas est finie (fiche affichée, ou panne déjà signalée). */
    fun finOuverture() = _ecran.update { it.copy(ouverture = null) }

    /** La fiche animal [animalId] montre le cas ouvert : elle affiche ses commentaires. */
    fun rattacher(animalId: String) = _ecran.update { it.copy(animalOuvert = animalId, ouverture = null) }

    private fun oublierOuvert() =
        _ecran.update { it.copy(ouvert = null, animalOuvert = null, commentaires = emptyList()) }

    /** Referme le cas ouvert et relit les listes (nouveautés lues, commentaires ajoutés). */
    fun fermer(): Job {
        oublierOuvert()
        return charger()
    }

    /** Commente le cas ouvert ; [ancre] : valeur de [fr.vetbrain.vetnutri_mp.Cas.AncreCas]. */
    fun commenter(
        ancre: String,
        ancreId: String?,
        nature: String,
        texte: String,
        parentId: String? = null
    ): Job = action { s ->
        val cas = _ecran.value.ouvert ?: return@action
        if (texte.isBlank()) return@action
        val commentaire = s.commenter(cas.id, ancre, ancreId, nature, texte, parentId)
        _ecran.update { it.copy(commentaires = it.commentaires + commentaire) }
    }

    fun traiter(commentaire: CommentaireCas, traite: Boolean): Job = action { s ->
        val cas = _ecran.value.ouvert ?: return@action
        val modifie = s.traiter(cas.id, commentaire.id, traite)
        _ecran.update { e -> e.copy(commentaires = e.commentaires.remplacer(modifie) { it.id }) }
    }

    fun supprimerCommentaire(commentaire: CommentaireCas): Job = action { s ->
        val cas = _ecran.value.ouvert ?: return@action
        s.supprimerCommentaire(cas.id, commentaire.id)
        // Les réponses partent avec le commentaire
        _ecran.update { e ->
            e.copy(commentaires = e.commentaires.filter { it.id != commentaire.id && it.parentId != commentaire.id })
        }
    }

    /**
     * Envoie la fiche entière de l'animal [animalId] exporté par [exporter]. Sans dépôt : le lien
     * à transmettre est gardé dans [EcranCas.lienCree] ; avec un lien de dépôt, le propriétaire
     * de la boîte reçoit le cas ([EcranCas.depotFait]).
     */
    fun envoyer(
            titre: String,
            message: String,
            animalId: String,
            anonymiser: Boolean,
            options: OptionsEnvoiCas,
            exporter: suspend () -> String
    ): Job = action { s ->
        if (titre.isBlank()) return@action
        val depot = options.depot.ouNullSiVide()
        // Boîte vérifiée avant l'envoi : un lien faux n'envoie rien
        val boite = depot?.let { s.verifierBoite(it) }
        val auteursFiche = auteursDe(animalId)
        val contenu = try {
            preparerCasAEnvoyer(exporter(), anonymiser, auteursFiche) { options.garderNomAnimal }
        } catch (e: IllegalArgumentException) {
            _ecran.update { it.copy(erreur = e.message ?: translate("cas.erreur")) }
            return@action
        }
        val choisis = _ecran.value.destinatairesChoisis.filter { it.userId in options.destinataires }
        val cree = s.envoyer(
            titre, message, contenu, anonymiser,
            options.copy(animalId = animalId, depot = depot, coAuteurs = coAuteurs(auteursFiche))
        )
        contenusEnvoyes[cree.cas.id] = contenu
        val courriels = options.courrielsRetenus()
        _ecran.update { e ->
            val referent = options.reponseA?.let { id -> e.recus.firstOrNull { it.id == id } }?.sender?.displayName
            e.copy(
                lienCree = lienDuCas(site(), cree.jeton),
                depotFait = boite,
                boiteVerifiee = boite ?: e.boiteVerifiee,
                dernierDepot = depot ?: e.dernierDepot,
                envoyes = listOf(cree.cas) + e.envoyes,
                adresseParCourriel = courriels.isNotEmpty(),
                adresseA = choisis.map { it.displayName } + courriels + listOfNotNull(referent),
                destinatairesChoisis = emptyList()
            )
        }
    }

    /** Dernier contenu connu de [cas] : envoyé d'ici, ou lu à son ouverture. */
    private fun dernierContenu(cas: CasEnvoye): String? =
        contenusEnvoyes[cas.id] ?: _ecran.value.ouvert?.takeIf { it.id == cas.id }?.content

    /** Remplace le contenu de [cas] sur le serveur et à l'écran. */
    private suspend fun renvoyer(
        s: ServiceCas,
        cas: CasEnvoye,
        contenu: String,
        auteursFiche: Map<String, AuteursConsultation>
    ) {
        val modifie = s.mettreAJour(cas.id, contenu, coAuteurs(auteursFiche))
        contenusEnvoyes[cas.id] = contenu
        _ecran.update { e ->
            e.copy(envoyes = e.envoyes.remplacer(modifie) { it.id }, ouvert = e.ouvert.misAJour(modifie, contenu))
        }
    }

    /**
     * Renvoie la fiche de l'animal [animalId] à ses cas vivants (fiche quittée, ou à la demande) :
     * le lien montre alors la fiche du moment. Un contenu inchangé ne repart pas.
     */
    fun actualiserCasVivants(animalId: String, exporter: suspend () -> String): Job = action { s ->
        if (!listesLues) lireListes(s)
        val vivants = _ecran.value.casVivants(animalId)
        if (vivants.isEmpty()) return@action
        val export = exporter()
        val auteursFiche = auteursDe(animalId)
        vivants.forEach { cas ->
            val dernier = dernierContenu(cas)
            val contenu = preparerCasAEnvoyer(export, cas.anonymized, auteursFiche) {
                nomResteDansLeCas(it, cas.title, dernier)
            }
            if (dernier != contenu) renvoyer(s, cas, contenu, auteursFiche)
        }
    }

    /**
     * L'auteur envoie la fiche du moment dans un cas figé (« Mettre à jour le cas ») : même fil de
     * commentaires, les destinataires voient « Mis à jour ». Rien ne part si la fiche n'a pas changé.
     */
    fun mettreAJourCas(cas: CasEnvoye, animalId: String, exporter: suspend () -> String): Job = action { s ->
        val auteursFiche = auteursDe(animalId)
        val dernier = dernierContenu(cas)
        val contenu = preparerCasAEnvoyer(exporter(), cas.anonymized, auteursFiche) {
            nomResteDansLeCas(it, cas.title, dernier)
        }
        if (dernier == contenu) {
            informer(translate("cas.miseAJour.inchangee"))
            return@action
        }
        renvoyer(s, cas, contenu, auteursFiche)
        informer(translate("cas.miseAJour.faite", cas.title))
    }

    /** Auteurs des consultations ; vide s'ils ne se lisent pas (le cas part sans eux). */
    private suspend fun auteursDe(animalId: String): Map<String, AuteursConsultation> =
        lireOuNull("CasViewModel", "Auteurs des consultations non lus") { auteurs(animalId) }.orEmpty()

    /** Comptes qui ont créé ou modifié une consultation : co-auteurs du cas (le serveur ne garde que les collègues). */
    private fun coAuteurs(auteurs: Map<String, AuteursConsultation>): List<String> =
        auteurs.values.flatMap { listOfNotNull(it.createdBy?.userId, it.updatedBy?.userId) }
            .filter { it.isNotBlank() }.distinct()

    /** Lit l'espace où s'ouvrent les cas reçus (sans message : un serveur sans ce réglage n'en montre pas). */
    fun chargerReglage(): Job = viewModelScope.launch {
        val lu = lireOuNull("CasViewModel", "Réglage des cas non lu") { fournisseur()?.reglage() }
        _ecran.update { it.copy(espaceDesCas = lu?.importWorkspaceId, reglageDisponible = lu != null) }
    }

    fun choisirEspaceDesCas(espaceId: String?): Job = action { s ->
        val retenu = s.choisirEspaceDesCas(espaceId)
        _ecran.update {
            it.copy(espaceDesCas = retenu.importWorkspaceId, message = translate("cas.espace.enregistre"))
        }
    }

    /** Cas à ouvrir dès qu'il est dans la liste (après un changement d'espace). */
    fun demanderOuverture(arrivee: ArriveeCas?) = _ecran.update { it.copy(aOuvrir = arrivee) }

    /** Message de l'écran des cas (déplacement d'un duplicata…). */
    fun informer(texte: String) = _ecran.update { it.copy(message = texte) }

    fun retirerLien(cas: CasEnvoye): Job = action { s ->
        s.retirerLien(cas.id)
        lireListes(s)
        informer(translate("cas.lienRetire", cas.title))
    }

    fun supprimer(cas: CasEnvoye): Job = action { s ->
        s.supprimer(cas.id)
        contenusEnvoyes.remove(cas.id)
        oublierOuvert()
        lireListes(s)
    }

    /** Résultat de « Dupliquer dans ma base » (fait par l'appelant, qui a les dépôts). */
    fun duplique(erreur: String?) =
        if (erreur != null) signaler(erreur)
        else _ecran.update { it.copy(message = translate("cas.duplique"), erreur = null, ouverture = null) }

    fun creerBoite(titre: String): Job = action { s ->
        if (titre.isBlank()) return@action
        val boite = s.creerBoite(titre)
        _ecran.update { it.copy(boites = listOf(boite) + it.boites) }
    }

    fun supprimerBoite(boite: BoiteDepot): Job = action { s ->
        s.supprimerBoite(boite.id)
        _ecran.update { e ->
            e.copy(
                boites = e.boites.filter { it.id != boite.id },
                message = translate("cas.depot.supprimee", boite.title)
            )
        }
    }

    /** Vérifie le lien de dépôt saisi dans le dialogue d'envoi : nom de la boîte et de son propriétaire. */
    fun verifierDepot(lien: String): Job = action { s ->
        oublierBoiteVerifiee()
        if (lien.isBlank()) return@action
        val boite = s.verifierBoite(lien)
        _ecran.update { it.copy(boiteVerifiee = boite, dernierDepot = lien.trim()) }
    }

    /** Le lien de dépôt saisi a changé : la boîte vérifiée ne vaut plus. */
    fun oublierBoiteVerifiee() = _ecran.update { it.copy(boiteVerifiee = null) }

    /**
     * Lit l'inscription du compte et ses courriels de suivi, puis cherche dans l'annuaire : les
     * enseignants d'abord pour un compte qui ne peut pas s'inscrire (étudiant).
     */
    fun chargerAnnuaire(): Job = action { s ->
        val mon = s.monAnnuaire()
        if (mon == null) {
            _ecran.update { it.copy(annuaireDisponible = false) }
            return@action
        }
        val courriels = s.courriels()
        _ecran.update { it.copy(monAnnuaire = mon, courriels = courriels, annuaireDisponible = true) }
        lireAnnuaire(s, "", mon.typeProposeParDefaut(), null)
    }

    private suspend fun lireAnnuaire(s: ServiceCas, recherche: String, type: String?, domaine: String?) {
        val fiches = s.annuaire(recherche, type, domaine)
        // Les inscrits de l'école ou de la structure du compte d'abord (un étudiant cherche ses enseignants)
        val structure = _ecran.value.monAnnuaire?.let { it.school ?: it.entry?.structure }.ouNullSiVide()
        val triees = fiches.orEmpty()
            .sortedByDescending { structure != null && it.structure?.trim().equals(structure, ignoreCase = true) }
        _ecran.update { it.copy(annuaire = triees, annuaireDisponible = fiches != null) }
    }

    fun chercherAnnuaire(recherche: String, type: String?, domaine: String?): Job =
        action { lireAnnuaire(it, recherche, type, domaine) }

    /** Inscrit le compte dans l'annuaire (ou modifie son inscription). */
    fun enregistrerAnnuaire(
        domaines: List<String>,
        structure: String,
        localite: String,
        presentation: String,
        accepteCas: Boolean
    ): Job = action { s ->
        val retenus = domaines.filter { it in DomainesAnnuaire.TOUS }.take(DomainesAnnuaire.MAX)
        val fiche = s.inscrireAnnuaire(retenus, structure, localite, presentation, accepteCas)
        _ecran.update { e ->
            e.copy(
                monAnnuaire = (e.monAnnuaire ?: MonAnnuaire(allowed = true, kind = fiche.kind)).copy(entry = fiche),
                annuaire = e.annuaire.remplacer(fiche) { it.userId },
                message = translate("annuaire.enregistre")
            )
        }
    }

    /** Retire le compte de l'annuaire : on ne le trouve plus, on ne lui adresse plus de cas. */
    fun retirerAnnuaire(): Job = action { s ->
        s.retirerAnnuaire()
        _ecran.update { e ->
            e.copy(
                monAnnuaire = e.monAnnuaire?.copy(entry = null),
                annuaire = e.annuaire.filterNot { it.mine },
                message = translate("annuaire.retire")
            )
        }
    }

    fun choisirCourriels(choix: String): Job = action { s ->
        val retenu = s.choisirCourriels(choix)
        _ecran.update { it.copy(courriels = retenu) }
    }

    /** Lit les contacts proposés à l'envoi (correspondants récents, collègues), sans message d'erreur. */
    fun chargerContacts(): Job = viewModelScope.launch {
        val lus = lireOuNull("CasViewModel", "Contacts non lus") { fournisseur()?.contacts() }
        _ecran.update { it.copy(contacts = lus ?: ContactsCas()) }
    }

    /** Ajoute un contact (correspondant ou collègue) aux destinataires du prochain envoi. */
    fun ajouterContact(contact: ContactCas) = ajouterDestinataire(contact.commeFiche())

    /** Ajoute un destinataire au prochain envoi (5 au plus ; pas soi-même, ni un compte qui refuse les cas). */
    fun ajouterDestinataire(fiche: FicheAnnuaire) = _ecran.update { e ->
        val choisis = e.destinatairesChoisis
        val possible = !fiche.mine && fiche.acceptsCases && choisis.size < DESTINATAIRES_MAX &&
            choisis.none { it.userId == fiche.userId }
        if (possible) e.copy(destinatairesChoisis = choisis + fiche) else e
    }

    fun retirerDestinataire(userId: String) = _ecran.update { e ->
        e.copy(destinatairesChoisis = e.destinatairesChoisis.filter { it.userId != userId })
    }

    companion object {
        /** Destinataires d'un envoi, au plus (comme le serveur). */
        const val DESTINATAIRES_MAX = 5

        private const val RECHERCHE_MAX = 200
    }
}
