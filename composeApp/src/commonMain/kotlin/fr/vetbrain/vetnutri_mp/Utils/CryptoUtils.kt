package fr.vetbrain.vetnutri_mp.Utils

import okio.ByteString
import okio.ByteString.Companion.decodeBase64

/** Texte chiffré, sa clé et son vecteur d'initialisation, en base64. */
internal data class EncryptionResult(
    val cipherTextBase64: String,
    val keyBase64: String,
    val ivBase64: String
)

/** Chiffrement (AES-256-CBC) des cas partagés par lien : la clé n'est que dans le lien. */
internal object CryptoUtils {
    private const val KEY_SIZE_BYTES = 32
    private const val IV_SIZE_BYTES = 16

    /** Chiffre avec une clé neuve. */
    fun encryptJson(plainText: String): EncryptionResult {
        val key = PlatformCrypto.secureRandomBytes(KEY_SIZE_BYTES)
        val iv = PlatformCrypto.secureRandomBytes(IV_SIZE_BYTES)
        val cipherText = PlatformCrypto.aesCbcEncrypt(plainText.encodeToByteArray(), key, iv)
        return EncryptionResult(
            cipherTextBase64 = cipherText.toBase64(),
            keyBase64 = key.toBase64(),
            ivBase64 = iv.toBase64()
        )
    }

    /** Texte d'origine ; lève une erreur si la clé ou le base64 sont faux. */
    fun decryptJson(cipherTextBase64: String, keyBase64: String, ivBase64: String): String =
        PlatformCrypto.aesCbcDecrypt(cipherTextBase64.fromBase64(), keyBase64.fromBase64(), ivBase64.fromBase64())
            .decodeToString()

    private fun ByteArray.toBase64(): String = ByteString.of(*this).base64()

    private fun String.fromBase64(): ByteArray =
        requireNotNull(decodeBase64()) { "Base64 invalide" }.toByteArray()
}

/** Aléa et chiffrement de la plateforme ; absents de la version web. */
internal expect object PlatformCrypto {
    fun secureRandomBytes(size: Int): ByteArray
    fun aesCbcEncrypt(plain: ByteArray, key: ByteArray, iv: ByteArray): ByteArray
    fun aesCbcDecrypt(cipher: ByteArray, key: ByteArray, iv: ByteArray): ByteArray
}
