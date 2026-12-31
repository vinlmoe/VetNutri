package fr.vetbrain.vetnutri_mp

import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ImportProgressListener
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.ImportUtils
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalListViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel.ImportResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Fait choisir un fichier JSON avec [choisir] (null : annulé) et passe son contenu à [onContent]. Un échec de lecture
 * ou d'import est montré par [onError].
 */
internal fun launchJsonFileImport(
    scope: CoroutineScope,
    onError: (String) -> Unit,
    choisir: suspend () -> String? = { openJsonFileContent() },
    onContent: suspend (String) -> Unit
) {
    scope.launch {
        try {
            onContent(choisir() ?: return@launch)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            onError(e.messageLisible())
        }
    }
}

/** Import d'animaux ; il s'arrête avec l'écran. */
internal fun importAnimalJsonFile(
    viewModel: AnimalListViewModel,
    choisir: suspend () -> String? = { openJsonFileContent() }
) = launchJsonFileImport(viewModel.viewModelScope, viewModel::setImportError, choisir) {
    viewModel.importAnimalsFromJson(it)
}

/** Import d'aliments dans [scope] : celui de l'écran, ou un autre si la tâche doit lui survivre. */
internal fun importFoodJsonFile(
    viewModel: SettingsViewModel,
    scope: CoroutineScope = viewModel.viewModelScope,
    choisir: suspend () -> String? = { openJsonFileContent() }
) = launchJsonFileImport(scope, viewModel::signalerEchecImport, choisir) { content ->
    val foods = withContext(AppDispatchers.IO) { ImportUtils.importFoodsFromJson(content) }
    require(foods.isNotEmpty()) { translate("import.aucunAliment") }
    viewModel.importFoodsFromList(foods)
}

/** Import d'un export complet de l'application, dans [scope] comme [importFoodJsonFile]. */
internal fun importApiJsonFile(
    viewModel: SettingsViewModel,
    scope: CoroutineScope = viewModel.viewModelScope,
    choisir: suspend () -> String? = { openJsonFileContent() }
) = launchJsonFileImport(scope, viewModel::signalerEchecImport, choisir) { content ->
    viewModel.startApiImport()
    try {
        viewModel.appendApiImportLog(translate("import.lectureTerminee"))
        val nombres = viewModel.exportImport().importerFichier(
            content,
            listener = ImportProgressListener(viewModel::updateApiImportProgress, viewModel::appendApiImportLog)
        ).requireComplete()
        viewModel.updateApiImportProgress(1.0)
        val total = nombres.animals + nombres.foods + nombres.equations + nombres.references + nombres.biblios +
            nombres.rations + nombres.recipes + nombres.conseils
        viewModel.setImportResult(ImportResult.Success(count = total, conseils = nombres.conseils))
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        viewModel.appendApiImportLog(translate("commun.erreurDetail", e.messageLisible()))
        throw e
    } finally {
        viewModel.finishApiImport()
    }
}

private fun SettingsViewModel.signalerEchecImport(message: String) =
    setImportResult(ImportResult.Error(message))
