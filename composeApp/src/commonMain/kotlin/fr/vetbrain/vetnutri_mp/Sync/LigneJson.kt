package fr.vetbrain.vetnutri_mp.Sync

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Valeur de [colonne] en texte ; null : colonne absente, NULL ou valeur composée. */
internal fun JsonObject.texte(colonne: String): String? = (this[colonne] as? JsonPrimitive)?.contentOrNull
