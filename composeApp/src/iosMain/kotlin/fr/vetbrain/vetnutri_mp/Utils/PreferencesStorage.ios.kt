package fr.vetbrain.vetnutri_mp.Utils

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSUserDefaults

actual class PreferencesStorage {
    private val userDefaults = NSUserDefaults.standardUserDefaults

    actual suspend fun saveString(key: String, value: String) {
        withContext(Dispatchers.Main) {
            userDefaults.setObject(value, key)
            userDefaults.synchronize()
        }
    }

    actual suspend fun getString(key: String, defaultValue: String): String =
        withContext(Dispatchers.Main) { userDefaults.stringForKey(key) ?: defaultValue }

    actual suspend fun remove(key: String) {
        withContext(Dispatchers.Main) {
            userDefaults.removeObjectForKey(key)
            userDefaults.synchronize()
        }
    }
}

actual fun createPreferencesStorage(): PreferencesStorage = PreferencesStorage()
