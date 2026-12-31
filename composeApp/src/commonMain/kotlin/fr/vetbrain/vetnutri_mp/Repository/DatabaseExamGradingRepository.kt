package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.ExamGrade
import fr.vetbrain.vetnutri_mp.Data.ExamGradeDetail
import fr.vetbrain.vetnutri_mp.Data.ExamGradingRuleSet
import fr.vetbrain.vetnutri_mp.Data.jsonStocke
import fr.vetbrain.vetnutri_mp.DataBase.ExamGradeEntity
import fr.vetbrain.vetnutri_mp.DataBase.ExamGradingDao
import fr.vetbrain.vetnutri_mp.DataBase.ExamGradingRuleEntity
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

/** Implémentation Room de [ExamGradingRepository] (tables `EXAM_GRADING_RULES` et `EXAM_GRADES`). */
class DatabaseExamGradingRepository(private val dao: ExamGradingDao) : ExamGradingRepository {

    override suspend fun getRule(examId: String, exerciseId: String): ExamGradingRuleSet? =
        withContext(AppDispatchers.IO) {
            dao.getRule(examId, exerciseId)?.let { jsonStocke.decodeFromString<ExamGradingRuleSet>(it.rulesJson) }
        }

    override suspend fun saveRule(rule: ExamGradingRuleSet) = withContext(AppDispatchers.IO) {
        dao.upsertRule(
            ExamGradingRuleEntity(
                examId = rule.examId,
                exerciseId = rule.exerciseId,
                rulesJson = jsonStocke.encodeToString(rule),
                updatedAtEpochMs = maintenantMs()
            )
        )
    }

    override suspend fun getGrades(examId: String, exerciseId: String): List<ExamGrade> =
        withContext(AppDispatchers.IO) { dao.getGrades(examId, exerciseId).map { it.toDomain() } }

    override suspend fun saveGrades(grades: List<ExamGrade>) =
        withContext(AppDispatchers.IO) { dao.upsertGrades(grades.map { it.toEntity() }) }

    override suspend fun clearGrades(examId: String, exerciseId: String) =
        withContext(AppDispatchers.IO) { dao.deleteGrades(examId, exerciseId) }
}

/** La note finale est recalculée : la note de l'enseignant remplace la note automatique. */
private fun ExamGradeEntity.toDomain() = ExamGrade(
    examId = examId,
    exerciseId = exerciseId,
    studentId = studentId,
    animalId = animalId,
    animalName = animalName,
    consultationId = consultationId,
    autoScore = autoScore,
    manualScore = manualScore,
    finalScore = manualScore ?: autoScore,
    detail = if (detailsJson.isBlank()) ExamGradeDetail() else jsonStocke.decodeFromString(detailsJson)
)

private fun ExamGrade.toEntity() = ExamGradeEntity(
    examId = examId,
    exerciseId = exerciseId,
    studentId = studentId,
    animalId = animalId,
    animalName = animalName,
    consultationId = consultationId,
    autoScore = autoScore,
    manualScore = manualScore,
    finalScore = finalScore,
    detailsJson = jsonStocke.encodeToString(detail),
    updatedAtEpochMs = maintenantMs()
)
