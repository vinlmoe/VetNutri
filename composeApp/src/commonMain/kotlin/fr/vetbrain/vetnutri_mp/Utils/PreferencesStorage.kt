package fr.vetbrain.vetnutri_mp.Utils

/**
 * Préférences du poste, par clé : fichier du dossier de l'utilisateur (bureau), SharedPreferences (Android),
 * NSUserDefaults (iOS), mémoire de la page (web).
 */
expect class PreferencesStorage {
    /** Enregistre une valeur. */
    suspend fun saveString(key: String, value: String)

    /** Valeur de la clé, ou [defaultValue] si elle n'est pas enregistrée. */
    suspend fun getString(key: String, defaultValue: String = ""): String

    /** Oublie la clé. */
    suspend fun remove(key: String)
}

/** Accès aux préférences de la plateforme ; toutes les instances lisent les mêmes. */
expect fun createPreferencesStorage(): PreferencesStorage
