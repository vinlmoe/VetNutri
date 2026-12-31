package fr.vetbrain.vetnutri_mp.Service

import kotlinx.serialization.Serializable

/** Partage réussi ; [qrCodeData] : contenu du code QR ([JsonBinQrPayload]), [warnings] : limites à montrer. */
data class ShareLink(
    val url: String,
    val binId: String,
    val expiresAt: Long? = null,
    val qrCodeData: String? = null,
    val warnings: List<String> = emptyList()
)

/** Contenu d'un code QR de partage ; [key] et [iv] (base64) déchiffrent le document, null s'il est en clair. */
@Serializable
data class JsonBinQrPayload(
    val binId: String,
    val key: String? = null,
    val iv: String? = null
)

/** Réglages d'un partage. [expiresInHours] et [isPrivate] ne s'appliquent qu'avec une clé d'écriture jsonbin. */
data class ShareOptions(
    val expiresInHours: Int? = null,
    val isPrivate: Boolean = false,
    /** Nom du document sur jsonbin, pour l'y retrouver. */
    val binName: String? = null,
    /** Document à mettre à jour ; null pour en créer un. */
    val binId: String? = null,
    val encryptJson: Boolean = true
)

/** Partage de documents JSON par jsonbin.io (environ 100 ko par document avec le plan gratuit). */
expect class JsonShareService {
    /** Envoie [jsonContent], chiffré si les réglages le demandent, et donne le lien à partager. */
    suspend fun uploadJson(
        jsonContent: String,
        options: ShareOptions = ShareOptions()
    ): Result<ShareLink>

    /** Contenu du document [binId], déchiffré si la clé et le vecteur sont donnés. */
    suspend fun downloadJson(
        binId: String,
        keyBase64: String? = null,
        ivBase64: String? = null
    ): Result<String>

    /** Identifiant du document dans une adresse jsonbin.io, ou donné seul ; null s'il est introuvable. */
    fun extractBinIdFromUrl(url: String): String?

    /** Contenu d'un code QR de partage ; null si [text] n'en est pas un. */
    fun parseQrPayload(text: String): JsonBinQrPayload?
}

/** Service de partage de la plateforme. */
expect fun createJsonShareService(): JsonShareService

// Réponses de l'API jsonbin.io v3

/** Document créé. */
@Serializable
data class JsonBinCreateResponse(
    val success: Boolean,
    val id: String,
    val metadata: JsonBinMetadata? = null
)

/** Identifiant et visibilité d'un document. */
@Serializable
data class JsonBinMetadata(
    val id: String,
    val createdAt: String? = null,
    val private: Boolean = false
)

/** Document lu ; [record] : son contenu JSON en texte. */
@Serializable
data class JsonBinReadResponse(
    val record: String? = null,
    val metadata: JsonBinMetadata? = null
)

/** Refus de l'API, avec sa raison. */
@Serializable
data class JsonBinErrorResponse(
    val success: Boolean = false,
    val message: String? = null
)
