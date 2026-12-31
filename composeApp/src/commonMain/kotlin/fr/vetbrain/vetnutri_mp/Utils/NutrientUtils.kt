package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.NutrientCategory
import fr.vetbrain.vetnutri_mp.Localization.translate

/** Catégories de nutriments : contenu, nom et description affichés. */
object NutrientUtils {

    fun getNutrientsForCategory(category: MainNutrientEnum): List<Nutrient> =
        NutrientResolver.nutrimentsStandard.filter { it.getMNE() == category }

    /** Catégories proposées au choix des nutriments à afficher, dans l'ordre de l'écran. */
    fun getRelevantCategories(): List<MainNutrientEnum> = listOf(
        MainNutrientEnum.BASE, MainNutrientEnum.MACRO, MainNutrientEnum.MIN, MainNutrientEnum.VITAM,
        MainNutrientEnum.LIPID, MainNutrientEnum.AMA, MainNutrientEnum.ANA, MainNutrientEnum.OTHER
    )

    fun getCategoryDisplayName(category: MainNutrientEnum): String =
        cles(category)?.let { (nom, _) -> translate(nom) } ?: category.label

    fun getCategoryDescription(category: MainNutrientEnum): String =
        cles(category)?.let { (_, description) -> translate(description) }.orEmpty()

    /** Clés de traduction du nom et de la description ; null pour une catégorie jamais affichée. */
    private fun cles(category: MainNutrientEnum): Pair<String, String>? = when (category) {
        MainNutrientEnum.BASE -> NutrientCategory.BASE_NAME to NutrientCategory.BASE_DESC
        MainNutrientEnum.MACRO -> NutrientCategory.MACRO_NAME to NutrientCategory.MACRO_DESC
        MainNutrientEnum.MIN -> NutrientCategory.MIN_NAME to NutrientCategory.MIN_DESC
        MainNutrientEnum.VITAM -> NutrientCategory.VITAM_NAME to NutrientCategory.VITAM_DESC
        MainNutrientEnum.LIPID -> NutrientCategory.LIPID_NAME to NutrientCategory.LIPID_DESC
        MainNutrientEnum.AMA -> NutrientCategory.AMA_NAME to NutrientCategory.AMA_DESC
        MainNutrientEnum.ANA -> NutrientCategory.ANA_NAME to NutrientCategory.ANA_DESC
        MainNutrientEnum.OTHER -> NutrientCategory.OTHER_NAME to NutrientCategory.OTHER_DESC
        MainNutrientEnum.ENERGIE -> NutrientCategory.ENERGIE_NAME to NutrientCategory.ENERGIE_DESC
        else -> null
    }
}
