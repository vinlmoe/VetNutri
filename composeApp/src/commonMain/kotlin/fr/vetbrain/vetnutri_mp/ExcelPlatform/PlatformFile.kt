package fr.vetbrain.vetnutri_mp.PlatformFile

/** Fichier ou dossier du disque : `java.io.File`, là où il n'existe pas (iOS) ; toujours absent dans le navigateur. */
expect class PlatformFile(path: String) {
    val path: String
    val name: String
    val absolutePath: String
    val length: Long
    val lastModified: Long

    fun exists(): Boolean
    fun isFile(): Boolean
    fun isDirectory(): Boolean
    fun mkdirs(): Boolean
    fun delete(): Boolean
    fun renameTo(dest: PlatformFile): Boolean
    fun copyTo(dest: PlatformFile, overwrite: Boolean = false)
    fun listFiles(): List<PlatformFile>?
    fun readText(): String
    fun writeText(text: String)

    companion object {
        fun create(path: String): PlatformFile
    }
}
