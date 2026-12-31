package fr.vetbrain.vetnutri_mp.Export

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder
import com.openhtmltopdf.svgsupport.BatikSVGDrawer
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.FileUtils
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.withContext

actual object PdfExporter {
    actual suspend fun exportHtmlDocument(html: String, defaultFileName: String): Boolean = try {
        val pdf = withContext(AppDispatchers.IO) {
            ByteArrayOutputStream().also { sortie ->
                PdfRendererBuilder().useSVGDrawer(BatikSVGDrawer()).withHtmlContent(html, null).toStream(sortie).run()
            }.toByteArray()
        }
        FileUtils.enregistrer(
            translate("fichier.enregistrer"), defaultFileName.ifBlank { "document.pdf" }, "pdf",
            translate("fichier.typePdf")
        ) { it.writeBytes(pdf) }
    } catch (t: Throwable) {
        // Throwable : une police ou un pilote graphique manquant échoue par une Error, à dire elle aussi
        t.rethrowIfCancellation()
        UserErrors.report(translate("fichier.pdfImpossible", t.messageLisible()), t)
        false
    }
}
