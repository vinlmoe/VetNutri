package fr.vetbrain.vetnutri_mp.Utils

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

internal actual object PlatformCrypto {
    private val secureRandom = SecureRandom()

    actual fun secureRandomBytes(size: Int): ByteArray = ByteArray(size).also { secureRandom.nextBytes(it) }

    actual fun aesCbcEncrypt(plain: ByteArray, key: ByteArray, iv: ByteArray): ByteArray =
            aesCbc(Cipher.ENCRYPT_MODE, plain, key, iv)

    actual fun aesCbcDecrypt(cipher: ByteArray, key: ByteArray, iv: ByteArray): ByteArray =
            aesCbc(Cipher.DECRYPT_MODE, cipher, key, iv)

    private fun aesCbc(mode: Int, donnees: ByteArray, cle: ByteArray, iv: ByteArray): ByteArray =
            Cipher.getInstance("AES/CBC/PKCS5Padding").run {
                init(mode, SecretKeySpec(cle, "AES"), IvParameterSpec(iv))
                doFinal(donnees)
            }
}
