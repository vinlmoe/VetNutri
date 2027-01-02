package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Compte.ERREUR_VALIDATION_ORGANISATION
import fr.vetbrain.vetnutri_mp.Data.preparerCopieARendre
import fr.vetbrain.vetnutri_mp.Examens.ArchiveCopies
import fr.vetbrain.vetnutri_mp.Examens.CopieRemise
import fr.vetbrain.vetnutri_mp.Examens.EcoleEtudiant
import fr.vetbrain.vetnutri_mp.Examens.EtatExamen
import fr.vetbrain.vetnutri_mp.Examens.EtudiantInscrit
import fr.vetbrain.vetnutri_mp.Examens.ExamenEnLigne
import fr.vetbrain.vetnutri_mp.Examens.ExamenEtudiant
import fr.vetbrain.vetnutri_mp.Examens.GroupeEtudiants
import fr.vetbrain.vetnutri_mp.Examens.SaisieExamen
import fr.vetbrain.vetnutri_mp.Examens.ServiceExamens
import fr.vetbrain.vetnutri_mp.Sync.siPresente
import fr.vetbrain.vetnutri_mp.Export.exporterZip
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.orUserError
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update

/** État de l'écran « Examens en ligne » (et du dialogue « Rendre ma copie »). */
data class EcranExamens(
    /** null : pas encore vérifié ; faux : aucun compte connecté (fonction indisponible). */
    val disponible: Boolean? = null,
    val chargement: Boolean = false,
    val message: String? = null,
    val erreur: String? = null,
    // Étudiant
    val ecoles: List<EcoleEtudiant> = emptyList(),
    val examensEtudiant: List<ExamenEtudiant> = emptyList(),
    /** Dernière remise faite depuis le dialogue (confirmation). */
    val remiseFaite: ExamenEtudiant? = null,
    // Enseignant
    val ecolesEnseignant: List<EspaceApi> = emptyList(),
    val ecoleId: String? = null,
    val examens: List<ExamenEnLigne> = emptyList(),
    /** Examen dont les copies sont affichées. */
    val examenOuvert: String? = null,
    val copies: List<CopieRemise> = emptyList(),
    val etudiants: List<EtudiantInscrit> = emptyList(),
    /** Groupes à qui un examen peut être réservé ; vide : aucun, ou serveur antérieur. */
    val groupes: List<GroupeEtudiants> = emptyList(),
    /** Clé d'inscription des étudiants, montrée une seule fois. */
    val cleEtudiants: String? = null
) {
    /** Écoles où le compte peut publier des examens (vétérinaire ou responsable). */
    val ecolesEnseignantes: List<EspaceApi>
        get() = ecolesEnseignant.filter { it.role in ExamGradingViewModel.ROLES_ENSEIGNANT }

    /** Examens où l'étudiant peut rendre sa copie maintenant. */
    val examensOuverts: List<ExamenEtudiant> get() = examensEtudiant.filter { it.open }

    /** L'écran pour l'école [id] : rien ne reste de la précédente. */
    internal fun pourEcole(id: String) = copy(
        ecoleId = id, examens = emptyList(), etudiants = emptyList(), groupes = emptyList(),
        examenOuvert = null, copies = emptyList(), cleEtudiants = null
    )
}

/**
 * Notation d'examen en ligne : écran « Examens en ligne » (étudiant : écoles, examens, remises,
 * notes publiées ; enseignant : examens d'une école, copies remises, publication des notes, clé
 * d'inscription) et dialogue « Rendre ma copie » de la fiche animal. [fournisseur] donne le
 * service du compte connecté (null sans compte : fonction indisponible).
 */
class ExamensEnLigneViewModel(
    private val fournisseur: suspend () -> ServiceExamens?,
    private val dispatcher: CoroutineDispatcher = AppDispatchers.Main,
    /** Fiches où choisir le cas d'une épreuve sans compte ; null : épreuves non proposées. */
    private val cas: CasDeLaBase? = null,
    private val site: () -> String = { "" },
    /** Écrit l'archive (boîte « Enregistrer sous » ou téléchargement) ; faux : abandonné. */
    private val enregistrerZip: suspend (contenu: ByteArray, nomFichier: String) -> Boolean = ::exporterZip
) : ServeurViewModel<ServiceExamens, EcranExamens>(EcranExamens(), "ExamensEnLigne", fournisseur, dispatcher) {
    override fun EcranExamens.indisponible() = copy(disponible = false, chargement = false)
    override fun EcranExamens.enCours() = copy(disponible = true, chargement = true, erreur = null)
    override fun EcranExamens.echec(e: Exception) = copy(erreur = translate("examens.erreur", e.messageLisible()))
    override fun EcranExamens.termine() = copy(chargement = false)

    /** Épreuve sans compte de l'[examen], en salle surveillée ; null si elle n'est pas proposée ici. */
    fun session(examen: ExamenEnLigne): SessionExamenViewModel? {
        val ecole = _ecran.value.ecoleId
        if (cas == null || ecole == null) return null
        return SessionExamenViewModel(
            fournisseur, ecole, examen.id, cas, site, apresRamassage = { charger() }, dispatcher = dispatcher
        )
    }

    val epreuvesPossibles: Boolean get() = cas != null

    fun effacerMessage() = _ecran.update { it.copy(message = null, erreur = null) }

    /** [action] sur l'école choisie ; sans école, l'utilisateur en est averti. */
    private fun actionEcole(bloc: suspend (service: ServiceExamens, ecoleId: String) -> Unit): Job = action { s ->
        val ecole = _ecran.value.ecoleId.orUserError(translate("erreur.raison.ecoleAChoisir")) ?: return@action
        bloc(s, ecole)
    }

    private suspend fun lireEtudiant(s: ServiceExamens) {
        val ecoles = s.ecolesEtudiant()
        val examens = s.examensEtudiant()
        _ecran.update { it.copy(ecoles = ecoles, examensEtudiant = examens) }
    }

    /** Relit les écoles et examens de l'étudiant, et les écoles où il enseigne. */
    fun charger(): Job = action { s ->
        val enseignant = s.ecolesEnseignant()
        lireEtudiant(s)
        _ecran.update { e ->
            val lu = e.copy(ecolesEnseignant = enseignant)
            val choisie = e.ecoleId?.takeIf { id -> enseignant.any { it.id == id } }
            lu.copy(ecoleId = choisie ?: lu.ecolesEnseignantes.firstOrNull()?.id)
        }
        _ecran.value.ecoleId?.let { chargerEcole(s, it) }
    }

    /** Étudiant : seulement ses écoles et examens (dialogue « Rendre ma copie »). */
    fun chargerEtudiant(): Job = action { lireEtudiant(it) }

    fun rejoindreEcole(cle: String): Job = action { s ->
        if (cle.isBlank()) return@action
        val nom = s.rejoindreEcole(cle)
        _ecran.update { it.copy(message = translate("examens.ecoleRejointe", nom)) }
        lireEtudiant(s)
    }

    fun definirNumero(ecoleId: String, numero: String): Job = action { s ->
        val ecole = s.definirNumeroEtudiant(ecoleId, numero)
        _ecran.update { e ->
            e.copy(
                ecoles = e.ecoles.map { if (it.workspaceId == ecoleId) ecole else it },
                message = translate("examens.numeroEnregistre")
            )
        }
    }

    fun quitterEcole(ecoleId: String): Job = action { s ->
        s.quitterEcole(ecoleId)
        lireEtudiant(s)
    }

    /**
     * Rend la copie de l'examen [examenId] : export de l'animal ([exporterAnimal], JSON de l'export
     * d'un animal) réduit à la consultation [consultationId] ([preparerCopieARendre]).
     */
    fun rendreCopie(
        examenId: String,
        consultationId: String?,
        numero: String?,
        exporterAnimal: suspend () -> String
    ): Job = action { s ->
        val examen = _ecran.value.examensEtudiant.firstOrNull { it.id == examenId }
            .orUserError(translate("erreur.raison.examenFerme")) ?: return@action
        val consultation = consultationId.orUserError(translate("erreur.raison.consultationAChoisir"))
            ?: return@action
        val copie = preparerCopieARendre(exporterAnimal(), consultation, examen.examCode, examen.exerciseCode, numero)
        val rendu = s.rendreCopie(examen.id, copie, numero)
        _ecran.update { e ->
            e.copy(
                examensEtudiant = e.examensEtudiant.map { if (it.id == rendu.id) rendu else it },
                remiseFaite = rendu,
                message = translate("examens.copieRendue", rendu.title, (rendu.submission?.attempt ?: 1).toString())
            )
        }
    }

    private suspend fun chargerEcole(s: ServiceExamens, ecoleId: String) {
        val examens = s.examens(ecoleId)
        val etudiants = s.etudiants(ecoleId)
        val groupes = siPresente { s.groupes(ecoleId) }.orEmpty()
        _ecran.update { it.copy(examens = examens, etudiants = etudiants, groupes = groupes) }
        val ouvert = _ecran.value.examenOuvert
        if (examens.any { it.id == ouvert }) ouvert?.let { lireCopies(s, ecoleId, it) }
    }

    private suspend fun lireCopies(s: ServiceExamens, ecoleId: String, examenId: String) {
        val copies = s.copiesRemises(ecoleId, examenId, avecCopies = false)
        _ecran.update { it.copy(copies = copies) }
    }

    fun choisirEcole(ecoleId: String): Job {
        _ecran.update { it.pourEcole(ecoleId) }
        return action { s -> chargerEcole(s, ecoleId) }
    }

    fun creerEcole(nom: String): Job = action { s ->
        if (nom.isBlank()) return@action
        val ecole = try {
            s.creerEcole(nom)
        } catch (e: ApiException) {
            if (e.code != ERREUR_VALIDATION_ORGANISATION) throw e
            // Création réservée aux administrateurs : la demande part à leur validation.
            s.demanderEcole(nom)
            _ecran.update { it.copy(message = translate("organisation.demandeEnvoyee", nom.trim())) }
            return@action
        }
        val ecoles = s.ecolesEnseignant()
        _ecran.update {
            it.pourEcole(ecole.id)
                .copy(ecolesEnseignant = ecoles, message = translate("examens.ecoleCreee", ecole.name))
        }
    }

    /** Crée ([examenId] null) ou modifie un examen de l'école choisie. */
    fun enregistrerExamen(examenId: String?, saisie: SaisieExamen): Job = actionEcole { s, ecole ->
        if (examenId == null) s.creerExamen(ecole, saisie) else s.modifierExamen(ecole, examenId, saisie)
        _ecran.update { it.copy(message = translate("examens.examenEnregistre", saisie.title)) }
        chargerEcole(s, ecole)
    }

    /** Publie, clôt ou rouvre un examen (contrôle de la version lue). */
    fun changerEtat(examen: ExamenEnLigne, etat: String): Job = actionEcole { s, ecole ->
        require(etat in EtatExamen.TOUS)
        val saisie = SaisieExamen(
            examen.examCode, examen.exerciseCode, examen.title, examen.instructions,
            examen.opensAt, examen.closesAt, etat, examen.rowVersion
        )
        s.modifierExamen(ecole, examen.id, saisie)
        chargerEcole(s, ecole)
    }

    fun supprimerExamen(examen: ExamenEnLigne): Job = actionEcole { s, ecole ->
        s.supprimerExamen(ecole, examen.id)
        if (_ecran.value.examenOuvert == examen.id) refermerCopies()
        chargerEcole(s, ecole)
    }

    private fun refermerCopies() = _ecran.update { it.copy(examenOuvert = null, copies = emptyList()) }

    /** Affiche (ou masque) les copies remises d'un examen. */
    fun basculerCopies(examenId: String): Job {
        if (_ecran.value.examenOuvert == examenId) {
            refermerCopies()
            return Job().apply { complete() }
        }
        _ecran.update { it.copy(examenOuvert = examenId, copies = emptyList()) }
        return action { s -> _ecran.value.ecoleId?.let { lireCopies(s, it, examenId) } }
    }

    /** Télécharge toutes les copies remises d'un examen, avec leur liste ([ArchiveCopies]). */
    fun telechargerCopies(examen: ExamenEnLigne): Job = actionEcole { s, ecole ->
        val copies = s.copiesRemises(ecole, examen.id, avecCopies = true)
        if (copies.isEmpty()) {
            _ecran.update { it.copy(message = translate("examens.aucuneCopie")) }
            return@actionEcole
        }
        val entetes = COLONNES_ARCHIVE.map { translate("examens.archive.$it") }
        val codes = listOf(examen.examCode, examen.exerciseCode).map(ArchiveCopies::nomSur).filter { it.isNotEmpty() }
        val nom = (listOf("copies") + codes).joinToString("_") + ".zip"
        val ecrit = enregistrerZip(ArchiveCopies.creer(copies, entetes), nom)
        val cle = if (ecrit) "examens.archive.fait" else "examens.archive.abandon"
        _ecran.update { it.copy(message = translate(cle, copies.size.toString())) }
    }

    /** Dépublie (ou republie) les notes déjà envoyées depuis la notation. */
    fun publierNotes(examen: ExamenEnLigne, publier: Boolean): Job = actionEcole { s, ecole ->
        s.publierNotes(ecole, examen.id, publier)
        val cle = if (publier) "examens.notesPubliees" else "examens.notesDepubliees"
        _ecran.update { it.copy(message = translate(cle)) }
        chargerEcole(s, ecole)
    }

    fun creerCleEtudiants(joursValidite: Int, utilisations: Int): Job = actionEcole { s, ecole ->
        val cle = s.creerCleEtudiants(ecole, joursValidite, utilisations)
        _ecran.update { it.copy(cleEtudiants = cle.key) }
    }

    private companion object {
        /** Colonnes de la liste des copies, dans l'ordre de [ArchiveCopies]. */
        val COLONNES_ARCHIVE =
            listOf("fichier", "etudiant", "courriel", "numero", "animal", "remise", "date", "note", "bareme", "cas")
    }
}
