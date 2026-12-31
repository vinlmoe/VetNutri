package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.PlatformFile.PlatformFile
import kotlinx.serialization.json.Json
import okio.BufferedSource

actual fun Json.encodeEnvelopeToFile(envelope: ApiEnvelope, file: PlatformFile): Result<Unit> = try {
    file.writeText(encodeToString(ApiEnvelope.serializer(), envelope))
    Result.success(Unit)
} catch (e: Exception) {
    e.rethrowIfCancellation()
    Result.failure(e)
}

internal actual fun Json.decoderEnveloppe(source: BufferedSource): ApiEnvelope =
        decodeFromString(ApiEnvelope.serializer(), source.readUtf8())
