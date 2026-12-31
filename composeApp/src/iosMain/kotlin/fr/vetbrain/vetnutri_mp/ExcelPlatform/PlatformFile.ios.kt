package fr.vetbrain.vetnutri_mp.PlatformFile

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.*
import platform.posix.rename

/** Fichier du bac à sable d'iOS, par `NSFileManager`. */
@OptIn(ExperimentalForeignApi::class)
actual class PlatformFile actual constructor(actual val path: String) {
    private val fichiers = NSFileManager.defaultManager

    actual val name: String get() = (path as NSString).lastPathComponent
    actual val absolutePath: String get() = path
    actual val length: Long get() = (attribut(NSFileSize) as? NSNumber)?.longLongValue ?: 0L
    actual val lastModified: Long
        get() = (attribut(NSFileModificationDate) as? NSDate)?.let { (it.timeIntervalSince1970 * 1000).toLong() } ?: 0L

    private fun attribut(cle: String?): Any? = fichiers.attributesOfItemAtPath(path, null)?.get(cle)

    actual fun exists(): Boolean = fichiers.fileExistsAtPath(path)

    actual fun isDirectory(): Boolean = attribut(NSFileType) as? String == NSFileTypeDirectory

    actual fun isFile(): Boolean = exists() && !isDirectory()

    actual fun mkdirs(): Boolean = fichiers.createDirectoryAtPath(path, true, null, null)

    actual fun delete(): Boolean = fichiers.removeItemAtPath(path, null)

    actual fun renameTo(dest: PlatformFile): Boolean = fichiers.moveItemAtPath(path, dest.path, null)

    actual fun copyTo(dest: PlatformFile, overwrite: Boolean) {
        check(isFile()) { "Cannot read source $path" }
        check(overwrite || !dest.exists()) { "Destination already exists: ${dest.path}" }
        if (path == dest.path) return
        // Copie à côté puis renommage, d'un seul coup : une copie ratée ne détruit jamais la
        // destination (copie de récupération de la base, par exemple).
        val temporary = "${dest.path}.copy-${NSUUID().UUIDString}"
        try {
            check(fichiers.copyItemAtPath(path, temporary, null)) { "Cannot copy $path to ${dest.path}" }
            check(rename(temporary, dest.path) == 0) { "Cannot replace ${dest.path}" }
        } finally {
            fichiers.removeItemAtPath(temporary, null)
        }
    }

    actual fun listFiles(): List<PlatformFile>? =
            fichiers.contentsOfDirectoryAtPath(path, null)?.map { PlatformFile("$path/$it") }

    actual fun readText(): String =
            NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
                ?: error("Cannot read $path as UTF-8")

    actual fun writeText(text: String) {
        val parent = (path as NSString).stringByDeletingLastPathComponent
        if (parent.isNotEmpty()) {
            check(PlatformFile(parent).mkdirs()) { "Cannot create $parent" }
        }
        check((text as NSString).writeToFile(path, true, NSUTF8StringEncoding, null)) { "Cannot write $path" }
    }

    actual companion object {
        actual fun create(path: String): PlatformFile = PlatformFile(path)
    }
}
