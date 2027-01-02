package fr.vetbrain.vetnutri_mp.Examens

import fr.vetbrain.vetnutri_mp.EnLigne.SourceValeursNutritives
import fr.vetbrain.vetnutri_mp.EnLigne.corpsValeursDesAliments
import fr.vetbrain.vetnutri_mp.EnLigne.lireValeursDesAliments
import fr.vetbrain.vetnutri_mp.EnLigne.lireValeursDuLibelle
import fr.vetbrain.vetnutri_mp.Sync.ClientSansCompte
import fr.vetbrain.vetnutri_mp.Sync.corpsJson
import fr.vetbrain.vetnutri_mp.Sync.decoderReponse
import io.ktor.client.HttpClient
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.Serializable

/** Étudiant à qui appartient l'identifiant tapé : il confirme son nom avant d'entrer. */
@Serializable
data class IdentiteAConfirmer(
    val title: String = "",
    val identifier: String = "",
    val name: String? = null,
    /** Départ individuel : temps qu'il a, ou aura en commençant maintenant ; null : tous composent ensemble. */
    val remainingSeconds: Long? = null,
    /** Son temps court déjà : il revient. */
    val started: Boolean = false
)

/** Un des cas de l'étudiant : sa copie, ses questions et sa validation ne dépendent pas des autres. */
@Serializable
data class CasDEpreuve(
    val id: String = "",
    /** Énoncé du cas, quand la fiche est à remplir. */
    val statement: String? = null,
    /** La fiche est donnée sans ses valeurs : l'identité se saisit aussi. */
    val blank: Boolean = false,
    /** Dernier enregistrement de la copie ou des réponses. */
    val savedAt: String? = null,
    /** Le cas est rendu : sa copie ne change plus. */
    val validatedAt: String? = null,
    /** Questions déjà données ; celles d'après le cas, une fois qu'il est validé. */
    val questions: List<QuestionPosee> = emptyList(),
    val answers: Map<String, ReponseQuestion> = emptyMap(),
    /** Des questions suivent le cas : il se valide avant de rendre la copie. */
    val questionsAfter: Boolean = false
) {
    val valide: Boolean get() = validatedAt != null
    val aValider: Boolean get() = questionsAfter && !valide

    /** Vrai si la réponse à [question] peut encore changer. */
    fun ouverte(question: QuestionPosee): Boolean = (question.placement == MomentQuestion.APRES) == valide
}

/** Épreuve vue du poste d'un étudiant, sans compte ; [token] : seulement à l'entrée. */
@Serializable
data class Epreuve(
    val token: String? = null,
    val title: String = "",
    val instructions: String? = null,
    /** Nombre de rations à proposer, pour chaque cas. */
    val proposedRations: Int = 1,
    val examCode: String = "",
    val exerciseCode: String = "",
    val closesAt: String,
    /** Heure du serveur : celle d'un poste de salle peut être fausse. */
    val serverTime: String,
    val identifier: String = "",
    val name: String? = null,
    /** Cas à traiter, dans l'ordre de l'examen. */
    val cases: List<CasDEpreuve> = emptyList()
) {
    /** Dernier enregistrement, tous cas confondus. */
    val savedAt: String? get() = cases.mapNotNull { it.savedAt }.maxOrNull()
}

/** Ce qui part d'un cas à la remise. */
@Serializable
data class CopieDuCas(val case: String, val copy: String, val answers: Map<String, ReponseQuestion>)

/** Remise d'une copie ; [reviewCode] : code personnel qui la rouvrira, corrigée. */
@Serializable
data class CopieRendue(val submittedAt: String? = null, val reviewCode: String? = null)

/** Copie corrigée que son auteur relit, une fois les notes publiées : un cas ou plusieurs. */
@Serializable
data class CopieCorrigee(
    val title: String = "",
    val identifier: String = "",
    val name: String? = null,
    val copies: List<CasCorrige> = emptyList()
) {
    /** Points obtenus et points possibles de tous les cas ; null tant qu'un cas n'est pas noté. */
    val total: Pair<Double, Double>? get() = copies.mapNotNull { it.result }.takeIf { it.size == copies.size }
        ?.let { notes -> notes.sumOf { it.score } to notes.sumOf { it.maxScore } }
}

/** Un des cas d'une copie corrigée, avec sa note et le corrigé de ses questions. */
@Serializable
data class CasCorrige(
    val submittedAt: String? = null,
    val copy: String,
    val answers: ReponsesRendues? = null,
    /** Null : copie pas encore notée. */
    val result: NotePubliee? = null
) {
    /**
     * Note de chaque question, dans leur ordre : elles ferment le détail de la note. Vide si la note ne porte pas
     * sur ces questions.
     */
    val notesDesQuestions: List<DetailNotePubliee> by lazy {
        val questions = answers?.questions.orEmpty()
        val fin = result?.detail.orEmpty().takeLast(questions.size)
        fin.takeIf { it.size == questions.size && fin.zip(questions).all { (n, q) -> q.text.startsWith(n.label) } }
            .orEmpty()
    }

    val criteres: List<DetailNotePubliee> get() = result?.detail.orEmpty().dropLast(notesDesQuestions.size)
}

/** Jeton du poste, gardé le temps de l'onglet : la page se recharge sans perdre l'épreuve. */
interface MemoireDuPoste {
    var jeton: String?
}

/**
 * Serveur vu d'un étudiant en épreuve, sans compte (`/exam-session`, docs/NOTATION_EXAMEN_EN_LIGNE.tex). Le jeton
 * du poste n'ouvre que sa copie et la lecture de la base partagée.
 */
class PosteExamen(http: HttpClient, adresseServeur: String) {
    private val client = ClientSansCompte(http, adresseServeur)

    private suspend fun appel(methode: HttpMethod, suite: String, jeton: String?, corps: String? = null): String =
        client.texte(methode, RACINE + suite, jeton?.let { EN_TETE to it }, corps)

    private fun epreuve(texte: String): Epreuve = decoderReponse(texte) { decodeFromString(Epreuve.serializer(), it) }

    /** À qui est cet identifiant ; rien n'est encore réservé. */
    suspend fun identifier(code: String, identifiant: String): IdentiteAConfirmer =
        decoderReponse(appel(HttpMethod.Post, "/login", null, corpsJson(Entree(code, identifiant, false, null)))) {
            decodeFromString(IdentiteAConfirmer.serializer(), it)
        }

    /** L'étudiant a confirmé son nom, ou l'a corrigé ([nomCorrige]), et s'est engagé à ne pas tricher. */
    suspend fun entrer(code: String, identifiant: String, nomCorrige: String?): Epreuve =
        epreuve(appel(HttpMethod.Post, "/login", null, corpsJson(Entree(code, identifiant, true, nomCorrige))))

    suspend fun etat(jeton: String): Epreuve = epreuve(appel(HttpMethod.Get, "", jeton))

    /** Copie en cours du cas [cas], ou le cas tel qu'il est donné. */
    suspend fun copie(jeton: String, cas: String): String =
        decoderReponse(appel(HttpMethod.Get, "/copy?case=${cas.encodeURLParameter()}", jeton)) { decodeFromString(Copie.serializer(), it) }.copy

    suspend fun enregistrer(jeton: String, cas: String, copie: String): Epreuve =
        epreuve(appel(HttpMethod.Put, "/copy", jeton, corpsJson(CopieEnCours(cas, copie))))

    suspend fun repondre(jeton: String, cas: String, reponses: Map<String, ReponseQuestion>): Epreuve =
        epreuve(appel(HttpMethod.Put, "/answers", jeton, corpsJson(Reponses(cas, reponses))))

    /** Rend un cas : sa copie ne change plus, et ses questions d'après sont données. */
    suspend fun validerLeCas(jeton: String, copie: CopieDuCas): Epreuve =
        epreuve(appel(HttpMethod.Post, "/validate", jeton, corpsJson(copie)))

    /** Rend tous les cas et déconnecte le poste. */
    suspend fun rendre(jeton: String, copies: List<CopieDuCas>): CopieRendue =
        decoderReponse(appel(HttpMethod.Post, "/submit", jeton, corpsJson(Remise(copies)))) {
            decodeFromString(CopieRendue.serializer(), it)
        }

    /** Copie corrigée, ouverte par le [code] de relecture personnel ; il sert ensuite de jeton à la base partagée. */
    suspend fun relire(code: String): CopieCorrigee =
        decoderReponse(appel(HttpMethod.Post, "/review", null, corpsJson(Code(code)))) {
            decodeFromString(CopieCorrigee.serializer(), it)
        }

    /** Valeurs nutritionnelles de la base partagée, lues à la demande avec [jeton]. */
    fun valeurs(jeton: String): SourceValeursNutritives = object : SourceValeursNutritives {
        override suspend fun pourAliments(aliments: List<String>): Map<String, List<Pair<String, Double>>> =
            if (aliments.isEmpty()) emptyMap()
            else lireValeursDesAliments(
                appel(HttpMethod.Post, VALEURS, jeton, corpsValeursDesAliments(aliments))
            )

        override suspend fun pourLibelle(libelle: String): Map<String, Double> =
            lireValeursDuLibelle(appel(HttpMethod.Get, "$VALEURS?label=${libelle.encodeURLParameter()}", jeton))
    }

    @Serializable
    private data class Entree(val code: String, val identifier: String, val confirmed: Boolean, val name: String?)

    @Serializable
    private data class Copie(val copy: String)

    @Serializable
    private data class CopieEnCours(val case: String, val copy: String)

    @Serializable
    private data class Reponses(val case: String, val answers: Map<String, ReponseQuestion>)

    @Serializable
    private data class Remise(val copies: List<CopieDuCas>)

    @Serializable
    private data class Code(val code: String)

    companion object {
        const val EN_TETE = "X-Exam-Token"
        const val RACINE = "/exam-session"
        private const val VALEURS = "/catalog/nutrient-values"
    }
}
