package fr.vetbrain.vetnutri_mp.Utils

/** Ouverture d'une adresse dans le navigateur du système. */
expect object PlatformUrlOpener {
    fun openUrl(url: String)
}
