package fr.vetbrain.vetnutri_mp.Utils

import androidx.compose.foundation.layout.size
import androidx.compose.material.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.PlatformFile.PlatformFile
import kotlinx.serialization.json.Json
import okio.BufferedSource

// Implémentations web (wasmJs) des déclarations communes de Utils/. La version web est entièrement
// en ligne : pas de fichiers, pas de préférences persistantes, pas de mises à jour à vérifier.

actual val isIosPlatform: Boolean = false
actual val isWindowsPlatform: Boolean = estSousWindows()
actual val installeeParMicrosoftStore: Boolean = false

actual fun isDebugBuild(): Boolean = false

@Composable
actual fun AppLogo(modifier: Modifier, size: Dp, tint: Color, contentDescription: String?) {
    Icon(Icons.Filled.Pets, contentDescription = contentDescription, tint = tint, modifier = modifier.size(size))
}

@Composable
actual fun copyToClipboardComposable(text: String) {
    remember(text) { copierDansPressePapiers(text) }
}

@Composable
actual fun rememberCopierTexte(): (String) -> Unit = remember { { texte: String -> copierDansPressePapiers(texte) } }

actual fun Json.encodeEnvelopeToFile(envelope: ApiEnvelope, file: PlatformFile): Result<Unit> =
        Result.failure(UnsupportedOperationException(translate("web.indisponible")))

internal actual fun Json.decoderEnveloppe(source: BufferedSource): ApiEnvelope =
        decodeFromString(ApiEnvelope.serializer(), source.readUtf8())

actual object PlatformUrlOpener {
    actual fun openUrl(url: String) = ouvrirAdresse(url)
}

/**
 * Réglages gardés en mémoire le temps de la page (aucun stockage local dans la version web) ; les préférences du
 * praticien sont avec son compte (PreferencesDuCompte).
 */
actual class PreferencesStorage {
    private val valeurs = mutableMapOf<String, String>()
    actual suspend fun saveString(key: String, value: String) { valeurs[key] = value }
    actual suspend fun getString(key: String, defaultValue: String): String = valeurs[key] ?: defaultValue
    actual suspend fun remove(key: String) { valeurs.remove(key) }
}

private val preferencesDeLaPage = PreferencesStorage()

actual fun createPreferencesStorage(): PreferencesStorage = preferencesDeLaPage

@Composable
actual fun rememberShareLauncher(): (String) -> Unit = remember { { texte: String -> copierDansPressePapiers(texte) } }

actual object PlatformHttpClient {
    actual suspend fun fetchXml(url: String): String = throw UpdateException(translate("web.indisponible"))
    actual suspend fun fetchJson(url: String): String = throw UpdateException(translate("web.indisponible"))
}

/** Le chiffrement ne sert qu'au partage par jsonbin.io, absent de la version web. */
internal actual object PlatformCrypto {
    actual fun secureRandomBytes(size: Int): ByteArray = indisponible()
    actual fun aesCbcEncrypt(plain: ByteArray, key: ByteArray, iv: ByteArray): ByteArray = indisponible()
    actual fun aesCbcDecrypt(cipher: ByteArray, key: ByteArray, iv: ByteArray): ByteArray = indisponible()

    private fun indisponible(): Nothing = throw UnsupportedOperationException(translate("web.indisponible"))
}
