package fr.vetbrain.vetnutri_mp.Utils

import kotlinx.serialization.json.Json

/** Format des fichiers d'export : tout est écrit, sauf les champs null. */
fun createExportJson(): Json = Json {
    prettyPrint = isDebugBuild()
    encodeDefaults = true
    ignoreUnknownKeys = true
    explicitNulls = false
}
