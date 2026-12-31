package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain

/** Énergie d'un gramme d'un macronutriment (kcal) : Atwater, ou Atwater modifié pour un aliment industriel. */
internal class CoefficientEnergie(
    val nutriment: NutrientMain,
    private val menager: Double,
    private val industriel: Double
) {
    /** Énergie (kcal) de [menagers] et d'[industriels] grammes. */
    fun energie(menagers: Double, industriels: Double): Double = menagers * menager + industriels * industriel
}

/** Macronutriments dont vient l'énergie : l'ENA et non les glucides, comme les droites des nuages. */
internal val COEFFICIENTS_ENERGIE = listOf(
    CoefficientEnergie(NutrientMain.PROTEINE, menager = 4.0, industriel = 3.5),
    CoefficientEnergie(NutrientMain.LIPIDE, menager = 9.0, industriel = 8.5),
    CoefficientEnergie(NutrientMain.ENA, menager = 4.0, industriel = 3.5)
)

/** Énergie (kcal) que chaque macronutriment apporte à un aliment ou à une ration, et sa part. */
internal class OrigineEnergie(private val energies: Map<NutrientMain, Double>) {
    val total: Double = energies.values.sum()
    val pourcentageProteines: Double get() = pourcentage(NutrientMain.PROTEINE)
    val pourcentageLipides: Double get() = pourcentage(NutrientMain.LIPIDE)

    private fun pourcentage(nutriment: NutrientMain) =
        if (total > 0) energies.getValue(nutriment) / total * 100.0 else 0.0
}

/** Origine de l'énergie de ces lignes de ration, chaque aliment par les coefficients de son type. */
internal suspend fun List<AlimentRation>.origineEnergie(
    reference: ReferenceEv?,
    equations: EquationSource?
): OrigineEnergie {
    val (industriels, menagers) = partition { it.aliment?.typeAliment?.industriel == true }
    return OrigineEnergie(
        COEFFICIENTS_ENERGIE.associate { coefficient ->
            coefficient.nutriment to coefficient.energie(
                menagers.apportTotal(coefficient.nutriment, equations, reference),
                industriels.apportTotal(coefficient.nutriment, equations, reference)
            )
        }
    )
}
