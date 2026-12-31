package fr.vetbrain.vetnutri_mp.Data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Ce qu'un accès public montre d'une fiche : [consultations] choisies (null : toutes) et, si
 * [avecCorrige], ce que l'enseignant a proposé (rations, compte rendu, ordonnance).
 */
data class ChoixFichePublique(val consultations: Set<String>? = null, val avecCorrige: Boolean = true)

/**
 * Fiche à donner à lire SANS compte, tirée de l'export d'un animal ([exportJson]). N'importe qui
 * peut lire ce contenu en entier, écran ou non : tout ce qui n'est pas montré en est donc retiré.
 *  - toujours anonymisée ([anonymiserAnimal]) ; le serveur le vérifie aussi ;
 *  - consultations non choisies retirées, avec les pesées faites après la dernière choisie si une
 *    consultation plus récente est retirée (elles diraient la suite du cas) ;
 *  - sans le corrigé : ni ration, ni compte rendu, ni ordonnance, ni prévision de poids ;
 *  - seulement les aliments, référentiels et équations que cite ce qui reste : la liste des aliments
 *    d'une ration retirée en donnerait la composition ;
 *  - ni conseils, ni recettes, ni bibliographie, ni rattachement à un examen ;
 *  - identifiants de l'animal, de ses consultations, rations et pesées remplacés par des numéros :
 *    rien ne relie la fiche publique à celle de la base.
 *
 * Lève [IllegalArgumentException] si l'export n'a pas exactement un animal, ou si aucune des
 * consultations choisies ne s'y trouve.
 */
fun preparerFichePublique(exportJson: String, choix: ChoixFichePublique = ChoixFichePublique()): String {
    val export = jsonEchange.decodeFromString(ApiEnvelope.serializer(), exportJson)
    val animal = requireNotNull(export.animals.singleOrNull()) { "La fiche doit contenir un seul animal." }
    val (gardees, retirees) = animal.consultations.partition {
        choix.consultations == null || it.uuid in choix.consultations
    }
    require(gardees.isNotEmpty() || choix.consultations == null) {
        "Aucune des consultations choisies n'est dans la fiche."
    }
    val fin = gardees.mapNotNull { it.date }.maxOrNull()
    val suiteRetiree = fin != null && retirees.any { c -> c.date?.let { it > fin } == true }

    val consultations = gardees.map { it.sansFichesLiees() }
        .map { if (choix.avecCorrige) it else it.sansCorrige() }
    val montre = anonymiserAnimal(
        animal.sansRattachementExamen().copy(
            weights = if (suiteRetiree) animal.weights.filter { it.date <= fin } else animal.weights,
            consultations = consultations
        )
    )

    val aliments = consultations.flatMap { c -> c.rations.flatMap { r -> r.items.map { it.foodId } } }.toSet()
    val referentiels = consultations.flatMap { c ->
        listOfNotNull(c.referenceGeneraleId) + c.diseaseReferences + c.herdParameters.mapNotNull { it.referenceId }
    }.toSet()
    val references = export.references.filter { it.uuid in referentiels }
    val equationsCitees = references.flatMap { it.equationsCitees() }.toSet()

    val foods = export.foods.filter { it.uuid in aliments }.map { it.copy(rationId = null) }
    val equations = export.equations.filter { it.uuid in equationsCitees }
    val nutriments = codesCites(foods, references, equations)
    val fiche = export.copy(
        generatedAtEpochMs = 0,
        animals = listOf(sansIdentifiants(montre)),
        foods = foods,
        references = references,
        equations = equations,
        customNutrients = export.customNutrients.filter { it.label in nutriments },
        rations = emptyList(),
        recipes = emptyList(),
        biblioRefs = emptyList(),
        conseils = emptyList(),
        consultationKeywords = emptyList()
    )
    return jsonEchange.encodeToString(ApiEnvelope.serializer(), fiche)
}

/** Mots-clés et conseils ne partent pas avec la fiche : la consultation ne les cite plus. */
private fun ConsultationApi.sansFichesLiees() =
    copy(keywords = emptyList(), prescriptionSelectedConseilIds = emptyList())

/** La consultation telle qu'un étudiant la reçoit avant de travailler : rien de ce que l'enseignant propose. */
private fun ConsultationApi.sansCorrige() = copy(
    rations = emptyList(),
    report = "",
    prescriptionAnamnese = "",
    prescriptionExamenClinique = "",
    prescriptionFacteurNutritionnelClef = "",
    prescriptionAdditionalText = "",
    prescriptionLocalHtmlSections = emptyList(),
    prescriptionSelectedRationIds = emptyList(),
    weightForecastSelection = null
)

/** Identifiants de la fiche remplacés partout où ils sont cités : « a1 », « c1 », « r2 »… */
private fun sansIdentifiants(animal: AnimalApi): AnimalApi {
    val nouveaux = mutableMapOf<String, String>()
    fun noter(id: String, lettre: String) {
        if (id !in nouveaux) nouveaux[id] = lettre + (nouveaux.size + 1)
    }
    noter(animal.uuid, "a")
    animal.weights.forEach { noter(it.uuid, "p") }
    animal.consultations.forEach { c ->
        noter(c.uuid, "c")
        c.rations.forEach { r ->
            noter(r.uuid, "r")
            r.items.forEach { noter(it.uuid, "l") }
        }
    }
    fun remplacer(e: JsonElement): JsonElement = when (e) {
        is JsonObject -> JsonObject(e.mapValues { remplacer(it.value) })
        is JsonArray -> JsonArray(e.map { remplacer(it) })
        is JsonPrimitive -> if (e.isString) nouveaux[e.content]?.let { JsonPrimitive(it) } ?: e else e
    }
    val arbre = jsonEchange.encodeToJsonElement(AnimalApi.serializer(), animal)
    return jsonEchange.decodeFromJsonElement(AnimalApi.serializer(), remplacer(arbre))
}
