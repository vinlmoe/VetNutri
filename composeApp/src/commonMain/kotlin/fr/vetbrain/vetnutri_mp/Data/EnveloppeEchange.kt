package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.AppLog
import kotlinx.serialization.json.Json

/** JSON des fiches échangées (copies d'examen, cas, accès publics) et de leur API : un champ nul peut être absent. */
internal val jsonEchange = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

/** JSON gardé dans une colonne ou un réglage : tous les champs écrits, même nuls ; une clé inconnue est ignorée. */
internal val jsonStocke = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** Export de fiches lu dans [texte] ; null, journalisé au nom de [origine], si ce n'en est pas un. */
internal fun lireEnveloppe(texte: String, origine: String): ApiEnvelope? = try {
    jsonEchange.decodeFromString(ApiEnvelope.serializer(), texte)
} catch (e: IllegalArgumentException) {
    // SerializationException comprise
    AppLog.d(origine, "Export illisible : ${e.message}")
    null
}

/** L'animal sans aucun lien avec un examen : un cas ou une fiche publique n'est pas une copie. */
internal fun AnimalApi.sansRattachementExamen(): AnimalApi =
    copy(exam = false, examStudentId = null, examStudentNumber = null, examExerciseId = null)

/** Identifiants de toutes les équations que cite le référentiel. */
internal fun ReferenceEvApi.equationsCitees(): List<String> =
    listOfNotNull(equationBW, equationBEE, equationDEcom, equationDEraw, equationME) + equationsNut
