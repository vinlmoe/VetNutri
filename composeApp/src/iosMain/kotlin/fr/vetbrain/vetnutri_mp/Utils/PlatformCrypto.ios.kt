package fr.vetbrain.vetnutri_mp.Utils

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.usePinned
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCBlockSizeAES128
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCOptionPKCS7Padding
import platform.CoreCrypto.kCCSuccess
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecRandomDefault

@OptIn(ExperimentalForeignApi::class)
internal actual object PlatformCrypto {
    actual fun secureRandomBytes(size: Int): ByteArray {
        val bytes = ByteArray(size)
        val statut = bytes.usePinned { pinned ->
            SecRandomCopyBytes(kSecRandomDefault, size.convert(), pinned.addressOf(0))
        }
        check(statut == errSecSuccess) { "Échec de génération aléatoire sécurisée : $statut" }
        return bytes
    }

    actual fun aesCbcEncrypt(plain: ByteArray, key: ByteArray, iv: ByteArray): ByteArray =
        aesCbc(chiffrer = true, plain, key, iv)

    actual fun aesCbcDecrypt(cipher: ByteArray, key: ByteArray, iv: ByteArray): ByteArray =
        aesCbc(chiffrer = false, cipher, key, iv)

    private fun aesCbc(chiffrer: Boolean, donnees: ByteArray, cle: ByteArray, iv: ByteArray): ByteArray = memScoped {
        // Le remplissage PKCS7 ajoute au plus un bloc
        val sortie = ByteArray(donnees.size + kCCBlockSizeAES128.toInt())
        val taille = allocArray<ULongVar>(1)
        val statut = cle.usePinned { cleFixe ->
            iv.usePinned { ivFixe ->
                donnees.usePinned { donneesFixes ->
                    sortie.usePinned { sortieFixe ->
                        CCCrypt(
                            (if (chiffrer) kCCEncrypt else kCCDecrypt).convert(),
                            kCCAlgorithmAES.convert(),
                            kCCOptionPKCS7Padding.convert(),
                            cleFixe.addressOf(0),
                            cle.size.convert(),
                            ivFixe.addressOf(0),
                            donneesFixes.addressOf(0),
                            donnees.size.convert(),
                            sortieFixe.addressOf(0),
                            sortie.size.convert(),
                            taille
                        )
                    }
                }
            }
        }
        check(statut == kCCSuccess) { "Échec AES-CBC : $statut" }
        sortie.copyOf(taille[0].toInt())
    }
}
