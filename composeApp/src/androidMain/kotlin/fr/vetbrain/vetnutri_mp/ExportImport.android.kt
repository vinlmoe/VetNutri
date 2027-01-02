package fr.vetbrain.vetnutri_mp

import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.FichierJson
import fr.vetbrain.vetnutri_mp.Localization.AndroidContext
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.createExportJson
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import java.io.OutputStream
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.encodeToStream

private suspend fun enregistrerJson(nom: String, ecrire: (OutputStream) -> Unit): Boolean =
        enregistrerDocument(
                nom,
                choisir = { SelecteursFichiers.enregistrerJson(nom.ifBlank { "vetnutri_export.json" }) },
                ecrire = ecrire
        )

actual suspend fun exportJsonToFile(content: String, defaultFileName: String): Boolean =
        enregistrerJson(defaultFileName) { it.write(content.encodeToByteArray()) }

@OptIn(ExperimentalSerializationApi::class)
actual suspend fun exportApiEnvelopeToFile(envelope: ApiEnvelope, defaultFileName: String): Boolean =
        enregistrerJson(defaultFileName) { createExportJson().encodeToStream(ApiEnvelope.serializer(), envelope, it) }

actual suspend fun openJsonFileContent(): String? = SelecteursFichiers.choisirJson()?.let { lireTexte(it) }

actual suspend fun openJsonFilesContent(): List<FichierJson>? {
    val uris = SelecteursFichiers.choisirPlusieursJson().ifEmpty { return null }
    return uris.map { uri ->
        val nom = nomAffiche(uri)
        val contenu = try {
            lireTexte(uri)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w("ExportImport", "Lecture impossible : $nom", e)
            ""
        }
        FichierJson(nom, contenu)
    }
}

/** Nom du fichier tel que l'affiche le fournisseur de documents (repli : fin de l'URI). */
private suspend fun nomAffiche(uri: Uri): String = withContext(AppDispatchers.IO) {
    try {
        AndroidContext.appContext.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.d("ExportImport", "Nom de fichier indisponible : ${e.message}")
        null
    } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "copie.json"
}

actual suspend fun openImageFileBase64(): String? = SelecteursFichiers.choisirImage()?.let { uri ->
    Base64.encodeToString(lireDocument(uri, "fichier.imageIllisible"), Base64.NO_WRAP)
}

actual suspend fun openPdfFileBase64(): String? = SelecteursFichiers.choisirPdf()?.let { uri ->
    Base64.encodeToString(lireDocument(uri, "fichier.illisible"), Base64.NO_WRAP)
}
