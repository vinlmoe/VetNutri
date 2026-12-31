package fr.vetbrain.vetnutri_mp.Utils

import android.content.Intent
import android.net.Uri
import fr.vetbrain.vetnutri_mp.Localization.AndroidContext
import fr.vetbrain.vetnutri_mp.Localization.translate

actual object PlatformUrlOpener {
    actual fun openUrl(url: String) {
        try {
            // Hors d'une activité, le navigateur s'ouvre dans sa propre tâche
            AndroidContext.appContext.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            throw UpdateException(translate("lien.ouvertureImpossible", url), e)
        }
    }
}
