package fr.vetbrain.vetnutri_mp.Utils

/** Acceptation des conditions d'utilisation, gardée en préférences avec leur version. */
class TermsAcceptanceStorage {
    private val storage by lazy(::createPreferencesStorage)

    /** Vrai si la version en vigueur des conditions a été acceptée ; faux si on ne peut pas le lire. */
    suspend fun checkTermsAcceptance(): Boolean =
        lireOuNull(TAG, "Acceptation des conditions illisible") {
            storage.getString(KEY_TERMS_VERSION, "") == CURRENT_TERMS_VERSION &&
                storage.getString(KEY_TERMS_ACCEPTED, "false").toBoolean()
        } == true

    /** Enregistre l'acceptation de la version en vigueur. */
    suspend fun acceptTerms() {
        try {
            storage.saveString(KEY_TERMS_ACCEPTED, "true")
            storage.saveString(KEY_TERMS_VERSION, CURRENT_TERMS_VERSION)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e(TAG, "Acceptation des conditions non enregistrée", e)
        }
    }

    private companion object {
        const val TAG = "TermsAcceptanceStorage"
        const val KEY_TERMS_ACCEPTED = "terms_accepted"
        const val KEY_TERMS_VERSION = "terms_version"

        /** À changer avec le texte des conditions : chacun doit alors les accepter de nouveau. */
        const val CURRENT_TERMS_VERSION = "1.1"
    }
}
