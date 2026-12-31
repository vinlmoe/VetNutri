package fr.vetbrain.vetnutri_mp.Export

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import fr.vetbrain.vetnutri_mp.Localization.translate

@Composable
actual fun HtmlPreviewDialog(
        html: String,
        isVisible: Boolean,
        onConfirmExport: () -> Unit,
        onDismiss: () -> Unit
) {
    if (!isVisible) return
    AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(translate("documents.apercu")) },
            text = {
                AndroidView(
                        modifier = Modifier.fillMaxWidth().height(400.dp),
                        factory = { contexte ->
                            WebView(contexte).apply {
                                settings.javaScriptEnabled = false
                                webViewClient = WebViewClient()
                                loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                            }
                        },
                        onRelease = { it.destroy() }
                )
            },
            confirmButton = { Button(onClick = onConfirmExport) { Text(translate("documents.exporterPdf")) } },
            dismissButton = { Button(onClick = onDismiss) { Text(translate("general.close")) } }
    )
}
