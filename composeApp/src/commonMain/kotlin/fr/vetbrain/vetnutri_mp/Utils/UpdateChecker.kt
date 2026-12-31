package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlinx.coroutines.withContext

/** Échec d'une requête web ou de l'ouverture d'un lien, avec un message affichable. */
class UpdateException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Requêtes HTTP simples (GET) de la plateforme ; sans objet dans la version web. */
expect object PlatformHttpClient {
    /** Contenu de l'annonce de mise à jour ; refusé sur Android, mis à jour par le magasin. */
    suspend fun fetchXml(url: String): String

    /** Contenu JSON d'un service public (Crossref). */
    suspend fun fetchJson(url: String): String
}

/** Recherche d'une version plus récente de l'application, annoncée sur le site de VetBrain. */
class UpdateChecker {

    /** Résultat de la recherche ; [newVersion] est null si l'application est à jour ou si la recherche a échoué. */
    data class UpdateCheckResult(
        val isUpdateAvailable: Boolean,
        val currentVersion: String,
        val newVersion: String?,
        val downloadUrl: String = DOWNLOAD_URL,
        val error: String? = null
    )

    /** Compare [currentVersion] à la version annoncée ; un échec est rendu dans le résultat. */
    suspend fun checkForUpdate(currentVersion: String): UpdateCheckResult =
        try {
            val newVersion = NEW_VERSION.find(fetchUpdateXml())?.groupValues?.get(1).orEmpty()
            val isUpdateAvailable = compareVersions(currentVersion, newVersion) < 0
            UpdateCheckResult(isUpdateAvailable, currentVersion, newVersion.takeIf { isUpdateAvailable })
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            UpdateCheckResult(
                isUpdateAvailable = false,
                currentVersion = currentVersion,
                newVersion = null,
                error = translate("miseAJour.erreur", e.messageLisible())
            )
        }

    private suspend fun fetchUpdateXml(): String = withContext(AppDispatchers.IO) {
        try {
            PlatformHttpClient.fetchXml(UPDATE_URL)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            throw UpdateException(translate("miseAJour.fichierIllisible"), e)
        }
    }

    private companion object {
        const val UPDATE_URL = "https://www.vetbrain.fr/vetnutri/updateVNMP.xml"
        const val DOWNLOAD_URL = "https://vetbrain.fr/index.php/vetnutri-multiplatforme/"
        val NEW_VERSION = Regex("""newVersion="([^"]*)"""")
    }
}
