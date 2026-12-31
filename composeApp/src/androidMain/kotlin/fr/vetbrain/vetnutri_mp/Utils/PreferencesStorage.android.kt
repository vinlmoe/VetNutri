package fr.vetbrain.vetnutri_mp.Utils

import android.content.Context
import android.content.SharedPreferences
import fr.vetbrain.vetnutri_mp.Localization.AndroidContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual class PreferencesStorage(private val context: Context) {
    private val sharedPreferences: SharedPreferences by lazy {
        context.getSharedPreferences("vetnutri_preferences", Context.MODE_PRIVATE)
    }

    actual suspend fun saveString(key: String, value: String) {
        withContext(Dispatchers.IO) { sharedPreferences.edit().putString(key, value).apply() }
    }

    actual suspend fun getString(key: String, defaultValue: String): String =
        withContext(Dispatchers.IO) { sharedPreferences.getString(key, defaultValue) ?: defaultValue }

    actual suspend fun remove(key: String) {
        withContext(Dispatchers.IO) { sharedPreferences.edit().remove(key).apply() }
    }
}

actual fun createPreferencesStorage(): PreferencesStorage =
    PreferencesStorage(AndroidContext.appContext)
