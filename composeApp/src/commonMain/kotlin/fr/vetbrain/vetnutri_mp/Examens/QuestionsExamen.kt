package fr.vetbrain.vetnutri_mp.Examens

import kotlinx.serialization.Serializable

/*
 * Questions d'une épreuve sans compte : réponse courte, ou choix. L'étudiant reçoit une [QuestionPosee], sans le
 * corrigé ; l'enseignant écrit et note une [QuestionExamen].
 */

object TypeQuestion {
    const val COURTE = "short"
    const val UN_CHOIX = "single"
    const val PLUSIEURS_CHOIX = "multiple"
    val TOUS = listOf(COURTE, UN_CHOIX, PLUSIEURS_CHOIX)
}

object MomentQuestion {
    const val PENDANT = "during"

    /** Donnée une fois le cas validé : elle peut en révéler la solution. */
    const val APRES = "after"
    val TOUS = listOf(PENDANT, APRES)
}

@Serializable
data class ChoixPropose(val text: String = "", val correct: Boolean = false)

/** Question et son corrigé. */
@Serializable
data class QuestionExamen(
    val id: String,
    val placement: String = MomentQuestion.PENDANT,
    val type: String = TypeQuestion.COURTE,
    val text: String = "",
    val points: Double = 1.0,
    val choices: List<ChoixPropose> = emptyList(),
    /** Réponse attendue d'une réponse courte, montrée à qui la note. */
    val expected: String = "",
    /** Choix multiple : une réponse incomplète rapporte une partie des points. */
    val partial: Boolean = false,
    /** Cas sur lequel elle porte ; null : tous. */
    val caseId: String? = null
) {
    /** Vrai si le serveur l'acceptera. */
    val complete: Boolean
        get() = text.isNotBlank() && points > 0.0 && points <= POINTS_MAX && (type == TypeQuestion.COURTE ||
            choices.size in 2..CHOIX_MAX && choices.all { it.text.isNotBlank() } &&
            choices.count { it.correct }.let { if (type == TypeQuestion.UN_CHOIX) it == 1 else it >= 1 })

    companion object {
        const val CHOIX_MAX = 10
        const val POINTS_MAX = 100.0
    }
}

/** Question vue de l'étudiant. */
@Serializable
data class QuestionPosee(
    val id: String,
    val placement: String = MomentQuestion.PENDANT,
    val type: String = TypeQuestion.COURTE,
    val text: String = "",
    val points: Double = 0.0,
    val choices: List<String> = emptyList()
)

/** Réponse : [text] d'une réponse courte, ou rangs des [choices] cochés. */
@Serializable
data class ReponseQuestion(val text: String? = null, val choices: List<Int>? = null) {
    val vide: Boolean get() = text.isNullOrBlank() && choices.isNullOrEmpty()
}

/** Questions et réponses d'une copie, telles qu'à la remise. */
@Serializable
data class ReponsesRendues(
    val questions: List<QuestionExamen> = emptyList(),
    val answers: Map<String, ReponseQuestion> = emptyMap()
)
