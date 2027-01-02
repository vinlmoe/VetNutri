package fr.vetbrain.vetnutri_mp.Examens

import fr.vetbrain.vetnutri_mp.AccesPublics.CodeSaisi
import fr.vetbrain.vetnutri_mp.AccesPublics.codeLisible
import fr.vetbrain.vetnutri_mp.AccesPublics.codeSaisi
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.cheminEspace
import fr.vetbrain.vetnutri_mp.Sync.corpsJson
import fr.vetbrain.vetnutri_mp.Sync.lire
import fr.vetbrain.vetnutri_mp.Sync.siPresente
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.Serializable

/*
 * Connexion d'examen sans compte, côté enseignant : les cas, les questions, le code de la session et la liste des
 * étudiants autorisés (`/workspaces/{id}/exams/{examId}/session`).
 */

/** Étudiant autorisé à composer. */
@Serializable
data class EtudiantAutorise(
    val id: String,
    val identifier: String,
    /** Nom donné par l'école. */
    val name: String? = null,
    /** Nom réécrit par l'étudiant à son entrée. */
    val correctedName: String? = null,
    /** Voir [EtatPoste]. */
    val state: String = EtatPoste.ATTENDU,
    /** Nombre d'entrées dans l'épreuve. */
    val connections: Int = 0,
    val connectedAt: String? = null,
    /** Il a confirmé son nom et s'est engagé à ne pas tricher, à sa première entrée. */
    val pledgedAt: String? = null,
    val savedAt: String? = null,
    val submittedAt: String? = null,
    /** Copie ramassée : [submittedAt] est l'heure du ramassage, [savedAt] celle du dernier travail. */
    val collected: Boolean = false,
    /** Première remise, gardée si l'étudiant a pu revenir. */
    val firstSubmittedAt: String? = null,
    /** Cas reçus, à partir de 1 ; vide avant sa première entrée. */
    val caseNumbers: List<Int> = emptyList(),
    val validatedCases: Int = 0,
    /** Départ individuel : fin de son temps, une fois commencé. */
    val endsAt: String? = null,
    /** Départ individuel : minutes ajoutées par l'enseignant. */
    val extraMinutes: Int = 0,
    /**
     * Code personnel qui rouvre sa copie corrigée, une fois les notes publiées ; départ individuel : il ouvre aussi
     * l'épreuve.
     */
    val reviewCode: String? = null
) {
    val nom: String? get() = correctedName ?: name
}

object EtatPoste {
    /** Jamais entré. */
    const val ATTENDU = "waiting"
    const val CONNECTE = "connected"
    /** Poste sans nouvelles : fermé, ou réseau coupé. */
    const val SILENCIEUX = "silent"
    /** Peut entrer de nouveau. */
    const val AUTORISE = "allowed"
    const val RENDU = "submitted"
    val TOUS = listOf(ATTENDU, CONNECTE, SILENCIEUX, AUTORISE, RENDU)
}

/** Cas donné à traiter ; avec plusieurs, voir [SessionExamen.casParEtudiant]. */
@Serializable
data class CasDonne(
    val id: String,
    val number: Int = 1,
    val title: String = "",
    /** Fiche donnée sans ses valeurs : l'étudiant les saisit d'après l'énoncé ([statement]). */
    val blank: Boolean = false,
    val statement: String? = null
)

/** Session sans compte d'un examen. */
@Serializable
data class SessionExamen(
    val code: String = "",
    val cases: List<CasDonne> = emptyList(),
    val questions: List<QuestionExamen> = emptyList(),
    /** Nombre de rations que l'étudiant doit proposer, pour chaque cas. */
    val proposedRations: Int = 1,
    /** Nombre de cas de chaque étudiant, tirés au sort ; 0 : tous. */
    val casesPerStudent: Int = 1,
    /** Départ individuel : minutes pour composer, entre l'ouverture et la clôture ; null : tous ensemble. */
    val durationMinutes: Int? = null,
    val candidates: List<EtudiantAutorise> = emptyList()
) {
    val departIndividuel: Boolean get() = durationMinutes != null

    /** Cas que chaque étudiant reçoit vraiment. */
    val casParEtudiant: Int get() = if (casesPerStudent == 0) cases.size else minOf(casesPerStudent, cases.size)

    /** Un étudiant est entré : les cas, les questions et le nombre de rations ne changent plus. */
    val commencee: Boolean get() = candidates.any { it.connectedAt != null }
}

/** Rations à proposer, au plus (serveur : `ExamSessions::MAX_RATIONS`). */
const val MAX_RATIONS_A_PROPOSER = 10

/** Temps proposés pour composer, en minutes (serveur : `ExamSessions::DUREE_MIN` à `DUREE_MAX`). */
val DUREES_PROPOSEES = listOf(15, 20, 30, 45, 60, 75, 90, 120, 150, 180, 240, 300, 360)

/** Temps que l'enseignant peut ajouter à un étudiant, en minutes. */
val MINUTES_A_AJOUTER = listOf(5, 10, 15, 20, 30, 45, 60)

/** Longueur d'un énoncé, au plus (serveur : `ExamSessions::ENONCE_MAX`). */
const val MAX_ENONCE = 8000

/** Étudiant à ajouter à la liste. */
@Serializable
data class EtudiantAAjouter(val identifier: String, val name: String? = null)

/**
 * Lit une liste collée, un étudiant par ligne : identifiant, puis nom après une tabulation (tableur), un
 * point-virgule ou une virgule. Les colonnes suivantes complètent le nom (nom ; prénom).
 */
fun lireListeEtudiants(texte: String): List<EtudiantAAjouter> = texte.lines().mapNotNull { ligne ->
    val colonnes = ligne.split('\t', ';', ',').map { it.trim().trim('"').trim() }
    val nom = colonnes.drop(1).filter { it.isNotEmpty() }.joinToString(" ")
    colonnes.first().ouNullSiVide()?.let { EtudiantAAjouter(it, nom.ouNullSiVide()) }
}.distinctBy { it.identifier.uppercase() }

/** Codes de relecture des étudiants qui ont rendu leur copie : identifiant, nom et code, à coller dans un tableur. */
fun codesDeRelecture(etudiants: List<EtudiantAutorise>): String = etudiants
    .filter { it.submittedAt != null && it.reviewCode != null }
    .joinToString("\n", transform = ::ligneDuCode)

/** Départ individuel : identifiant, nom, code personnel et lien d'entrée de chaque étudiant, pour un tableur. */
fun codesPersonnels(etudiants: List<EtudiantAutorise>, site: String): String = etudiants
    .filter { it.reviewCode != null }
    .joinToString("\n") { "${ligneDuCode(it)}\t${lienDExamen(site, it.reviewCode.orEmpty())}" }

private fun ligneDuCode(e: EtudiantAutorise) = "${e.identifier}\t${e.nom.orEmpty()}\t${codeLisible(e.reviewCode.orEmpty())}"

/** Ancre de la page d'examen ; avec « = », le code de la session suit. */
const val ANCRE_EXAMEN = "#examen"

/** Lien à donner aux étudiants : il ouvre la page d'examen, code rempli. */
fun lienDExamen(site: String, code: String): String = "${site.trimEnd('/')}/$ANCRE_EXAMEN=${CodeSaisi(code).adresse}"

/** Code de session tapé, ou lien collé, dans [texte] ; null : ce n'est pas un code. */
fun codeDExamen(texte: String): String? =
    codeSaisi(texte.substringAfter("$ANCRE_EXAMEN="))?.takeIf { it.numero == null }?.code

/** Gestion des sessions par l'enseignant. */
interface SessionsExamen {
    /** Session de l'examen ; null s'il n'en a pas. */
    suspend fun session(ecoleId: String, examenId: String): SessionExamen?

    /**
     * Ouvre la session s'il le faut, et ajoute le cas [contenu] (fiche anonymisée) ; [enonceARemplir] : la fiche est
     * sans valeurs, et l'étudiant la remplit d'après cet énoncé.
     */
    suspend fun ajouterUnCas(
        ecoleId: String, examenId: String, titre: String, contenu: String, enonceARemplir: String? = null
    ): SessionExamen
    suspend fun retirerUnCas(ecoleId: String, examenId: String, casId: String): SessionExamen

    /** Remplace toutes les questions. */
    suspend fun poserLesQuestions(
        ecoleId: String, examenId: String, questions: List<QuestionExamen>
    ): SessionExamen
    suspend fun demanderLesRations(ecoleId: String, examenId: String, nombre: Int): SessionExamen

    /** Cas de chaque étudiant ; 0 : tous. */
    suspend fun donnerDesCas(ecoleId: String, examenId: String, nombre: Int): SessionExamen

    /** Départ individuel : [minutes] pour composer ; 0 : tous ensemble, jusqu'à la clôture. */
    suspend fun fixerLaDuree(ecoleId: String, examenId: String, minutes: Int): SessionExamen
    suspend fun nouveauCode(ecoleId: String, examenId: String): SessionExamen
    suspend fun ajouter(ecoleId: String, examenId: String, etudiants: List<EtudiantAAjouter>): SessionExamen
    suspend fun retirer(ecoleId: String, examenId: String, etudiantId: String): SessionExamen

    /** Laisse l'étudiant entrer de nouveau ; son poste actuel est coupé. */
    suspend fun autoriser(ecoleId: String, examenId: String, etudiantId: String): SessionExamen

    /** Départ individuel : [minutes] de plus pour un étudiant ; sa copie rendue se rouvre. */
    suspend fun donnerDuTemps(ecoleId: String, examenId: String, etudiantId: String, minutes: Int): SessionExamen

    /** Ramasse les copies non rendues d'un examen terminé ; leur nombre. */
    suspend fun ramasser(ecoleId: String, examenId: String): Int
}

/** [SessionsExamen] par l'API, pour les deux clients (voir [AppelApi]). */
class ClientSessionsExamen(private val api: AppelApi) : SessionsExamen {
    private fun chemin(ecoleId: String, examenId: String, suite: String = "") =
        cheminEspace(ecoleId, "/exams/${examenId.encodeURLPathPart()}/session$suite")

    private suspend fun changer(methode: String, chemin: String, corps: String? = null): SessionExamen =
        api.lire<Reponse>(methode, chemin, corps).session ?: SessionExamen()

    // 404 : serveur antérieur
    override suspend fun session(ecoleId: String, examenId: String): SessionExamen? =
        siPresente { api.lire<Reponse>("GET", chemin(ecoleId, examenId)).session }

    override suspend fun ajouterUnCas(
        ecoleId: String, examenId: String, titre: String, contenu: String, enonceARemplir: String?
    ) = changer(
        "POST", chemin(ecoleId, examenId, "/cases"),
        corpsJson(Cas(titre, contenu, blank = enonceARemplir != null, statement = enonceARemplir))
    )

    override suspend fun retirerUnCas(ecoleId: String, examenId: String, casId: String) =
        changer("DELETE", chemin(ecoleId, examenId, "/cases/${casId.encodeURLPathPart()}"))

    override suspend fun poserLesQuestions(ecoleId: String, examenId: String, questions: List<QuestionExamen>) =
        changer("PUT", chemin(ecoleId, examenId), corpsJson(CorpsQuestions(questions)))

    override suspend fun demanderLesRations(ecoleId: String, examenId: String, nombre: Int) =
        changer("PUT", chemin(ecoleId, examenId), corpsJson(CorpsRations(nombre)))

    override suspend fun donnerDesCas(ecoleId: String, examenId: String, nombre: Int) =
        changer("PUT", chemin(ecoleId, examenId), corpsJson(CorpsCas(nombre)))

    override suspend fun fixerLaDuree(ecoleId: String, examenId: String, minutes: Int) =
        changer("PUT", chemin(ecoleId, examenId), corpsJson(CorpsDuree(minutes)))

    override suspend fun nouveauCode(ecoleId: String, examenId: String) =
        changer("POST", chemin(ecoleId, examenId, "/code"), "{}")

    override suspend fun ajouter(ecoleId: String, examenId: String, etudiants: List<EtudiantAAjouter>) =
        changer("POST", chemin(ecoleId, examenId, "/candidates"), corpsJson(CorpsEtudiants(etudiants)))

    override suspend fun retirer(ecoleId: String, examenId: String, etudiantId: String) =
        changer("DELETE", etudiant(ecoleId, examenId, etudiantId))

    override suspend fun autoriser(ecoleId: String, examenId: String, etudiantId: String) =
        changer("POST", etudiant(ecoleId, examenId, etudiantId) + "/allow", "{}")

    override suspend fun donnerDuTemps(ecoleId: String, examenId: String, etudiantId: String, minutes: Int) =
        changer("POST", etudiant(ecoleId, examenId, etudiantId) + "/time", corpsJson(CorpsTemps(minutes)))

    override suspend fun ramasser(ecoleId: String, examenId: String): Int =
        api.lire<Ramassage>("POST", chemin(ecoleId, examenId, "/collect"), "{}").collected

    private fun etudiant(ecoleId: String, examenId: String, id: String) =
        chemin(ecoleId, examenId, "/candidates/${id.encodeURLPathPart()}")

    @Serializable
    private data class Reponse(val session: SessionExamen? = null)

    @Serializable
    private data class Ramassage(val collected: Int = 0)

    @Serializable
    private data class Cas(val title: String, val content: String, val blank: Boolean, val statement: String?)

    @Serializable
    private data class CorpsRations(val proposedRations: Int)

    @Serializable
    private data class CorpsCas(val casesPerStudent: Int)

    @Serializable
    private data class CorpsDuree(val durationMinutes: Int)

    @Serializable
    private data class CorpsTemps(val minutes: Int)

    @Serializable
    private data class CorpsQuestions(val questions: List<QuestionExamen>)

    @Serializable
    private data class CorpsEtudiants(val candidates: List<EtudiantAAjouter>)
}
