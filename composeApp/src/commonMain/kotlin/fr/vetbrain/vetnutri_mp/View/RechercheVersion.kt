package fr.vetbrain.vetnutri_mp.View

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fr.vetbrain.vetnutri_mp.Enumer.TextConstant
import fr.vetbrain.vetnutri_mp.Utils.UpdateChecker
import fr.vetbrain.vetnutri_mp.Utils.installeeParMicrosoftStore
import fr.vetbrain.vetnutri_mp.Utils.isIosPlatform
import fr.vetbrain.vetnutri_mp.getPlatform

/** Seules les versions pour ordinateur et iPhone/iPad se mettent à jour hors d'un magasin d'applications. */
private val CHERCHE_NOUVELLE_VERSION =
    isIosPlatform || !installeeParMicrosoftStore && listOf("Java", "Windows", "Linux").any { it in getPlatform().name }

/**
 * Recherche d'une nouvelle version de l'application, au lancement. Elle dépend du réseau : elle se fait à côté de
 * l'écran de démarrage, sans le retenir, et la version trouvée s'annonce même si l'utilisateur l'a déjà passé.
 */
@Stable
class RechercheVersion(
    private val active: Boolean = CHERCHE_NOUVELLE_VERSION,
    private val chercher: suspend () -> UpdateChecker.UpdateCheckResult = {
        UpdateChecker().checkForUpdate(TextConstant.VERSION.value)
    }
) {
    var echouee by mutableStateOf(false)
        private set

    /** Version à annoncer ; null s'il n'y en a pas, ou plus. */
    var nouvelleVersion by mutableStateOf<UpdateChecker.UpdateCheckResult?>(null)
        private set

    /** Interroge le site de VetBrain ; sans effet sur une plateforme mise à jour par son magasin. */
    suspend fun lancer() {
        if (!active) return
        val resultat = chercher()
        if (resultat.isUpdateAvailable) nouvelleVersion = resultat
        echouee = resultat.error != null
    }

    /** Oublie la nouvelle version annoncée. */
    fun fermer() {
        nouvelleVersion = null
    }
}
