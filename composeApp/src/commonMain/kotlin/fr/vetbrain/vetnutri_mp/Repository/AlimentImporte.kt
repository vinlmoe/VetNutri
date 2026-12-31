package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentEvJson
import fr.vetbrain.vetnutri_mp.DataBase.FoodEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toFoodEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toNutrientValueEntities
import fr.vetbrain.vetnutri_mp.DataBase.NutrientValueEntity
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKindResolver
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Aliment prêt à être importé, quel que soit son format d'origine : [DatabaseFoodRepository] écrit les deux
 * formats de la même façon. Résultat figé par `ImportAlimentsTest`.
 */
internal class AlimentImporte(
    val uuid: String,
    val dateMaj: String?,
    val energieParEspece: Map<String, Double>,
    /** Publications à rattacher ; null si le format ne les porte pas : celles de la base sont alors gardées. */
    val publications: List<String>?,
    /** Valeurs nutritionnelles à écrire. */
    val valeurs: () -> List<NutrientValueEntity>,
    /** Fiche à écrire, à partir de celle qui existe déjà. */
    val fiche: (existante: FoodEntity?) -> FoodEntity
)

internal fun AlimentEv.aImporter() = AlimentImporte(
    uuid = uuid,
    dateMaj = lastUpdateDate,
    energieParEspece = energieParEspece,
    publications = biblioRefs.map { it.uuid },
    valeurs = { valMap.toNutrientValueEntities(uuid) },
    fiche = { existante ->
        toFoodEntity().copy(
            RefRation = existante?.RefRation,
            deprecated = if (deprecated) 1 else existante?.deprecated ?: 0
        )
    }
)

internal fun AlimentEvJson.aImporter() = AlimentImporte(
    uuid = UUID,
    dateMaj = dateMaj,
    energieParEspece = energieParEspece,
    publications = null,
    valeurs = {
        valMap.values.mapNotNull { quantite ->
            NutrientResolver.AllNutrientResolver(quantite.nut)?.let {
                NutrientValueEntity(UUID, it.label, quantite.value)
            }
        }
    },
    fiche = { existante -> existante?.miseAJourPar(this) ?: nouvelleFiche() }
)

/** Valeurs de l'aliment dont le nutriment est inconnu ; en grammes, l'ancien format ne disant pas leur unité. */
internal fun AlimentEvJson.valeursInconnues(): List<ValeurInconnue> =
    valMap.values.filter { it.nut.isNotBlank() && NutrientResolver.AllNutrientResolver(it.nut) == null }
        .map { ValeurInconnue(CustomNutrient.fromLabel(it.nut), UUID, it.value) }

private fun AlimentEvJson.nouvelleFiche(): FoodEntity {
    val conditionnement = nomConditionnement()
    return FoodEntity(
        uuid = UUID,
        groupAlim = GroupAlim.entries.find { it.name == group }?.ordinal ?: 0,
        typeAlim = FoodKindResolver.resoudreFoodKindBrut(foodKind)?.ordinal ?: 0,
        ingredients = ingredients,
        price = prix,
        categPrice = categoriePrix,
        brand = marque,
        gamme = gamme,
        cont = conditionnement,
        unitPres = 0,
        quantityPres = quantInt,
        version = 1,
        date = "",
        nameDef = nom,
        consistent = if (conditionnement == ContEnum.NO.name) 0 else 1,
        deprecated = if (deprecated) 1 else 0,
        DataB = DataB,
        RefRation = null,
        RefAlimUnif = null,
        name = nom,
        quantite = 0.0,
        lastUpdateDate = dateMaj,
        imageRef = imageRef,
        especesJson = nomsEspeces(),
        indicationsJson = nomsIndications()
    )
}

/** Groupe, type, date et image de la fiche existante sont gardés ; « obsolète » ne se retire pas. */
private fun FoodEntity.miseAJourPar(json: AlimentEvJson): FoodEntity = copy(
    nameDef = json.nom,
    ingredients = json.ingredients,
    price = json.prix,
    brand = json.marque,
    gamme = json.gamme,
    categPrice = json.categoriePrix,
    deprecated = if (json.deprecated) 1 else deprecated,
    DataB = json.DataB,
    cont = json.nomConditionnement(),
    quantityPres = json.quantInt,
    especesJson = json.nomsEspeces(),
    indicationsJson = json.nomsIndications()
)

/** Les plus anciens fichiers écrivent « yes » pour une boîte ; un code inconnu vaut « NO ». */
private fun AlimentEvJson.nomConditionnement(): String =
    cont.trim().uppercase().let { if (it == "YES") ContEnum.CAN else ContEnum.getByName(it) }.name

/** Une espèce inconnue de cette version garde son texte. */
private fun AlimentEvJson.nomsEspeces(): String = Json.encodeToString(Especes.map(Espece::nomOuTexte))

private fun AlimentEvJson.nomsIndications(): String =
    Json.encodeToString(indication.map { AlimIndic.getFromString(it).name })
