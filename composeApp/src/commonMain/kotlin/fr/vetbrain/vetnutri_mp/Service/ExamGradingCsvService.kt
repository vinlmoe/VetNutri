package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Data.ExamGrade
import fr.vetbrain.vetnutri_mp.Utils.Csv

/** Export des notes d'un examen en CSV à virgules, relu par les plateformes de cours. */
class ExamGradingCsvService {

    /** Une ligne par copie : notes et détail du barème, dans l'ordre de [COLONNES]. */
    fun exportGradesToCsv(grades: List<ExamGrade>): String =
        (listOf(COLONNES.joinToString(",")) + grades.map(::ligne)).joinToString("\n")

    private fun ligne(grade: ExamGrade): String {
        val detail = grade.detail
        val nutriments = detail.nutrientResults.joinToString("|") {
            "${it.nutrientLabel}:${it.value ?: ""}:${it.ok}:${it.points}"
        }
        val criteres = detail.customCriteriaResults.joinToString("|") {
            val mesure = it.measuredNumber?.toString() ?: it.measuredText
            "${it.label}:${it.metric}:${it.rationScope}:$mesure:${it.ok}:${it.pointsAwarded}"
        }
        val questions = detail.questionResults.joinToString("|") { "${it.text}:${it.answer}:${it.points}/${it.maxPoints}" }
        return listOf(
            grade.examId,
            grade.exerciseId,
            grade.studentId,
            grade.animalId,
            grade.animalName,
            grade.consultationId,
            grade.autoScore,
            grade.manualScore,
            grade.finalScore,
            detail.ingredientOk,
            detail.ingredientPoints,
            detail.rationQuantity,
            detail.rationOk,
            detail.rationPoints,
            detail.energyDensity,
            detail.energyOk,
            detail.energyPoints,
            detail.referenceId,
            detail.referenceOk,
            detail.referencePoints,
            detail.adviceOk,
            detail.advicePoints,
            nutriments,
            criteres,
            detail.questionResults.sumOf { it.points },
            questions
        ).joinToString(",") { Csv.champ(it?.toString().orEmpty(), separateur = ',', toujoursEntreGuillemets = true) }
    }

    private companion object {
        val COLONNES = listOf(
            "examId",
            "exerciseId",
            "studentId",
            "animalId",
            "animalName",
            "consultationId",
            "autoScore",
            "manualScore",
            "finalScore",
            "ingredientOk",
            "ingredientPoints",
            "rationQuantity",
            "rationOk",
            "rationPoints",
            "energyDensity",
            "energyOk",
            "energyPoints",
            "referenceId",
            "referenceOk",
            "referencePoints",
            "adviceOk",
            "advicePoints",
            "nutrientDetails",
            "customCriteriaDetails",
            "questionPoints",
            "questionDetails"
        )
    }
}
