package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Examens.QuestionExamen
import fr.vetbrain.vetnutri_mp.Examens.ReponseQuestion
import fr.vetbrain.vetnutri_mp.Examens.ReponsesRendues
import fr.vetbrain.vetnutri_mp.Examens.TypeQuestion
import fr.vetbrain.vetnutri_mp.Utils.arrondirA
import kotlinx.serialization.Serializable

/** Réponse à une question et ses points ; les textes sont gardés pour être relus sans la copie. */
@Serializable
data class QuestionResult(
    val id: String,
    val text: String,
    val answer: String = "",
    val expected: String = "",
    val maxPoints: Double = 0.0,
    /** Points d'un choix, ou zéro sans réponse ; null : réponse courte, à noter par l'enseignant. */
    val autoPoints: Double? = null,
    /** Points donnés par l'enseignant ; ils l'emportent. */
    val manualPoints: Double? = null
) {
    val points: Double get() = manualPoints ?: autoPoints ?: 0.0
    val aNoter: Boolean get() = manualPoints == null && autoPoints == null
}

/**
 * Points d'un choix : tous pour la réponse exacte. Avec des points partiels, chaque bonne réponse cochée compte
 * et chaque mauvaise en retire une, sans passer sous zéro ; sinon aucun point.
 */
internal fun pointsDuChoix(question: QuestionExamen, coches: Set<Int>): Double {
    val bonnes = question.choices.indices.filter { question.choices[it].correct }.toSet()
    return when {
        coches == bonnes -> question.points
        !question.partial || bonnes.isEmpty() -> 0.0
        else -> {
            val justes = (coches intersect bonnes).size - (coches - bonnes).size
            arrondirA(question.points * justes.coerceAtLeast(0) / bonnes.size, 2)
        }
    }
}

/** Corrige les réponses [rendues] ; les points déjà donnés ([anciens]) restent si la réponse n'a pas changé. */
fun corrigerLesReponses(rendues: ReponsesRendues, anciens: List<QuestionResult> = emptyList()): List<QuestionResult> {
    val dejaNotees = anciens.associateBy { it.id }
    return rendues.questions.map { q ->
        val reponse = rendues.answers[q.id] ?: ReponseQuestion()
        fun textes(rangs: Collection<Int>) = rangs.mapNotNull { q.choices.getOrNull(it)?.text }.joinToString(" ; ")
        val courte = q.type == TypeQuestion.COURTE
        val coches = reponse.choices.orEmpty().toSet()
        val donnee = if (courte) reponse.text.orEmpty().trim() else textes(coches.sorted())
        QuestionResult(
            id = q.id,
            text = q.text,
            answer = donnee,
            expected = if (courte) q.expected else textes(q.choices.indices.filter { q.choices[it].correct }),
            maxPoints = q.points,
            autoPoints = when {
                reponse.vide -> 0.0
                courte -> null
                else -> pointsDuChoix(q, coches)
            },
            manualPoints = dejaNotees[q.id]?.takeIf { it.answer == donnee }?.manualPoints
        )
    }
}

/** Exercice de notation du cas [numero] d'un examen à plusieurs cas : chacun a son barème. */
fun exerciceDuCas(exerciseCode: String, numero: Int?): String =
    if (numero == null) exerciseCode else "$exerciseCode-$numero"

/** Vrai si [exercice] désigne un des cas de l'exercice [exerciseCode] (voir [exerciceDuCas]). */
internal fun estUnCasDe(exercice: String, exerciseCode: String): Boolean =
    exercice.startsWith("$exerciseCode-", ignoreCase = true) &&
        exercice.substring(exerciseCode.length + 1).let { n -> n.isNotEmpty() && n.all { it in '0'..'9' } }
