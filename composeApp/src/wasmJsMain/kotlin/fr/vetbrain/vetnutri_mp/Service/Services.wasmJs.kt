package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.PlatformFile.PlatformFile

private fun <T> sansFichiers(): Result<T> = Result.failure(UnsupportedOperationException(translate("web.indisponible")))

/** Version web : aucun dossier de sauvegarde ni de données. */
actual class FileService actual constructor() {
    actual suspend fun getBackupDirectory(): PlatformFile = PlatformFile("")
    actual suspend fun getDataDirectory(): PlatformFile = PlatformFile("")
    actual suspend fun createDirectoryIfNotExists(directory: PlatformFile): Result<Unit> = sansFichiers()
    actual suspend fun fileExists(file: PlatformFile): Boolean = false
    actual suspend fun deleteFile(file: PlatformFile): Result<Unit> = Result.success(Unit)
    actual suspend fun listFiles(directory: PlatformFile): List<PlatformFile> = emptyList()
    actual suspend fun copyFile(source: PlatformFile, destination: PlatformFile): Result<Unit> = sansFichiers()
    actual suspend fun moveFile(source: PlatformFile, destination: PlatformFile): Result<Unit> = sansFichiers()
    actual suspend fun writeText(file: PlatformFile, text: String): Result<Unit> = sansFichiers()
    actual suspend fun readText(file: PlatformFile): Result<String> = sansFichiers()
}

private fun <T> sansPartage(): Result<T> = Result.failure(UnsupportedOperationException(translate("web.pasDePartage")))

/** Partage par jsonbin.io : absent de la version web, où les clés seraient publiées avec le site. */
actual class JsonShareService {
    actual suspend fun uploadJson(jsonContent: String, options: ShareOptions): Result<ShareLink> = sansPartage()

    actual suspend fun downloadJson(binId: String, keyBase64: String?, ivBase64: String?): Result<String> =
            sansPartage()

    actual fun extractBinIdFromUrl(url: String): String? = null

    actual fun parseQrPayload(text: String): JsonBinQrPayload? = null
}

actual fun createJsonShareService(): JsonShareService = JsonShareService()
