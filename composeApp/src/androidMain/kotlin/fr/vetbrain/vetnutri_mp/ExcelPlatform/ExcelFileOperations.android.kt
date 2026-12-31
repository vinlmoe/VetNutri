package fr.vetbrain.vetnutri_mp.ExcelPlatform

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.SelecteursFichiers
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.enregistrerDocument
import fr.vetbrain.vetnutri_mp.lireTexte

actual suspend fun openCsvFileForImport(): String? = try {
    SelecteursFichiers.choisirCsv()?.let { lireTexte(it) }
} catch (e: Exception) {
    e.rethrowIfCancellation()
    UserErrors.report(translate("fichier.illisible"), e)
    null
}

actual suspend fun saveCsvFileForExport(csvContent: String, defaultFileName: String): Boolean =
        enregistrerDocument(defaultFileName, { SelecteursFichiers.enregistrerCsv(defaultFileName) }) {
            it.write(csvContent.encodeToByteArray())
        }
