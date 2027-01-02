package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Compte.PagesLegales
import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** Échec d'une requête web ou de l'ouverture d'un lien, avec un message affichable. */
class UpdateException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Requêtes HTTP simples (GET) de la plateforme ; sans objet dans la version web. */
expect object PlatformHttpClient {
    /** Contenu JSON d'un service public (Crossref, version de l'application annoncée par VetNutri). */
    suspend fun fetchJson(url: String): String
}

/**
 * Recherche d'une version plus récente de l'application, annoncée par le site VetNutri (`GET /downloads`, sans compte).
 * Toujours [PagesLegales.SITE_PAR_DEFAUT], même si l'application est associée à un autre serveur : l'éditeur y publie.
 */
class UpdateChecker(private val lire: suspend (String) -> String = PlatformHttpClient::fetchJson) {

    /** Résultat de la recherche ; [newVersion] est null si l'application est à jour ou si la recherche a échoué. */
    data class UpdateCheckResult(
        val isUpdateAvailable: Boolean,
        val currentVersion: String,
        val newVersion: String?,
        val downloadUrl: String = PagesLegales.telechargement(null),
        val error: String? = null
    )

    /** Réponse du site ; [version] est absente d'un serveur qui ne l'annonce pas encore. */
    @Serializable
    private data class Annonce(val version: String? = null)

    /** Compare [currentVersion] à la version annoncée ; un échec est rendu dans le résultat. */
    suspend fun checkForUpdate(currentVersion: String): UpdateCheckResult =
        try {
            val reponse = withContext(AppDispatchers.IO) { lire(ANNONCE) }
            val newVersion = jsonEchange.decodeFromString<Annonce>(reponse).version
                ?.takeIf { compareVersions(currentVersion, it) < 0 }
            UpdateCheckResult(newVersion != null, currentVersion, newVersion)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            UpdateCheckResult(
                isUpdateAvailable = false,
                currentVersion = currentVersion,
                newVersion = null,
                error = e.messageLisible()
            )
        }

    private companion object {
        const val ANNONCE = PagesLegales.SITE_PAR_DEFAUT + "/api/v1/downloads"
    }
}
