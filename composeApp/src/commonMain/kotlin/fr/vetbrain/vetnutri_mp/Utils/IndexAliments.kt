package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Data.NutrientFilter
import fr.vetbrain.vetnutri_mp.Data.NutrientOperator
import fr.vetbrain.vetnutri_mp.Data.NutrientQuantity
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.SortCriteria
import fr.vetbrain.vetnutri_mp.Data.SortOrder
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain

/** Teneurs lues en base pour une recherche : par aliment (uuid), puis par nutriment. */
typealias TeneursParAliment = Map<String, Map<Nutrient, Double>>

/** Nutriment qui porte chaque critère de tri ; le nom n'en a pas. */
private val NUTRIMENT_DU_TRI: Map<SortCriteria, Nutrient> = mapOf(
    SortCriteria.PROTEIN to NutrientMain.PROTEINE,
    SortCriteria.FAT to NutrientMain.LIPIDE,
    SortCriteria.CARBOHYDRATE to NutrientMain.GLUCIDE,
    SortCriteria.FIBER to NutrientMain.CELLULOSE,
    SortCriteria.ENERGY to NutrientMain.ENERGIE,
    SortCriteria.CALCIUM to NutrientMacro.CAL,
    SortCriteria.PHOSPHORUS to NutrientMacro.PHOS
)

/** Teneurs exigées par le filtre « acides aminés ». */
private val ACIDES_AMINES_EXIGES = listOf(AAEnum.LYSINE, AAEnum.METHIONINE)

/** Teneurs à lire en base pour appliquer ces filtres : les listes d'aliments sont chargées sans elles. */
val FoodSearchFilters.nutrimentsRequis: List<Nutrient>
    get() = buildSet<Nutrient> {
        nutrientFilters.forEach { filtre -> filtre.nutrient?.let { add(it) } }
        sortCriteria?.let { NUTRIMENT_DU_TRI[it] }?.let { add(it) }
        if (aminoOnly) addAll(ACIDES_AMINES_EXIGES)
    }.toList()

/**
 * Aliments préparés pour la recherche : textes normalisés et ordre alphabétique, calculés une fois par liste. Avec
 * plusieurs milliers de fiches, à construire et à interroger hors du fil de l'interface.
 */
class IndexAliments(aliments: List<AlimentEv>) {
    private val textes: Map<String, String> =
        aliments.associate { it.uuid to Recherche.indexer(it.nom.orEmpty(), it.brand, it.gamme, it.ingredients) }

    // La base rend les aliments dans l'ordre de leur enregistrement
    private val parNom = aliments.sortedBy { textes.getValue(it.uuid) }

    /** Identifiants des aliments indexés. */
    val uuids: List<String> get() = parNom.map { it.uuid }

    /**
     * Aliments retenus par [filtres], complétés par [teneurs], dans l'ordre demandé ; à défaut, par nom, ceux dont le
     * nom commence par le mot cherché d'abord. L'énergie est celle de [referenceEv].
     */
    fun chercher(
        filtres: FoodSearchFilters,
        teneurs: TeneursParAliment = emptyMap(),
        referenceEv: ReferenceEv? = null
    ): List<AlimentEv> {
        val mots = Recherche.mots(filtres.searchQuery)
        val convient = filtres.criteresDeFiche()
        val trouves = parNom
            .filter { convient(it) && Recherche.correspond(mots, textes.getValue(it.uuid)) }
            .map { it.avecTeneurs(teneurs[it.uuid].orEmpty()) }
            .filter { filtres.accepteTeneurs(it, referenceEv) }
        val critere = filtres.sortCriteria
        val nutriment = NUTRIMENT_DU_TRI[critere]
        return when {
            nutriment != null -> trouves.trier(filtres.sortOrder) { it.getNutrient(nutriment, referenceEv) ?: 0.0 }
            critere != null -> trouves.trier(filtres.sortOrder) { it.nom.orEmpty() }
            mots.isNotEmpty() -> trouves.sortedBy { Recherche.rang(mots, textes.getValue(it.uuid)) }
            else -> trouves
        }
    }
}

/** Critères portant sur la fiche ; « tous » (type, groupe, espèce, indication) et une base vide ne filtrent rien. */
private fun FoodSearchFilters.criteresDeFiche(): (AlimentEv) -> Boolean {
    val type = selectedFoodType.takeIf { it != FoodKind.ALL }
    val groupe = selectedFoodGroup.takeIf { it != GroupAlim.ALL }
    val espece = selectedEspece.takeIf { it != Espece.CH }
    val incluses = selectedIndications - AlimIndic.ALL
    val exclues = excludedIndications - AlimIndic.ALL
    val base = dataB?.takeIf { it.isNotEmpty() }?.trim()
    return { aliment ->
        (includeDeprecated || !aliment.deprecated) &&
            (type == null || aliment.typeAliment == type) &&
            (groupe == null || aliment.group == groupe) &&
            (espece == null || aliment.convientA(espece)) &&
            (incluses.isEmpty() || aliment.indicat.any { it in incluses }) &&
            aliment.indicat.none { it in exclues } &&
            (base == null || aliment.dataB?.trim() == base)
    }
}

/** Vrai si l'aliment est destiné à [espece], à toutes, ou si sa fiche n'en nomme aucune. */
private fun AlimentEv.convientA(espece: Espece): Boolean {
    val especes = getEspecesList()
    return especes.isEmpty() || Espece.CH in especes || espece in especes
}

private fun FoodSearchFilters.accepteTeneurs(aliment: AlimentEv, referenceEv: ReferenceEv?): Boolean =
    nutrientFilters.all { it.accepte(aliment, referenceEv) } &&
        (!aminoOnly || ACIDES_AMINES_EXIGES.all { (aliment.getNutrient(it, referenceEv) ?: 0.0) > 0.0 })

/** Une teneur inconnue est acceptée : la fiche allégée ne la porte pas encore. */
private fun NutrientFilter.accepte(aliment: AlimentEv, referenceEv: ReferenceEv?): Boolean {
    val limite = value ?: return true
    val teneur = nutrient?.let { aliment.getNutrient(it, referenceEv) } ?: return true
    return when (operator) {
        NutrientOperator.GREATER_OR_EQUAL -> teneur >= limite
        NutrientOperator.LESS_OR_EQUAL -> teneur <= limite
    }
}

private fun AlimentEv.avecTeneurs(teneurs: Map<Nutrient, Double>): AlimentEv {
    if (teneurs.isEmpty()) return this
    val lues = teneurs.mapValues { (nutriment, valeur) -> NutrientQuantity(valeur, nutriment.label) }
    return copy(valMap = (valMap + lues).toMutableMap())
}

/** Tri stable dont la [cle] n'est calculée qu'une fois par aliment : l'énergie peut demander une équation. */
private fun <C : Comparable<C>> List<AlimentEv>.trier(ordre: SortOrder, cle: (AlimentEv) -> C): List<AlimentEv> {
    val avecCle = map { it to cle(it) }
    val tries = when (ordre) {
        SortOrder.ASCENDING -> avecCle.sortedBy { it.second }
        SortOrder.DESCENDING -> avecCle.sortedByDescending { it.second }
    }
    return tries.map { it.first }
}
