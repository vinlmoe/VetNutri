package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.withContext

/** Import et export des aliments de la base au format tableur ([AlimentExcelService]). */
class ExcelFoodService(
    private val foodRepository: FoodRepository,
    private val biblioRefRepository: BiblioRefRepository
) {
    private val csvService = AlimentExcelService()

    /** Bilan d'un import, ou de son aperçu. */
    data class ExcelImportResult(
        val success: Boolean,
        val message: String,
        val importedCount: Int = 0,
        val updatedCount: Int = 0,
        val errorCount: Int = 0,
        val errors: List<String> = emptyList()
    )

    /** Tout le catalogue, nutriments compris. */
    suspend fun exportAllFoodsToCsv(): String =
        withContext(AppDispatchers.IO) { csvService.exportToCsv(foodRepository.getAllFoods()) }

    /** Aliments [foodIds], dans l'ordre de l'export complet. */
    suspend fun exportSelectedFoodsToCsv(foodIds: Set<String>): String = withContext(AppDispatchers.IO) {
        val choisis = foodRepository.getFoodsByUuids(foodIds.toList())
        csvService.exportToCsv(foodRepository.getAllFoodsLight().mapNotNull { choisis[it.uuid] })
    }

    /** Enregistre les aliments de [csvContent] ; [dataB] : base donnée à tous, null pour garder celle du fichier. */
    suspend fun importFoodsFromCsv(
        csvContent: String,
        dataB: String? = null,
        mergeNutrients: Boolean = false,
        importOnlyIfNewer: Boolean = false
    ): ExcelImportResult = withContext(AppDispatchers.IO) {
        val lu = csvService.importFromCsv(csvContent, dataB)
        if (lu.aliments.isEmpty()) {
            return@withContext ExcelImportResult(
                success = false,
                message = translate("csvAliments.aucunValide"),
                errorCount = lu.errors.size,
                errors = lu.errors
            )
        }
        try {
            // Avant les aliments, qui y renvoient (clé étrangère) ; une référence déjà connue reste inchangée
            lu.aliments.flatMap { it.biblioRefs }
                .filter { it.uuid.isNotBlank() }
                .distinctBy { it.uuid }
                .filter { biblioRefRepository.getBiblioRefById(it.uuid) == null }
                .forEach { biblioRefRepository.insertBiblioRef(it) }

            val bilan = foodRepository.importFoodsDomain(lu.aliments, mergeNutrients, importOnlyIfNewer, lu.inconnues)
            ExcelImportResult(
                success = true,
                message = translate("csvAliments.importReussi", "${bilan.importedCount}", "${bilan.updatedCount}"),
                importedCount = bilan.importedCount,
                updatedCount = bilan.updatedCount,
                errorCount = bilan.errorCount + lu.errors.size,
                errors = lu.errors
            )
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            val message = translate("csvAliments.erreurImport", e.messageLisible())
            ExcelImportResult(
                success = false,
                message = message,
                errorCount = lu.errors.size + 1,
                errors = lu.errors + message
            )
        }
    }

    /** Aperçu de l'import de [csvContent] : aliments nouveaux et déjà connus. */
    suspend fun previewCsvImport(csvContent: String, dataB: String? = null): ExcelImportResult =
        withContext(AppDispatchers.IO) {
            val lu = csvService.importFromCsv(csvContent, dataB)
            val total = lu.aliments.size
            val idsEnBase = if (total == 0) emptySet() else foodRepository.getAllFoodIds()
            val connus = lu.aliments.count { it.uuid in idsEnBase }
            val nouveaux = total - connus
            ExcelImportResult(
                success = total > 0,
                message = if (total > 0) translate("csvAliments.lus", "$total", "$nouveaux", "$connus")
                else translate("csvAliments.aucunValide"),
                importedCount = nouveaux,
                updatedCount = connus,
                errorCount = lu.errors.size,
                errors = lu.errors
            )
        }
}
