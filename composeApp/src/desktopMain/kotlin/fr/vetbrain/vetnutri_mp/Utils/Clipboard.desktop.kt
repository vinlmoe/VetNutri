package fr.vetbrain.vetnutri_mp.Utils

import androidx.compose.runtime.Composable
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

@Composable
actual fun copyToClipboardComposable(text: String) = copierTexte(text)

/** Met [texte] dans le presse-papiers ; un presse-papiers occupé par un autre logiciel est noté au journal. */
internal fun copierTexte(texte: String) {
    try {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(texte), null)
    } catch (e: IllegalStateException) {
        AppLog.e("Clipboard", "Presse-papiers indisponible", e)
    }
}
