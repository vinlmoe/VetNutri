package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Localization.translate

/** Condition sur la teneur en un nutriment, dans son unité pour 100 g. */
data class NutrientFilter(
    val nutrient: Nutrient? = null,
    val operator: NutrientOperator = NutrientOperator.GREATER_OR_EQUAL,
    val value: Double? = null
)

/** Comparaison d'un [NutrientFilter]. */
enum class NutrientOperator(val displayName: String) {
    GREATER_OR_EQUAL("≥"),
    LESS_OR_EQUAL("≤")
}

/** Critère de tri des aliments trouvés. */
enum class SortCriteria {
    NAME,
    PROTEIN,
    FAT,
    CARBOHYDRATE,
    FIBER,
    ENERGY,
    CALCIUM,
    PHOSPHORUS;

    val displayName: String get() = translate("tri.critere.$name")
}

/** Sens du tri des aliments trouvés. */
enum class SortOrder {
    ASCENDING,
    DESCENDING;

    val displayName: String get() = translate("tri.ordre.$name")
}

/** Filtres et tri d'une recherche d'aliments, communs aux écrans qui listent des aliments. */
data class FoodSearchFilters(
    val searchQuery: String = "",
    val selectedFoodType: FoodKind? = null,
    val selectedFoodGroup: GroupAlim? = null,
    val selectedEspece: Espece? = null,
    val selectedIndications: Set<AlimIndic> = emptySet(),
    /** Indications que l'aliment ne doit pas porter. */
    val excludedIndications: Set<AlimIndic> = emptySet(),
    val dataB: String? = null,
    val includeDeprecated: Boolean = false,
    val aminoOnly: Boolean = false,
    val nutrientFilters: List<NutrientFilter> = emptyList(),
    val sortCriteria: SortCriteria? = null,
    val sortOrder: SortOrder = SortOrder.ASCENDING
)
