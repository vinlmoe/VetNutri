package fr.vetbrain.vetnutri_mp.Utils

/** Versions, gardées en préférences, de la base et des données intégrées (`vetnutri_export_init.json`). */
class DatabaseVersionManager {
    private val storage by lazy(::createPreferencesStorage)

    /** Enregistre la version de la base et sa date (aujourd'hui). */
    suspend fun updateDatabaseVersion(newVersion: String) = journaliserEchec {
        val previousVersion = getCurrentDatabaseVersion()
        storage.saveString(KEY_DB_VERSION, newVersion)
        storage.saveString(KEY_DB_LAST_UPDATE, aujourdhui().toString())
        DatabaseChangeNotifier.notifyVersionUpdate(previousVersion, newVersion)
    }

    /** Version de la base ; [DEFAULT_VERSION] si elle n'a jamais été enregistrée. */
    suspend fun getCurrentDatabaseVersion(): String = storage.getString(KEY_DB_VERSION, DEFAULT_VERSION)

    /** Date ISO de la dernière mise à jour de la base ; null s'il n'y en a pas eu. */
    suspend fun getLastUpdateDate(): String? = lire(KEY_DB_LAST_UPDATE)

    /** Version des données intégrées importées en dernier ; null si elles ne l'ont jamais été. */
    suspend fun getStoredJsonVersion(): String? = lire(KEY_JSON_VERSION)

    /**
     * Vrai si les données intégrées, de version [embeddedVersion], sont plus récentes que celles déjà importées,
     * ou si l'on ne peut pas le savoir.
     */
    suspend fun isJsonUpdateNeededByVersion(embeddedVersion: String?): Boolean {
        if (embeddedVersion == null) return true
        return try {
            val storedVersion = getStoredJsonVersion() ?: return true
            compareVersions(embeddedVersion, storedVersion) > 0
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e(TAG, "Version des données importées illisible", e)
            true
        }
    }

    /** Retient la version des données intégrées qui viennent d'être importées. */
    suspend fun updateJsonVersionAfterImport(embeddedVersion: String?) {
        if (embeddedVersion == null) return
        journaliserEchec {
            val previousVersion = getStoredJsonVersion()
            storage.saveString(KEY_JSON_VERSION, embeddedVersion)
            DatabaseChangeNotifier.notifyVersionUpdate(previousVersion ?: DEFAULT_VERSION, embeddedVersion)
        }
    }

    private suspend fun lire(cle: String): String? = storage.getString(cle, "").ifBlank { null }

    private inline fun journaliserEchec(enregistrer: () -> Unit) {
        try {
            enregistrer()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e(TAG, "Version non enregistrée", e)
        }
    }

    companion object {
        private const val TAG = "DatabaseVersionManager"
        private const val KEY_DB_VERSION = "database_version"
        private const val KEY_DB_LAST_UPDATE = "database_last_update"
        private const val KEY_JSON_VERSION = "json_version"

        /** Version d'une base dont la version n'a jamais été enregistrée. */
        const val DEFAULT_VERSION = "1.0.0"
    }
}
