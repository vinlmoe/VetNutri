package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin

/** Préférences d'une espèce tant que l'utilisateur ne les a pas changées. */
object DefaultPreferencesConfig {

    /** Version du format des préférences enregistrées. */
    const val DEFAULT_VERSION = 1

    /** Coefficients des nutriments cochés d'office, par nom de [MainNutrientEnum] ; une catégorie vide y figure. */
    val NUTRIMENTS: Map<String, List<Int>> =
        mapOf<MainNutrientEnum, List<Nutrient>>(
            MainNutrientEnum.BASE to listOf(
                NutrientMain.HUMIDITE, NutrientMain.PROTEINE, NutrientMain.LIPIDE, NutrientMain.ENA,
                NutrientMain.CELLULOSE, NutrientMain.CENDRE
            ),
            MainNutrientEnum.MACRO to listOf(
                NutrientMacro.CAL, NutrientMacro.PHOS, NutrientMacro.MG, NutrientMacro.NA
            ),
            MainNutrientEnum.MIN to emptyList(),
            MainNutrientEnum.VITAM to listOf(
                NutrientVitam.VITA, NutrientVitam.VITD, NutrientVitam.VITE, NutrientVitam.VITB1,
                NutrientVitam.VITB8, NutrientVitam.VITB9, NutrientVitam.VITB12
            ),
            MainNutrientEnum.LIPID to listOf(
                NutrientLipid.AG205, NutrientLipid.AG226, NutrientLipid.CHOL, NutrientLipid.O3,
                NutrientLipid.O6, NutrientLipid.EPADHA
            ),
            MainNutrientEnum.AMA to AAEnum.entries,
            MainNutrientEnum.ANA to listOf(
                NutrientAnalysis.PCa, NutrientAnalysis.NaK, NutrientAnalysis.o6o3, NutrientAnalysis.ZnCu
            ),
            MainNutrientEnum.OTHER to emptyList(),
            MainNutrientEnum.INDICAT to emptyList(),
            MainNutrientEnum.INGREDIENT to emptyList(),
            MainNutrientEnum.ENERGIE to emptyList()
        ).entries.associate { (categorie, nutriments) -> categorie.name to nutriments.map(Nutrient::coef) }

    /** Unité des besoins et nutriments cochés d'office pour [espece]. */
    fun getDefaultPreferencesForSpecies(espece: Espece): PreferencesEspece =
        when (espece) {
            // Amidon et matière sèche de fourrage : les seuils des référentiels livrés
            Espece.CHEVAL -> preferences(
                espece, TypeExpressionBesoin.PAR_KG,
                NutrientMain.AMIDON, NutrientAnalysis.PartFourrage, NutrientAnalysis.MSFourrage
            )
            // Amidon, fibres et lignine : ce qui compte d'abord pour un lapin
            Espece.LAPIN -> preferences(
                espece, TypeExpressionBesoin.PAR_KG_MS,
                NutrientMain.AMIDON, NutrientMain.NDF, NutrientMain.ADF, NutrientMain.ADL, NutrientAnalysis.PartFourrage
            )
            Espece.HERBIVORE ->
                preferences(espece, TypeExpressionBesoin.PAR_KCAL, NutrientAnalysis.PartFourrage)
            else -> preferences(espece, TypeExpressionBesoin.PAR_KCAL)
        }

    /** Préférences communes, plus les [supplements] propres à l'espèce, rangés dans leur catégorie. */
    private fun preferences(
        espece: Espece,
        expression: TypeExpressionBesoin,
        vararg supplements: Nutrient
    ): PreferencesEspece {
        val ajouts = supplements.groupBy({ it.getMNE().name }, { it.coef })
        return PreferencesEspece(
            espece = espece.name,
            typeExpressionBesoinId = expression.id,
            nutrimentsSelectionnes = NUTRIMENTS.mapValues { (categorie, coefs) -> coefs + ajouts[categorie].orEmpty() }
        )
    }
}
