package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.DataBase.dossierApplication
import fr.vetbrain.vetnutri_mp.PlatformFile.PlatformFile
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.withContext

/** Applications installées : `backups` et `data` sont rangés dans le dossier de l'application. */
actual class FileService actual constructor() {
    actual suspend fun getBackupDirectory(): PlatformFile = dossier("backups")

    actual suspend fun getDataDirectory(): PlatformFile = dossier("data")

    actual suspend fun createDirectoryIfNotExists(directory: PlatformFile): Result<Unit> = surDisque {
        // Seconde vérification : un autre appel a pu créer le dossier entre-temps
        check(directory.isDirectory() || directory.mkdirs() || directory.isDirectory()) {
            "Cannot create directory ${directory.path}"
        }
    }

    actual suspend fun fileExists(file: PlatformFile): Boolean = withContext(AppDispatchers.IO) { file.exists() }

    actual suspend fun deleteFile(file: PlatformFile): Result<Unit> = surDisque {
        if (file.exists()) check(file.delete()) { "Cannot delete ${file.path}" }
    }

    actual suspend fun listFiles(directory: PlatformFile): List<PlatformFile> = surDisque {
        directory.listFiles().orEmpty()
    }.getOrElse { e ->
        AppLog.w("FileService", "Dossier illisible : ${directory.path}", e)
        emptyList()
    }

    actual suspend fun copyFile(source: PlatformFile, destination: PlatformFile): Result<Unit> = surDisque {
        source.copyTo(destination, overwrite = true)
    }

    actual suspend fun moveFile(source: PlatformFile, destination: PlatformFile): Result<Unit> = surDisque {
        check(source.renameTo(destination)) { "Cannot move ${source.path} to ${destination.path}" }
    }

    actual suspend fun writeText(file: PlatformFile, text: String): Result<Unit> = surDisque { file.writeText(text) }

    actual suspend fun readText(file: PlatformFile): Result<String> = surDisque { file.readText() }

    private suspend fun dossier(nom: String): PlatformFile = withContext(AppDispatchers.IO) {
        PlatformFile.create("${dossierApplication()}/$nom").also { it.mkdirs() }
    }

    private suspend fun <T> surDisque(operation: () -> T): Result<T> = withContext(AppDispatchers.IO) {
        try {
            Result.success(operation())
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            Result.failure(e)
        }
    }
}
