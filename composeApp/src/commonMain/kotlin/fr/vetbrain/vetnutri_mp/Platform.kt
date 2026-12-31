package fr.vetbrain.vetnutri_mp

/** Système où tourne l'application, affiché au démarrage. */
interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
