package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import kotlinx.serialization.json.Json

private val jsonAnonyme = Json {
    prettyPrint = isDebugBuild()
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/**
 * Export JSON sans le nom des propriétaires ni l'identifiant des animaux. Un texte illisible lève une erreur : rendu
 * tel quel, il serait partagé avec le nom du propriétaire.
 */
fun anonymizeExportJson(jsonContent: String): String {
    val envelope = jsonAnonyme.decodeFromString(ApiEnvelope.serializer(), jsonContent)
    val animaux = envelope.animals.map { it.copy(externalId = "anonyme", ownerName = "anonyme") }
    return jsonAnonyme.encodeToString(ApiEnvelope.serializer(), envelope.copy(animals = animaux))
}
