package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Utils.clientHttp
import io.ktor.client.HttpClientConfig
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpStatusCode

/** Partage par jsonbin.io des applications installées ; l'échange est écrit dans [JsonShareServiceHelper]. */
actual class JsonShareService {
    private val helper = JsonShareServiceHelper(clientHttp { configurerPartage() })

    actual suspend fun uploadJson(jsonContent: String, options: ShareOptions): Result<ShareLink> =
            helper.uploadJson(jsonContent, options)

    actual suspend fun downloadJson(binId: String, keyBase64: String?, ivBase64: String?): Result<String> =
            helper.downloadJson(binId, keyBase64, ivBase64)

    actual fun extractBinIdFromUrl(url: String): String? = helper.extractBinIdFromUrl(url)

    actual fun parseQrPayload(text: String): JsonBinQrPayload? = helper.parseQrPayload(text)
}

actual fun createJsonShareService(): JsonShareService = JsonShareService()

/** Délais larges (un dossier complet peut être lourd) et deux nouveaux essais espacés. */
internal fun HttpClientConfig<*>.configurerPartage() {
    install(HttpTimeout) {
        requestTimeoutMillis = 60_000
        connectTimeoutMillis = 30_000
        socketTimeoutMillis = 60_000
    }
    install(HttpRequestRetry) {
        exponentialDelay()
        // Une seule condition : un second retryIf (ou retryOnServerErrors) remplacerait le premier
        retryIf(maxRetries = 2) { _, reponse ->
            reponse.status == HttpStatusCode.TooManyRequests || reponse.status.value >= 500
        }
        retryOnExceptionIf { _, cause ->
            cause is HttpRequestTimeoutException || cause is SocketTimeoutException ||
                    // iOS : le délai dépassé n'est parfois reconnaissable qu'au message du système
                    cause.message?.contains("timed out", ignoreCase = true) == true
        }
    }
}
