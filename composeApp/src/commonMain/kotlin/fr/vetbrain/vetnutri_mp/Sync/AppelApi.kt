package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.Json

/**
 * Appel de l'API (`/api/v1`) avec la session ouverte : [SyncApiClient] (applications installées) ou
 * [fr.vetbrain.vetnutri_mp.EnLigne.ClientApiEnLigne] (version web). Renvoie le corps de la réponse
 * (vide pour 204) ; une erreur de l'API lève [ApiException], un serveur injoignable [ReseauException].
 */
interface AppelApi {
    suspend fun appelJson(methode: String, chemin: String, corps: String? = null): String
}

/** Corps JSON d'une requête : les champs nuls ne sont pas envoyés, ceux qui ont leur valeur par défaut le sont. */
internal inline fun <reified T> corpsJson(valeur: T): String = jsonEchange.encodeToString(valeur)

/** Lit une réponse avec [decoder] ; illisible, elle lève une [SyncException] au message montrable. */
internal inline fun <T> decoderReponse(texte: String, decoder: Json.(String) -> T): T = try {
    jsonEchange.decoder(texte)
} catch (e: Exception) {
    e.rethrowIfCancellation()
    throw SyncException(translate("sync.erreur.reponse"), e)
}

/** Appelle la route et décode sa réponse ; les erreurs de l'API et du réseau passent telles quelles. */
internal suspend inline fun <reified T> AppelApi.lire(methode: String, chemin: String, corps: String? = null): T =
        decoderReponse(appelJson(methode, chemin, corps)) { decodeFromString<T>(it) }

/** [lecture], ou null si la route n'existe pas (404) : serveur d'une version antérieure. */
internal inline fun <T> siPresente(lecture: () -> T): T? = try {
    lecture()
} catch (e: ApiException) {
    if (e.status != 404) throw e
    null
}

/** Chemin d'un espace, suivi de [suite] (`/members`…). */
internal fun cheminEspace(espaceId: String, suite: String = ""): String =
        "/workspaces/${espaceId.encodeURLPathPart()}$suite"
