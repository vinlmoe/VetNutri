package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Data.jsonEchange
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * Requêtes d'une page ouverte sans compte (accès public, épreuve) : ni session, ni jeton anti-CSRF, ni espace.
 * Ce qui donne le droit de lire ou d'écrire est un en-tête, que chaque page fournit.
 */
internal class ClientSansCompte(private val http: HttpClient, adresseServeur: String) {
    private val base = "${adresseServeur.trimEnd('/')}/api/v1"

    /** Réponse de [chemin] ; [ApiException] si le serveur refuse, [ReseauException] s'il ne répond pas. */
    suspend fun texte(methode: HttpMethod, chemin: String, entete: Pair<String, String>?, corps: String? = null): String {
        var reprises = 0
        while (true) {
            try {
                return texteUneFois(methode, chemin, entete, corps)
            } catch (e: ApiException) {
                // Toute une salle travaille en même temps, derrière la même adresse
                if (!e.debitDepasse || reprises++ >= RegulateurDebit.REPRISES) throw e
                delay(RegulateurDebit.attenteApresRefus(e))
            }
        }
    }

    private suspend fun texteUneFois(
        methode: HttpMethod, chemin: String, entete: Pair<String, String>?, corps: String?
    ): String = withContext(AppDispatchers.IO) {
        val (reponse, texte) = try {
            val r = http.request(base + chemin) {
                method = methode
                header("Accept", "application/json")
                entete?.let { (nom, valeur) -> header(nom, valeur) }
                if (corps != null) {
                    contentType(ContentType.Application.Json)
                    setBody(corps)
                }
            }
            r to r.bodyAsText()
        } catch (e: Throwable) {
            // Navigateur : l'échec de fetch arrive en kotlin.Error, pas en Exception
            e.rethrowIfCancellation()
            throw ReseauException(translate("sync.erreur.injoignable"), e)
        }
        val statut = reponse.status.value
        if (statut in 200..299) return@withContext texte
        val erreur = lireErreur(texte)
        throw ApiException(
            statut, erreur.error.ifBlank { "http_$statut" }, messageDuServeur(erreur.error, erreur.message, statut),
            reponse.headers["Retry-After"]?.trim()?.toIntOrNull(), texte
        )
    }

    /** Erreur décrite par le serveur ; vide si la réponse n'est pas du JSON (panne d'un serveur intermédiaire). */
    private fun lireErreur(texte: String): ErreurLue = try {
        jsonEchange.decodeFromString(ErreurLue.serializer(), texte)
    } catch (e: IllegalArgumentException) {
        AppLog.d("ClientSansCompte", "Réponse d'erreur illisible : ${e.message}")
        ErreurLue()
    }

    @Serializable
    private data class ErreurLue(val error: String = "", val message: String = "")
}
