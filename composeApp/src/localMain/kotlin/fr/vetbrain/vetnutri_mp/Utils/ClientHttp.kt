package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Localization.translate
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess

/** Client HTTP sur le moteur réseau de la plateforme. */
internal expect fun clientHttp(configuration: HttpClientConfig<*>.() -> Unit): HttpClient

/** Réglages de [PlatformHttpClient]. */
internal val lecturesPonctuelles: HttpClientConfig<*>.() -> Unit = {
    install(HttpTimeout) {
        connectTimeoutMillis = 10_000
        socketTimeoutMillis = 10_000
    }
}

/** Lectures ponctuelles des applications installées : notice d'un DOI, descripteur de mise à jour. */
actual object PlatformHttpClient {
    private val client by lazy { clientHttp(lecturesPonctuelles) }

    actual suspend fun fetchXml(url: String): String = client.lireTexte(url, "VetNutriMP-UpdateChecker")

    actual suspend fun fetchJson(url: String): String = client.lireTexte(url, "VetNutriMP/1.0")
}

/** Contenu de [url]. Une redirection de https vers http, que Ktor ne suit pas de lui-même, est une erreur. */
internal suspend fun HttpClient.lireTexte(url: String, agent: String): String {
    val reponse = get(url) { header(HttpHeaders.UserAgent, agent) }
    if (!reponse.status.isSuccess()) {
        throw UpdateException(translate("sync.erreur.serveur", "${reponse.status}"))
    }
    return reponse.bodyAsText()
}
