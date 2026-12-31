package fr.vetbrain.vetnutri_mp.ExcelPlatform

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.FileUtils
import java.util.concurrent.FutureTask
import javax.swing.SwingUtilities
import kotlinx.coroutines.withContext

actual suspend fun openCsvFileForImport(): String? =
    FileUtils.choisirTexte(translate("fichier.importerCsv"), translate("fichier.typeCsv"), "csv")

actual suspend fun saveCsvFileForExport(csvContent: String, defaultFileName: String): Boolean =
    FileUtils.enregistrer(translate("fichier.exporterCsv"), defaultFileName, "csv", translate("fichier.typeCsv")) {
        it.writeText(csvContent)
    }

/**
 * Exécute [block] sur l'EDT et attend son résultat. Une boîte Swing modale ne s'ouvre jamais directement dans une
 * coroutine Compose : sa boucle d'événements reprendrait la continuation en cours et corromprait son état.
 */
internal suspend fun <T> runSwingDialog(block: () -> T): T = withContext(AppDispatchers.IO) {
    val task = FutureTask(block)
    SwingUtilities.invokeAndWait(task)
    task.get()
}
