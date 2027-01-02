package fr.vetbrain.vetnutri_mp.Data

import kotlin.test.assertNotNull

/** Fichier d'échange d'un seul animal et de ses aliments. */
internal fun fichier(animal: AnimalApi, aliments: List<FoodApi> = emptyList()): String = jsonEchange.encodeToString(
    ApiEnvelope.serializer(),
    ApiEnvelope(version = "3", generatedAtEpochMs = 0, animals = listOf(animal), foods = aliments)
)

internal fun lireFichier(json: String?): ApiEnvelope =
    jsonEchange.decodeFromString(ApiEnvelope.serializer(), assertNotNull(json))

/** « Rex », chien mâle sans propriétaire nommé. */
internal fun ficheAnimal(
    uuid: String,
    consultations: List<ConsultationApi> = emptyList(),
    pesees: List<WeightEntryApi> = emptyList()
) = AnimalApi(
    uuid = uuid, name = "Rex", isDead = false, sexId = 1, specieId = "CHIEN", ownerName = "", breed = "", summary = "",
    weights = pesees, consultations = consultations
)

internal fun ficheRation(
    uuid: String,
    consultation: String,
    nom: String,
    lignes: List<RationItemApi>,
    numero: Int = 1
) = RationApi(
    uuid = uuid, consultationId = consultation, name = nom, coef = 1.0, isCurrent = numero == 1, number = numero,
    specie = "CHIEN", isRecipe = false, description = "", items = lignes
)
