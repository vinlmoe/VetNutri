package fr.vetbrain.vetnutri_mp.Utils

import java.io.File
import java.nio.file.Files
import java.util.Properties
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Préférences de l'application, dans un fichier du dossier de l'utilisateur. Chaque opération relit le fichier sous un
 * verrou commun : deux écrans n'écrasent pas leurs réglages l'un l'autre.
 */
actual class PreferencesStorage {
    private val fichier = File(System.getProperty("user.home"), ".vetnutri_preferences.properties")

    private fun lire(): Properties = Properties().apply {
        if (fichier.exists()) fichier.inputStream().use { load(it) }
    }

    private suspend fun modifier(changer: (Properties) -> Unit) = withContext(AppDispatchers.IO) {
        verrou.withLock {
            val proprietes = lire().also(changer)
            val dossier = fichier.absoluteFile.parentFile
            check(dossier.isDirectory || dossier.mkdirs()) { "Dossier des préférences impossible à créer" }
            // Lisible du seul compte de l'utilisateur, comme tout fichier temporaire
            val provisoire = Files.createTempFile(dossier.toPath(), "vetnutri-preferences-", ".tmp").toFile()
            remplacerFichier(fichier, provisoire) { nouveau ->
                nouveau.outputStream().use { proprietes.store(it, "VetNutri Preferences") }
            }
        }
    }

    actual suspend fun saveString(key: String, value: String) = modifier { it.setProperty(key, value) }

    actual suspend fun getString(key: String, defaultValue: String): String = withContext(AppDispatchers.IO) {
        verrou.withLock { lire() }.getProperty(key, defaultValue)
    }

    actual suspend fun remove(key: String) = modifier { it.remove(key) }

    private companion object {
        val verrou = Mutex()
    }
}

actual fun createPreferencesStorage(): PreferencesStorage = PreferencesStorage()
