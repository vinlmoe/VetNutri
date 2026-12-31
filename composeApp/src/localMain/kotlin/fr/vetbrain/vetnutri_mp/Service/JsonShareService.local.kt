package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppSecrets
import fr.vetbrain.vetnutri_mp.Utils.CryptoUtils
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.isSuccess
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okio.ByteString.Companion.decodeBase64

/**
 * Partage par jsonbin.io commun aux applications installées : une `expect class` ne s'hérite pas, les
 * [JsonShareService] de chaque plateforme délèguent à cette classe.
 */
internal class JsonShareServiceHelper(private val httpClient: HttpClient) {

    /** Clés passées en `X-Access-Key` (pas `X-Master-Key`) ; sans clé, l'envoi est public et sans expiration. */
    private val createUpdateApiKey: String? = AppSecrets.jsonbinCreateKey
    private val readApiKey: String? = AppSecrets.jsonbinReadKey

    @Serializable
    private data class EncryptedPayload(val cipherText: String)

    /** Crée un bin, ou remplace le contenu de [ShareOptions.binId]. */
    suspend fun uploadJson(
        jsonContent: String,
        options: ShareOptions
    ): Result<ShareLink> = withContext(AppDispatchers.IO) {
        try {
            val chiffre = if (options.encryptJson) CryptoUtils.encryptJson(jsonContent) else null
            val corps = if (chiffre == null) jsonContent
            else json.encodeToString(EncryptedPayload.serializer(), EncryptedPayload(chiffre.cipherTextBase64))
            // Expiration et bin privé demandent une clé.
            val expiration = options.expiresInHours?.takeIf { createUpdateApiKey != null }

            val creation = options.binId == null
            val response = httpClient.request(if (creation) "$BASE_URL/b" else "$BASE_URL/b/${options.binId}") {
                method = if (creation) HttpMethod.Post else HttpMethod.Put
                header(HttpHeaders.ContentType, ContentType.Application.Json.toString())
                createUpdateApiKey?.let { header(CLE_ACCES, it) }
                if (creation) {
                    options.binName?.let { header("X-Bin-Name", it) }
                    if (options.isPrivate && createUpdateApiKey != null) header("X-Bin-Private", "true")
                }
                expiration?.let { header("X-Bin-Expiration", (it * 3600).toString()) }
                setBody(corps)
            }
            if (!response.status.isSuccess()) {
                val message = translate("partage.erreurEnvoiStatut", "${response.status}", response.messageDErreur())
                return@withContext Result.failure(Exception(message))
            }

            val binId = options.binId ?: response.idDuBin() ?: throw Exception(translate("sync.erreur.reponse"))
            val qrPayload = JsonBinQrPayload(binId = binId, key = chiffre?.keyBase64, iv = chiffre?.ivBase64)
            Result.success(ShareLink(
                url = "https://jsonbin.io/$binId",
                binId = binId,
                expiresAt = expiration?.let { maintenantMs() + it * 3600 * 1000L },
                qrCodeData = json.encodeToString(JsonBinQrPayload.serializer(), qrPayload),
                warnings = buildList {
                    if (createUpdateApiKey == null) {
                        add(translate("partage.lienPublic"))
                        if (options.expiresInHours != null) add(translate("partage.sansExpiration"))
                    }
                }
            ))
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            Result.failure(Exception(translate("partage.erreurEnvoi", e.messageLisible()), e))
        }
    }

    /** Lit un bin, déchiffré si la clé et l'IV sont donnés. */
    suspend fun downloadJson(
        binId: String,
        keyBase64: String?,
        ivBase64: String?
    ): Result<String> = withContext(AppDispatchers.IO) {
        try {
            val response = httpClient.get("$BASE_URL/b/$binId") {
                readApiKey?.let { header(CLE_ACCES, it) }
            }
            if (!response.status.isSuccess()) {
                val message = translate("partage.erreurLectureStatut", "${response.status}", response.messageDErreur())
                return@withContext Result.failure(Exception(message))
            }
            val content = contenuDuBin(response.bodyAsText())
            when {
                content == null -> Result.failure(Exception(translate("partage.vide")))
                keyBase64 == null || ivBase64 == null -> Result.success(content)
                else -> dechiffrer(content, keyBase64, ivBase64)
            }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            Result.failure(Exception(translate("partage.erreurLecture", e.messageLisible()), e))
        }
    }

    private fun dechiffrer(content: String, keyBase64: String, ivBase64: String): Result<String> {
        val tailleCle = keyBase64.decodeBase64()?.size
        val tailleIv = ivBase64.decodeBase64()?.size
        return when {
            tailleCle != 32 -> Result.failure(Exception(translate("partage.cleInvalide", "$tailleCle")))
            tailleIv != 16 -> Result.failure(Exception(translate("partage.ivInvalide", "$tailleIv")))
            else -> try {
                Result.success(CryptoUtils.decryptJson(extractCipherText(content), keyBase64, ivBase64))
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                Result.failure(Exception(translate("partage.erreurDechiffrement"), e))
            }
        }
    }

    /** Identifiant du bin créé : en-têtes de la réponse d'abord, corps sinon. */
    private suspend fun HttpResponse.idDuBin(): String? =
            headers["X-Bin-Id"]
                    ?: headers[HttpHeaders.Location]?.let { ID_DANS_LOCATION.find(it) }?.groupValues?.get(1)
                    ?: idDansLeCorps(bodyAsText())

    private fun idDansLeCorps(corps: String): String? =
            lireOuNull { json.decodeFromString<JsonBinCreateResponse>(corps).id }
                    ?: lireOuNull {
                        Json.parseToJsonElement(corps).jsonObject["metadata"]?.jsonObject?.get("id")
                                ?.jsonPrimitive?.content
                    }

    /** Contenu du bin : `record` est un texte, ou un objet JSON à remettre en texte. */
    private fun contenuDuBin(corps: String): String? = try {
        json.decodeFromString<JsonBinReadResponse>(corps).record
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        lireOuNull {
            Json.parseToJsonElement(corps).jsonObject["record"]
                    ?.let { json.encodeToString(JsonElement.serializer(), it) }
        }
    }

    private suspend fun HttpResponse.messageDErreur(): String {
        val corps = bodyAsText()
        return lireOuNull { json.decodeFromString<JsonBinErrorResponse>(corps) }?.message ?: status.description
    }

    /** Identifiant du bin d'une adresse jsonbin.io (avec ou sans `/v3/b/`), ou identifiant seul ; null sinon. */
    fun extractBinIdFromUrl(url: String): String? =
            FORMES_IDENTIFIANT.firstNotNullOfOrNull { forme ->
                forme.find(url.trim())?.groupValues?.get(1)?.takeIf { it.length >= LONGUEUR_MIN_IDENTIFIANT }
            }

    /** Contenu d'un QR code `{binId, key, iv}` ; null si le texte n'en est pas un. */
    fun parseQrPayload(text: String): JsonBinQrPayload? =
            text.trim().takeIf { it.startsWith("{") }
                    ?.let { lireOuNull { json.decodeFromString(JsonBinQrPayload.serializer(), it) } }

    private fun extractCipherText(content: String): String {
        val texte = content.trim()
        if (!texte.startsWith("{")) return texte
        return lireOuNull { json.decodeFromString(EncryptedPayload.serializer(), texte).cipherText } ?: texte
    }

    /** Résultat de [lire], ou null si le texte n'a pas la forme attendue. */
    private inline fun <T> lireOuNull(lire: () -> T?): T? = try {
        lire()
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        null
    }

    private companion object {
        const val BASE_URL = "https://api.jsonbin.io/v3"
        const val CLE_ACCES = "X-Access-Key"
        const val LONGUEUR_MIN_IDENTIFIANT = 10

        val ID_DANS_LOCATION = Regex("/b/([a-zA-Z0-9]+)")
        val FORMES_IDENTIFIANT = listOf(
                Regex("jsonbin\\.io/v3/b/([a-zA-Z0-9]+)", RegexOption.IGNORE_CASE),
                Regex("jsonbin\\.io/([a-zA-Z0-9]+)", RegexOption.IGNORE_CASE),
                Regex("([a-f0-9]{24})") // identifiant seul
        )

        val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }
    }
}
