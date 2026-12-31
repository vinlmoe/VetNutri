package fr.vetbrain.vetnutri_mp

/** Système et version de Java, affichés avec les informations de l'application. */
class JVMPlatform : Platform {
    override val name: String = "${System.getProperty("os.name")}, Java ${System.getProperty("java.version")}"
}

actual fun getPlatform(): Platform = JVMPlatform()
