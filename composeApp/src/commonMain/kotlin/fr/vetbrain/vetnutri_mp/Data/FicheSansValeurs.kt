package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.traduireRace
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Utils.enTexte

/*
 * Exercice « animal sans valeurs » : l'étudiant reçoit une fiche vide et un énoncé, et la remplit comme un vrai cas.
 */

/**
 * [fichePublique] ([preparerFichePublique]) sans ses valeurs : restent l'espèce, et chaque consultation avec sa date
 * seule, la première ayant une ration actuelle vide, comme une consultation neuve. Les aliments de la ration actuelle
 * restent à choisir, sans dire leurs quantités. [enonce] : écrit dans l'observation de la première consultation, si
 * l'étudiant n'a pas d'autre endroit où le lire.
 */
fun sansValeurs(fichePublique: String, enonce: String? = null): String {
    val fiche = jsonEchange.decodeFromString(ApiEnvelope.serializer(), fichePublique)
    val animal = requireNotNull(fiche.animals.singleOrNull()) { "La fiche doit contenir un seul animal." }
    val consultations = animal.consultations.sansCorriges(avecRationActuelle = true)
    val premiere = consultations.premiere()
    val cites = consultations.flatMap { c -> c.rations.flatMap { r -> r.items.map { it.foodId } } }.toSet()
    val vide = AnimalApi(
        uuid = animal.uuid,
        name = animal.name,
        isDead = false,
        externalId = animal.externalId,
        sexId = Sex.ID_NON_PRECISE,
        specieId = animal.specieId,
        ownerName = animal.ownerName,
        breed = "",
        summary = "",
        consultations = consultations.map { c ->
            val debut = c === premiere
            ConsultationApi(
                uuid = c.uuid,
                date = c.date,
                observation = enonce.takeIf { debut }.orEmpty(),
                rations = if (debut) listOf(rationActuelleVide(c.uuid)) else emptyList()
            )
        }
    )
    return jsonEchange.encodeToString(
        ApiEnvelope.serializer(),
        fiche.copy(
            animals = listOf(vide),
            foods = fiche.foods.filter { it.uuid in cites },
            references = emptyList(),
            equations = emptyList()
        )
    )
}

private fun rationActuelleVide(consultationId: String) = RationApi(
    uuid = "r0",
    consultationId = consultationId,
    name = translate(LocalizationKeys.Ration.CURRENT_NAME),
    coef = 1.0,
    isCurrent = true,
    number = 1,
    specie = null,
    isRecipe = false,
    description = "",
    items = emptyList()
)

/**
 * Énoncé proposé à l'enseignant : ce que dit [fichePublique] et que [sansValeurs] retire. Ce que l'étudiant doit trouver
 * (poids idéal, référentiel, coefficients) n'y est pas.
 */
fun enonceDesValeurs(fichePublique: String): String {
    val fiche = jsonEchange.decodeFromString(ApiEnvelope.serializer(), fichePublique)
    val animal = requireNotNull(fiche.animals.singleOrNull()) { "La fiche doit contenir un seul animal." }
    val espece = Espece.depuisCode(animal.specieId)
    val aliments = fiche.foods.associate { it.uuid to it.name.orEmpty() }
    fun ligne(cle: String, valeur: String?) = valeur?.takeIf { it.isNotBlank() }?.let { translate(cle, it.trim()) }

    val identite = listOfNotNull(
        listOfNotNull(
            espece.translateEnum(),
            animal.breed.takeIf { it.isNotBlank() }?.let { traduireRace(it, espece) },
            Sex.entries.firstOrNull { it.id == animal.sexId }?.translateEnum()
        ).joinToString(", "),
        ligne("enonce.naissance", animal.birthdate?.enTexte()),
        animal.summary.trim().takeIf { it.isNotEmpty() }
    )
    val consultations = animal.consultations.sansCorriges(avecRationActuelle = true)
        .sortedBy { it.date?.toEpochDays() ?: Long.MAX_VALUE }
        .map { c ->
            listOfNotNull(
                ligne("enonce.consultation", c.date?.enTexte()),
                ligne("enonce.motif", c.objective),
                ligne("enonce.poids", c.weightKg?.let(::nombreLisible)),
                ligne("enonce.nec", c.bcs?.toString()),
                ligne("enonce.mcs", c.mcs?.toString()),
                ligne("enonce.masseGrasse", c.bodyFatPercent?.let(::nombreLisible)),
                ligne("enonce.eau", c.waterMl?.let(::nombreLisible)),
                c.observation.trim().takeIf { it.isNotEmpty() },
                ligne("enonce.ration", c.rations.flatMap { it.items }.mapNotNull { l ->
                    aliments[l.foodId]?.takeIf { it.isNotBlank() }
                        ?.let { translate("enonce.aliment", it, nombreLisible(l.quantity)) }
                }.joinToString("\n"))
            )
        }
    return (listOf(identite) + consultations).filter { it.isNotEmpty() }
        .joinToString("\n\n") { it.joinToString("\n") }
}
