package fr.vetbrain.vetnutri_mp

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.FichierJson
import fr.vetbrain.vetnutri_mp.Utils.choisirFichiers
import fr.vetbrain.vetnutri_mp.Utils.choisirEnBase64
import fr.vetbrain.vetnutri_mp.Utils.telechargerTexte
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalListViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ImportViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.MigrationCounts
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.MigrationResult
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import kotlinx.serialization.json.Json

// Version web : pas de fichiers locaux. Les fichiers à importer sont choisis dans le navigateur
// (<input type="file">, Utils/FichiersNavigateur), les exports sont téléchargés. La reprise de
// l'ancienne version et la remise à zéro de la base n'existent pas : aucune base sur le poste.

private const val FICHIERS_JSON = ".json,application/json"

/** Imports lancés par un clic : ils se terminent même si l'écran est quitté. */
private val tachesFichiers = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** Plateforme affichée au démarrage. */
class WebPlatform : Platform {
    override val name: String = "Web (Kotlin/Wasm)"
}

actual fun getPlatform(): Platform = WebPlatform()

actual fun importAnimalsFromFile(viewModel: AnimalListViewModel) = importAnimalJsonFile(viewModel)

actual fun importFoodsFromFile(viewModel: SettingsViewModel) = importFoodJsonFile(viewModel, tachesFichiers)

actual fun importNutritionalRequirementsFromFile(viewModel: ImportViewModel) =
        viewModel.pickNutritionalRequirementsFile()

actual fun importApiFromFile(viewModel: SettingsViewModel) = importApiJsonFile(viewModel, tachesFichiers)

actual suspend fun exportJsonToFile(content: String, defaultFileName: String): Boolean {
    telechargerTexte(content, defaultFileName, "application/json")
    return true
}

actual suspend fun exportApiEnvelopeToFile(envelope: ApiEnvelope, defaultFileName: String): Boolean =
        exportJsonToFile(Json.encodeToString(ApiEnvelope.serializer(), envelope), defaultFileName)

actual suspend fun openJsonFileContent(): String? =
        choisirFichiers(FICHIERS_JSON, plusieurs = false)?.firstOrNull()?.contenu

actual suspend fun openJsonFilesContent(): List<FichierJson>? = choisirFichiers(FICHIERS_JSON, plusieurs = true)

actual suspend fun openImageFileBase64(): String? = choisirEnBase64("image/png,image/jpeg")

actual suspend fun openPdfFileBase64(): String? = choisirEnBase64("application/pdf,.pdf")

actual fun performDatabaseFactoryReset(): String? = translate("web.pasDeBase")

actual suspend fun detectLegacyV2DbFolder(): String? = null

actual suspend fun browseLegacyV2DbFolder(): String? = null

actual suspend fun previewLegacyV2Migration(dbFolderPath: String): MigrationCounts = MigrationCounts()

actual suspend fun runLegacyV2Migration(dbFolderPath: String, onLog: suspend (String) -> Unit): MigrationResult =
        MigrationResult(MigrationCounts(), MigrationCounts(), errors = listOf(translate("web.pasDeMigration")))
