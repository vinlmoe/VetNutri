@file:OptIn(ExperimentalForeignApi::class)

package fr.vetbrain.vetnutri_mp

import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.FichierJson
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.createExportJson
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path.Companion.toPath
import platform.Foundation.*
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeJPEG
import platform.UniformTypeIdentifiers.UTTypeJSON
import platform.UniformTypeIdentifiers.UTTypePDF
import platform.UniformTypeIdentifiers.UTTypePNG
import platform.UniformTypeIdentifiers.UTTypePlainText

/** Certaines applications présentent un fichier .json comme du texte. */
private val TYPES_JSON = listOf(UTTypeJSON, UTTypePlainText)

actual suspend fun openJsonFileContent(): String? =
        choisirDocuments(TYPES_JSON).firstOrNull()?.let { url -> lireDocument(url) { texteDe(it) } }

actual suspend fun openJsonFilesContent(): List<FichierJson>? =
        choisirDocuments(TYPES_JSON, plusieurs = true).ifEmpty { null }?.map { url ->
            FichierJson(url.lastPathComponent ?: "copie.json", lireDocument(url) { texteOuNull(it) }.orEmpty())
        }

actual suspend fun openImageFileBase64(): String? =
        choisirEnBase64(listOf(UTTypePNG, UTTypeJPEG), "fichier.imageIllisible")

actual suspend fun openPdfFileBase64(): String? = choisirEnBase64(listOf(UTTypePDF), "fichier.illisible")

private suspend fun choisirEnBase64(types: List<UTType>, cleErreur: String): String? {
    val url = choisirDocuments(types).firstOrNull() ?: return null
    return lireDocument(url) {
        val donnees = NSData.dataWithContentsOfURL(it) ?: error(translate(cleErreur))
        donnees.base64EncodedStringWithOptions(0u)
    }
}

actual suspend fun exportJsonToFile(content: String, defaultFileName: String): Boolean =
        partagerFichier(defaultFileName.ifBlank { "vetnutri_export.json" }) { chemin ->
            FileSystem.SYSTEM.write(chemin.toPath()) { writeUtf8(content) }
        }

actual suspend fun exportApiEnvelopeToFile(envelope: ApiEnvelope, defaultFileName: String): Boolean {
    val contenu = withContext(AppDispatchers.IO) {
        createExportJson().encodeToString(ApiEnvelope.serializer(), envelope)
    }
    return exportJsonToFile(contenu, defaultFileName)
}
