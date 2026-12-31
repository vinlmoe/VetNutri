package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.PlatformFile.PlatformFile
import java.io.File
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import okio.BufferedSource

@OptIn(ExperimentalSerializationApi::class)
actual fun Json.encodeEnvelopeToFile(envelope: ApiEnvelope, file: PlatformFile): Result<Unit> = try {
    File(file.path).outputStream().use { encodeToStream(ApiEnvelope.serializer(), envelope, it) }
    Result.success(Unit)
} catch (e: Exception) {
    e.rethrowIfCancellation()
    Result.failure(e)
}

@OptIn(ExperimentalSerializationApi::class)
internal actual fun Json.decoderEnveloppe(source: BufferedSource): ApiEnvelope =
        decodeFromStream(ApiEnvelope.serializer(), source.inputStream())
