package fr.vetbrain.vetnutri_mp.Data

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Ce qu'un accès public montre d'une fiche : [consultations] choisies (null : toutes) et, si
 * [avecCorrige], ce que l'enseignant a proposé (rations, compte rendu, ordonnance). Sans le corrigé,
 * [avecRationActuelle] laisse la ration que l'animal reçoit déjà à la première consultation montrée : c'est l'énoncé,
 * pas la réponse.
 */
data class ChoixFichePublique(
    val consultations: Set<String>? = null,
    val avecCorrige: Boolean = true,
    val avecRationActuelle: Boolean = false
)

/**
 * Fiche à donner à lire SANS compte, tirée de l'export d'un animal ([exportJson]). N'importe qui
 * peut lire ce contenu en entier, écran ou non : tout ce qui n'est pas montré en est donc retiré.
 *  - toujours anonymisée ([anonymiserAnimal]) ; le serveur le vérifie aussi ;
 *  - consultations non choisies retirées, avec les pesées faites après la dernière choisie si une
 *    consultation plus récente est retirée (elles diraient la suite du cas) ;
 *  - sans le corrigé : ni ration (sauf l'actuelle, sur demande), ni compte rendu, ni ordonnance, ni prévision de poids ;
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
        .let { if (choix.avecCorrige) it else it.sansCorriges(choix.avecRationActuelle) }
    val montre = anonymiserAnimal(
        animal.sansRattachementExamen().copy(
            weights = if (suiteRetiree) animal.weights.filter { it.date <= fin } else animal.weights,
            consultations = consultations
        )
    )
    return jsonEchange.encodeToString(ApiEnvelope.serializer(), export.avecSeulement(sansIdentifiants(montre)))
}

/** La fiche avec la réponse, et l'énoncé qui s'en tire ; [corrige] null : la fiche n'a pas de réponse. */
class EnonceEtCorrige(val enonce: String, val corrige: String?)

/**
 * Sépare une fiche publique ([preparerFichePublique], avec le corrigé) : l'énoncé, qui garde la ration que l'animal
 * reçoit déjà, et le corrigé. Les identifiants sont les mêmes des deux côtés : passer de l'un à l'autre reste sur la
 * même consultation.
 */
fun separerCorrige(fichePublique: String): EnonceEtCorrige {
    val complet = jsonEchange.decodeFromString(ApiEnvelope.serializer(), fichePublique)
    val animal = requireNotNull(complet.animals.singleOrNull()) { "La fiche doit contenir un seul animal." }
    val enonce = animal.copy(consultations = animal.consultations.sansCorriges(avecRationActuelle = true))
    if (enonce == animal) return EnonceEtCorrige(fichePublique, null)
    val texte = jsonEchange.encodeToString(ApiEnvelope.serializer(), complet.avecSeulement(enonce))
    return EnonceEtCorrige(texte, fichePublique)
}

/** L'export réduit à [animal] (déjà préparé) et aux aliments, référentiels et équations qu'il cite. */
private fun ApiEnvelope.avecSeulement(animal: AnimalApi): ApiEnvelope {
    val export = this
    val consultations = animal.consultations
    val aliments = consultations.flatMap { c -> c.rations.flatMap { r -> r.items.map { it.foodId } } }.toSet()
    val referentiels = consultations.flatMap { c ->
        listOfNotNull(c.referenceGeneraleId) + c.diseaseReferences + c.herdParameters.mapNotNull { it.referenceId }
    }.toSet()
    val references = export.references.filter { it.uuid in referentiels }
    val equationsCitees = references.flatMap { it.equationsCitees() }.toSet()

    val foods = export.foods.filter { it.uuid in aliments }.map { it.copy(rationId = null) }
    val equations = export.equations.filter { it.uuid in equationsCitees }
    val nutriments = codesCites(foods, references, equations)
    return export.copy(
        generatedAtEpochMs = 0,
        animals = listOf(animal),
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
}

/** Mots-clés et conseils ne partent pas avec la fiche : la consultation ne les cite plus. */
private fun ConsultationApi.sansFichesLiees() =
    copy(keywords = emptyList(), prescriptionSelectedConseilIds = emptyList())

/**
 * Consultations sans la réponse de l'enseignant. La ration actuelle ne reste que dans la plus ancienne : dans les
 * suivantes, c'est souvent celle qu'il vient de proposer.
 */
internal fun List<ConsultationApi>.sansCorriges(avecRationActuelle: Boolean): List<ConsultationApi> {
    val premiere = premiere()
    return map { it.sansCorrige(avecRationActuelle && it === premiere) }
}

internal fun List<ConsultationApi>.premiere(): ConsultationApi? =
    minByOrNull { it.date?.toEpochDays() ?: Long.MAX_VALUE }

/** La consultation telle qu'un étudiant la reçoit avant de travailler : rien de ce que l'enseignant propose. */
private fun ConsultationApi.sansCorrige(avecRationActuelle: Boolean) = copy(
    rations = if (avecRationActuelle) rations.filter { it.isCurrent } else emptyList(),
    report = "",
    prescriptionAnamnese = "",
    prescriptionExamenClinique = "",
    prescriptionFacteurNutritionnelClef = "",
    prescriptionAdditionalText = "",
    prescriptionLocalHtmlSections = emptyList(),
    prescriptionSelectedRationIds = emptyList(),
    weightForecastSelection = null
)

/** Identifiant de l'animal de toute fiche publique ([sansIdentifiants]). */
private const val ANIMAL_PUBLIC = "a1"

/**
 * Fiche publique dont [animalId] est la copie personnelle (« Copier dans mon espace ») ; null pour une autre fiche,
 * duplicata d'un cas reçu compris : celui-ci garde l'identifiant de l'animal de son auteur.
 */
fun ficheDeTdCopiee(animalId: String?): String? = animalId
    ?.takeIf { estDuplicataDeCas(it) && identifiantDansLeCas(it) == ANIMAL_PUBLIC }
    ?.let { remiseDeLAnimal(it) }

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
