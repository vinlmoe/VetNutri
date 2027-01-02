package fr.vetbrain.vetnutri_mp.EnLigne

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

// Formats de `/catalog/nutrient-values`, communs à la session d'un compte et au poste d'un étudiant en épreuve.

internal fun corpsValeursDesAliments(aliments: List<String>): String =
        buildJsonObject { put("foods", JsonArray(aliments.map { JsonPrimitive(it) })) }.toString()

/** Valeurs (libellé, valeur) par aliment. */
internal fun lireValeursDesAliments(texte: String): Map<String, List<Pair<String, Double>>> {
    val reponse = Json.parseToJsonElement(texte).jsonObject
    val libelles = (reponse["labels"] as? JsonArray).orEmpty().map { (it as? JsonPrimitive)?.contentOrNull.orEmpty() }
    val valeurs = reponse["values"] as? JsonObject ?: return emptyMap()
    return valeurs.mapValues { (_, paires) ->
        (paires as? JsonArray).orEmpty().mapNotNull { paire ->
            val p = paire as? JsonArray ?: return@mapNotNull null
            val libelle = (p.getOrNull(0) as? JsonPrimitive)?.intOrNull?.let { libelles.getOrNull(it) }
                    ?: return@mapNotNull null
            libelle to ((p.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: 0.0)
        }
    }
}

/** Valeur d'un même libellé par aliment. */
internal fun lireValeursDuLibelle(texte: String): Map<String, Double> {
    val valeurs = Json.parseToJsonElement(texte).jsonObject["values"] as? JsonObject ?: return emptyMap()
    return valeurs.mapValues { (_, v) -> (v as? JsonPrimitive)?.doubleOrNull ?: 0.0 }
}
