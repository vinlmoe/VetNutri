package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.PlatformFile.PlatformFile

/** Fichiers de l'application sur l'appareil (sauvegardes, données) ; la version web n'en a aucun. */
expect class FileService() {
    /** Dossier des sauvegardes, créé au besoin. */
    suspend fun getBackupDirectory(): PlatformFile

    /** Dossier des données de l'application, créé au besoin. */
    suspend fun getDataDirectory(): PlatformFile

    /** Crée le dossier et ses parents ; réussit s'il existe déjà. */
    suspend fun createDirectoryIfNotExists(directory: PlatformFile): Result<Unit>

    suspend fun fileExists(file: PlatformFile): Boolean

    /** Supprime le fichier ; réussit s'il n'existe pas. */
    suspend fun deleteFile(file: PlatformFile): Result<Unit>
    suspend fun listFiles(directory: PlatformFile): List<PlatformFile>

    /** Copie le fichier, par-dessus [destination] si elle existe. */
    suspend fun copyFile(source: PlatformFile, destination: PlatformFile): Result<Unit>

    /** Déplace ou renomme le fichier ; une [destination] existante peut faire échouer (Windows). */
    suspend fun moveFile(source: PlatformFile, destination: PlatformFile): Result<Unit>
    suspend fun writeText(file: PlatformFile, text: String): Result<Unit>
    suspend fun readText(file: PlatformFile): Result<String>
}
