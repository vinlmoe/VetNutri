package fr.vetbrain.vetnutri_mp.Examens

import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.Sync.cheminEspace
import fr.vetbrain.vetnutri_mp.Sync.corpsJson
import fr.vetbrain.vetnutri_mp.Sync.lire
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import io.ktor.http.encodeURLPathPart
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.serialization.Serializable

/**
 * Notation d'examen en ligne vue de l'application (compte connecté) : côté étudiant (écoles,
 * examens ouverts, remise de la copie, note publiée) et côté enseignant (examens de l'école,
 * copies remises, notes et publication, clé d'inscription des étudiants).
 */
interface ServiceExamens {
    /** Épreuves sans compte, en salle surveillée. */
    val sessions: SessionsExamen

    // Étudiant
    suspend fun ecolesEtudiant(): List<EcoleEtudiant>

    /** Inscription par la clé de l'école ; renvoie le nom de l'école. */
    suspend fun rejoindreEcole(cle: String): String
    suspend fun quitterEcole(ecoleId: String)
    suspend fun definirNumeroEtudiant(ecoleId: String, numero: String): EcoleEtudiant
    suspend fun examensEtudiant(): List<ExamenEtudiant>

    /** Rend la copie (ou remplace la précédente, avant la clôture). */
    suspend fun rendreCopie(examenId: String, copieJson: String, numeroEtudiant: String?): ExamenEtudiant

    // Enseignant
    /** Écoles dont le compte est membre (avec son rôle). */
    suspend fun ecolesEnseignant(): List<EspaceApi>

    /** Crée une école (le compte en devient responsable). */
    suspend fun creerEcole(nom: String): EspaceApi

    /** Dépose une demande de création d'école, validée par un administrateur du site. */
    suspend fun demanderEcole(nom: String)
    suspend fun examens(ecoleId: String): List<ExamenEnLigne>
    suspend fun creerExamen(ecoleId: String, saisie: SaisieExamen): ExamenEnLigne
    suspend fun modifierExamen(ecoleId: String, examenId: String, saisie: SaisieExamen): ExamenEnLigne
    suspend fun supprimerExamen(ecoleId: String, examenId: String)
    suspend fun copiesRemises(ecoleId: String, examenId: String, avecCopies: Boolean): List<CopieRemise>

    /** Les mêmes, avec les questions et les réponses des épreuves sans compte, mais sans les copies. */
    suspend fun reponsesRemises(ecoleId: String, examenId: String): List<CopieRemise>
    suspend fun enregistrerNotes(ecoleId: String, examenId: String, notes: List<NoteAEnvoyer>): NotesEnregistrees

    /** Publie (après la clôture seulement : 409 exam_still_open avant) ou dépublie les notes. */
    suspend fun publierNotes(ecoleId: String, examenId: String, publier: Boolean): ExamenEnLigne

    suspend fun etudiants(ecoleId: String): List<EtudiantInscrit>

    /** Groupes d'étudiants de l'école. 404 : serveur antérieur. */
    suspend fun groupes(ecoleId: String): List<GroupeEtudiants> = emptyList()
    suspend fun creerCleEtudiants(ecoleId: String, joursValidite: Int, utilisations: Int): CleInvitationEtudiants
}

/** [ServiceExamens] par l'API, pour les deux clients (voir [AppelApi]). */
class ClientExamens(private val api: AppelApi) : ServiceExamens {
    override val sessions: SessionsExamen = ClientSessionsExamen(api)

    private fun examen(ecoleId: String, id: String) = cheminEspace(ecoleId, "/exams/${id.encodeURLPathPart()}")
    private fun inscription(ecoleId: String) = "/student/schools/${ecoleId.encodeURLPathPart()}"
    private fun corpsEcole(nom: String) = corpsJson(CorpsEcole(TYPE_ECOLE, nom.trim()))

    override suspend fun ecolesEtudiant(): List<EcoleEtudiant> =
        api.lire<ReponseEcolesEtudiant>("GET", "/student/schools").schools

    override suspend fun rejoindreEcole(cle: String): String =
        api.lire<ReponseRejoindre>("POST", "/invitations/redeem", corpsJson(CorpsCle(cle.trim()))).workspace.name

    override suspend fun quitterEcole(ecoleId: String) {
        api.appelJson("DELETE", inscription(ecoleId))
    }

    override suspend fun definirNumeroEtudiant(ecoleId: String, numero: String): EcoleEtudiant =
        api.lire("PATCH", inscription(ecoleId), corpsJson(CorpsNumero(numero.trim())))

    override suspend fun examensEtudiant(): List<ExamenEtudiant> =
        api.lire<ReponseExamensEtudiant>("GET", "/student/exams").exams

    override suspend fun rendreCopie(examenId: String, copieJson: String, numeroEtudiant: String?): ExamenEtudiant {
        val corps = corpsJson(CorpsRemise(copieJson, numeroEtudiant.ouNullSiVide()))
        return api.lire("POST", "/student/exams/${examenId.encodeURLPathPart()}/submission", corps)
    }

    override suspend fun ecolesEnseignant(): List<EspaceApi> =
        api.lire<ReponseEspacesExamens>("GET", "/workspaces").workspaces.filter { it.type == TYPE_ECOLE }

    override suspend fun creerEcole(nom: String): EspaceApi = api.lire("POST", "/workspaces", corpsEcole(nom))

    override suspend fun demanderEcole(nom: String) {
        api.appelJson("POST", "/workspace-requests", corpsEcole(nom))
    }

    override suspend fun examens(ecoleId: String): List<ExamenEnLigne> =
        api.lire<ReponseExamens>("GET", cheminEspace(ecoleId, "/exams")).exams

    override suspend fun creerExamen(ecoleId: String, saisie: SaisieExamen): ExamenEnLigne =
        api.lire("POST", cheminEspace(ecoleId, "/exams"), corpsJson(saisie.copy(rowVersion = null)))

    override suspend fun modifierExamen(ecoleId: String, examenId: String, saisie: SaisieExamen): ExamenEnLigne =
        api.lire("PATCH", examen(ecoleId, examenId), corpsJson(saisie))

    override suspend fun supprimerExamen(ecoleId: String, examenId: String) {
        api.appelJson("DELETE", examen(ecoleId, examenId))
    }

    /**
     * Avec les copies, le serveur répond par pages bornées en volume (`nextOffset` : page suivante) :
     * elles sont lues l'une après l'autre.
     */
    override suspend fun copiesRemises(ecoleId: String, examenId: String, avecCopies: Boolean): List<CopieRemise> {
        val chemin = "${examen(ecoleId, examenId)}/submissions"
        if (!avecCopies) return api.lire<ReponseCopiesRemises>("GET", chemin).submissions
        val copies = mutableListOf<CopieRemise>()
        var debut: Int? = 0
        while (debut != null) {
            val page = api.lire<ReponseCopiesRemises>("GET", "$chemin?withCopies=1&offset=$debut")
            copies += page.submissions
            // Une page suivante qui n'avance pas (réponse incohérente) arrête la lecture.
            debut = page.nextOffset?.takeIf { it > debut }
        }
        return copies
    }

    override suspend fun reponsesRemises(ecoleId: String, examenId: String): List<CopieRemise> =
        api.lire<ReponseCopiesRemises>("GET", "${examen(ecoleId, examenId)}/submissions?withAnswers=1").submissions

    override suspend fun enregistrerNotes(
        ecoleId: String,
        examenId: String,
        notes: List<NoteAEnvoyer>
    ): NotesEnregistrees = api.lire("PUT", "${examen(ecoleId, examenId)}/results", corpsJson(CorpsNotes(notes)))

    override suspend fun publierNotes(ecoleId: String, examenId: String, publier: Boolean): ExamenEnLigne {
        val chemin = "${examen(ecoleId, examenId)}/results/publish"
        return if (publier) api.lire("POST", chemin, "{}") else api.lire("DELETE", chemin)
    }

    override suspend fun etudiants(ecoleId: String): List<EtudiantInscrit> =
        api.lire<ReponseEtudiants>("GET", cheminEspace(ecoleId, "/students")).students

    override suspend fun groupes(ecoleId: String): List<GroupeEtudiants> =
        api.lire<ReponseGroupes>("GET", cheminEspace(ecoleId, "/student-groups")).groups

    override suspend fun creerCleEtudiants(
        ecoleId: String,
        joursValidite: Int,
        utilisations: Int
    ): CleInvitationEtudiants {
        val expiration = Clock.System.now() + joursValidite.coerceIn(1, 365).days
        // Secondes entières (format accepté par le serveur : ISO 8601 UTC)
        val iso = Instant.fromEpochSeconds(expiration.epochSeconds).toString()
        val corps = corpsJson(CorpsInvitation(ROLE_ETUDIANT, iso, utilisations.coerceIn(1, 10000)))
        return api.lire("POST", cheminEspace(ecoleId, "/invitations"), corps)
    }

    @Serializable
    private data class CorpsEcole(val type: String, val name: String)

    @Serializable
    private data class ReponseEspacesExamens(val workspaces: List<EspaceApi> = emptyList())

    companion object {
        const val TYPE_ECOLE = "ecole"
        const val ROLE_ETUDIANT = "etudiant"
    }
}
