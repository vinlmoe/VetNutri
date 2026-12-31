package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Localization.translate
import java.awt.Desktop
import java.net.URI

actual object PlatformUrlOpener {
    actual fun openUrl(url: String) {
        try {
            val adresse = URI(url.trim())
            if (adresse.scheme?.lowercase() !in SCHEMAS) throw UpdateException(translate("lien.adresseRefusee", url))
            val bureau = if (Desktop.isDesktopSupported()) Desktop.getDesktop() else null
            if (bureau?.isSupported(Desktop.Action.BROWSE) == true) bureau.browse(adresse)
            else ProcessBuilder(commande(adresse.toString())).start()
        } catch (e: UpdateException) {
            throw e
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            throw UpdateException(translate("lien.ouvertureImpossible", url), e)
        }
    }

    private val SCHEMAS = setOf("https", "http", "mailto")

    /** Commande du système, l'adresse en argument séparé : une espace n'y ajoute pas d'argument. */
    private fun commande(adresse: String): List<String> {
        val systeme = System.getProperty("os.name").lowercase()
        return when {
            systeme.contains("mac") -> listOf("open", adresse)
            systeme.contains("win") -> listOf("rundll32", "url.dll,FileProtocolHandler", adresse)
            else -> listOf("xdg-open", adresse)
        }
    }
}
