package fr.vetbrain.vetnutri_mp.Export

import androidx.compose.material.AlertDialog
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.imprimerHtml
import fr.vetbrain.vetnutri_mp.Utils.telechargerOctets
import fr.vetbrain.vetnutri_mp.Utils.telechargerTexte

// Version web : un document PDF passe par la boîte d'impression du navigateur (« Enregistrer au
// format PDF ») ; les archives sont téléchargées.

/** Aperçu : le navigateur affiche le document dans sa propre boîte d'impression. */
@Composable
actual fun HtmlPreviewDialog(html: String, isVisible: Boolean, onConfirmExport: () -> Unit, onDismiss: () -> Unit) {
    if (!isVisible) return
    AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(translate("web.impression.titre")) },
            text = { Text(translate("web.impression.texte")) },
            confirmButton = {
                TextButton(onClick = onConfirmExport) { Text(translate("web.impression.imprimer")) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(translate("general.cancel")) } }
    )
}

/** Pas d'encodeur JPEG côté Kotlin dans le navigateur : les exports d'images ne sont pas proposés. */
actual fun encoderJpeg(image: ImageBitmap, qualite: Int): ByteArray = ByteArray(0)

actual suspend fun exporterZip(contenu: ByteArray, nomFichier: String): Boolean {
    telechargerOctets(contenu, nomFichier, "application/zip")
    return true
}

actual suspend fun exporterPdf(contenu: ByteArray, nomFichier: String): Boolean {
    telechargerOctets(contenu, nomFichier, "application/pdf")
    return true
}

actual suspend fun exporterTexte(contenu: String, nomFichier: String): Boolean {
    telechargerTexte(contenu, nomFichier, "text/plain;charset=utf-8")
    return true
}

actual object PdfExporter {
    actual suspend fun exportHtmlDocument(html: String, defaultFileName: String): Boolean {
        imprimerHtml(html)
        return true
    }
}
