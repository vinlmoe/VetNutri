package fr.vetbrain.vetnutri_mp.PlatformFile

import fr.vetbrain.vetnutri_mp.Localization.translate

private fun sansFichiers(): Nothing = throw UnsupportedOperationException(translate("web.indisponible"))

/** Version web : aucun système de fichiers ; un fichier n'existe jamais. */
actual class PlatformFile actual constructor(actual val path: String) {
    actual val name: String get() = path.substringAfterLast('/')
    actual val absolutePath: String get() = path
    actual val length: Long get() = 0L
    actual val lastModified: Long get() = 0L
    actual fun exists(): Boolean = false
    actual fun isFile(): Boolean = false
    actual fun isDirectory(): Boolean = false
    actual fun mkdirs(): Boolean = false
    actual fun delete(): Boolean = false
    actual fun renameTo(dest: PlatformFile): Boolean = false
    actual fun copyTo(dest: PlatformFile, overwrite: Boolean) {
        sansFichiers()
    }
    actual fun listFiles(): List<PlatformFile>? = null
    actual fun readText(): String = sansFichiers()
    actual fun writeText(text: String) {
        sansFichiers()
    }

    actual companion object {
        actual fun create(path: String): PlatformFile = PlatformFile(path)
    }
}
