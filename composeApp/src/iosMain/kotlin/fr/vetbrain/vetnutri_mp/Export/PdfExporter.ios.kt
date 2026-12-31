package fr.vetbrain.vetnutri_mp.Export

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.partagerFichier
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.Foundation.NSMutableData
import platform.Foundation.writeToFile
import platform.UIKit.UIEdgeInsetsMake
import platform.UIKit.UIGraphicsBeginPDFContextToData
import platform.UIKit.UIGraphicsBeginPDFPage
import platform.UIKit.UIGraphicsEndPDFContext
import platform.UIKit.UIGraphicsGetPDFContextBounds
import platform.UIKit.UIMarkupTextPrintFormatter
import platform.UIKit.UIPrintInfo
import platform.UIKit.UIPrintInfoOrientation
import platform.UIKit.UIPrintInfoOutputType
import platform.UIKit.UIPrintInteractionController
import platform.UIKit.UIPrintPageRenderer

/**
 * iOS : un document avec graphiques est mis en PDF puis proposé au partage ; les autres, et ceux que la mémoire de
 * l'appareil ne supporterait pas, passent par la boîte d'impression (« Enregistrer dans Fichiers »).
 */
@OptIn(ExperimentalForeignApi::class)
actual object PdfExporter {
    /** A4 paysage et ses marges, en points. */
    private const val LARGEUR = 842.0
    private const val HAUTEUR = 595.0
    private const val MARGE = 20.0

    /** Au-delà, la mise en page des graphiques SVG épuise la mémoire. */
    private const val CARACTERES_MAX = 1_500_000
    private const val PAGES_MAX = 5

    actual suspend fun exportHtmlDocument(html: String, defaultFileName: String): Boolean = try {
        val document = documentComplet(html)
        // UIKit ne met en page que sur le fil principal
        val pdf = if (document.contains("<svg", ignoreCase = true) && document.length <= CARACTERES_MAX) {
            withContext(Dispatchers.Main) { pdfDe(document) }
        } else {
            null
        }
        if (pdf != null) {
            partagerFichier(defaultFileName.ifBlank { "document.pdf" }) { chemin ->
                check(pdf.writeToFile(chemin, atomically = true))
            }
        } else {
            withContext(Dispatchers.Main) { imprimer(document) }
            true
        }
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        UserErrors.report(translate("fichier.pdfImpossible", e.messageLisible()), e)
        false
    }

    private fun imprimer(document: String) {
        val mise = UIMarkupTextPrintFormatter(markupText = document)
        mise.perPageContentInsets = UIEdgeInsetsMake(MARGE, MARGE, MARGE, MARGE)
        val reglages = UIPrintInfo.printInfo()
        reglages.outputType = UIPrintInfoOutputType.UIPrintInfoOutputGeneral
        reglages.jobName = "Document VetNutri"
        reglages.orientation = UIPrintInfoOrientation.UIPrintInfoOrientationLandscape
        val impression = UIPrintInteractionController.sharedPrintController()
        impression.printFormatter = mise
        impression.printInfo = reglages
        impression.presentAnimated(animated = true, completionHandler = null)
    }

    /** PDF du document ; null s'il n'a aucune page ou en a trop pour la mémoire. */
    private fun pdfDe(document: String): NSData? {
        val page = CGRectMake(0.0, 0.0, LARGEUR, HAUTEUR)
        val zoneImprimable = CGRectMake(MARGE, MARGE, LARGEUR - 2 * MARGE, HAUTEUR - 2 * MARGE)
        val rendu = object : UIPrintPageRenderer() {
            override fun paperRect() = page
            override fun printableRect() = zoneImprimable
        }
        rendu.addPrintFormatter(UIMarkupTextPrintFormatter(markupText = document), startingAtPageAtIndex = 0)
        val pages = rendu.numberOfPages.toInt()
        if (pages !in 1..PAGES_MAX) return null

        val donnees = NSMutableData()
        UIGraphicsBeginPDFContextToData(donnees, page, null)
        for (i in 0 until pages) {
            UIGraphicsBeginPDFPage()
            rendu.drawPageAtIndex(pageIndex = i.toLong(), inRect = UIGraphicsGetPDFContextBounds())
        }
        UIGraphicsEndPDFContext()
        return donnees
    }

    /** [html] sans ses caractères de contrôle, et complété en page s'il n'est qu'un extrait. */
    private fun documentComplet(html: String): String {
        val propre = html.filterNot { it < ' ' && it !in "\t\n\r" }
        val debut = propre.trimStart()
        if (debut.startsWith("<!DOCTYPE html>") || debut.startsWith("<html")) return propre
        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"></head><body>$propre</body></html>"
    }
}
