package fr.vetbrain.vetnutri_mp.ExcelPlatform

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.choisirDocuments
import fr.vetbrain.vetnutri_mp.lireDocument
import fr.vetbrain.vetnutri_mp.partagerFichier
import fr.vetbrain.vetnutri_mp.texteDe
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.UniformTypeIdentifiers.UTTypeCommaSeparatedText

actual suspend fun openCsvFileForImport(): String? = try {
    choisirDocuments(listOf(UTTypeCommaSeparatedText)).firstOrNull()?.let { url -> lireDocument(url) { texteDe(it) } }
} catch (e: Exception) {
    e.rethrowIfCancellation()
    UserErrors.report(translate("fichier.illisible"), e)
    null
}

actual suspend fun saveCsvFileForExport(csvContent: String, defaultFileName: String): Boolean =
        partagerFichier(defaultFileName) { chemin ->
            FileSystem.SYSTEM.write(chemin.toPath()) { writeUtf8(csvContent) }
        }
