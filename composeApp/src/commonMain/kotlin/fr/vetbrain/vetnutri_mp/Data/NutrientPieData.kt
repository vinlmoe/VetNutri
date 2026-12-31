package fr.vetbrain.vetnutri_mp.Data

/** Part d'un graphique en secteurs. [colorValue] : valeur ARGB (Color, classe inline, gêne les data class). */
data class NutrientPieData(
    val name: String,
    val value: Double,
    val colorValue: Long,
    val percentage: Double
)
