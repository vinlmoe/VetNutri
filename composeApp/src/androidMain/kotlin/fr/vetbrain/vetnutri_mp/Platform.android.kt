package fr.vetbrain.vetnutri_mp

/** Plateforme affichée au démarrage. */
class AndroidPlatform : Platform {
    override val name: String = "Android"
}

actual fun getPlatform(): Platform = AndroidPlatform()
