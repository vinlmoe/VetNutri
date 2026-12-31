package fr.vetbrain.vetnutri_mp.Export

import android.app.Activity
import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import fr.vetbrain.vetnutri_mp.Localization.AndroidContext
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Android : le document passe par la boîte d'impression du système (« Enregistrer au format PDF »). */
actual object PdfExporter {
    private const val POINTS_PAR_POUCE = 300

    actual suspend fun exportHtmlDocument(html: String, defaultFileName: String): Boolean =
            withContext(Dispatchers.Main) {
                val activite = AndroidContext.getCurrentActivityOrNull() ?: return@withContext false
                try {
                    WebView(activite).apply {
                        settings.javaScriptEnabled = false
                        webViewClient = ImpressionUneFoisCharge(activite, defaultFileName.ifBlank { "document.pdf" })
                        loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
                    }
                    true
                } catch (e: Exception) {
                    e.rethrowIfCancellation()
                    UserErrors.report(translate("fichier.pdfImpossible", e.messageLisible()), e)
                    false
                }
            }

    /** Ouvre l'impression, en A4 paysage, quand la page est entièrement chargée. */
    private class ImpressionUneFoisCharge(private val activite: Activity, private val nom: String) : WebViewClient() {
        private var ouverte = false

        override fun onPageFinished(view: WebView, url: String?) {
            // Le système peut signaler deux fois la fin du chargement
            if (ouverte) return
            ouverte = true
            val attributs = PrintAttributes.Builder()
                    .setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape())
                    .setResolution(PrintAttributes.Resolution("pdf", "pdf", POINTS_PAR_POUCE, POINTS_PAR_POUCE))
                    .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                    .build()
            val impression = activite.getSystemService(Context.PRINT_SERVICE) as PrintManager
            impression.print(nom, view.createPrintDocumentAdapter(nom), attributs)
        }
    }
}
