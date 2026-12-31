package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.log10

/** Écriture des valeurs et des graduations des graphiques ; « N/A » pour une valeur qui n'est pas un nombre. */
object GraphFormattingUtils {

    private const val NON_DISPONIBLE = "N/A"

    /** Graduation d'un axe, sans les erreurs binaires des Float : assez précise pour rester distincte après un zoom. */
    fun formatAxisTick(value: Float, range: ClosedFloatingPointRange<Float>): String {
        if (!value.isFinite()) return NON_DISPONIBLE
        val etendue = abs(range.endInclusive.toDouble() - range.start.toDouble())
        val decimales =
            if (etendue > 0.0 && etendue.isFinite()) ceil(-log10(etendue / 10.0)).toInt().coerceIn(0, 9) else 2
        return nombreCourt(value.toDouble(), decimales)
    }

    /** Valeur avec d'autant plus de décimales qu'elle est petite : aucune à partir de 10, quatre sous 0,01. */
    fun formatSmartDecimal(value: Double): String {
        val absolue = abs(value)
        return when {
            absolue == 0.0 -> "0"
            absolue < 0.01 -> formatDecimal(value, 4)
            absolue < 0.1 -> formatDecimal(value, 3)
            absolue < 1.0 -> formatDecimal(value, 2)
            absolue < 10.0 -> formatDecimal(value, 1)
            else -> formatDecimal(value, 0)
        }
    }

    /** [value] avec exactement [decimals] décimales. */
    fun formatDecimal(value: Double, decimals: Int): String =
        if (value.isFinite()) TextUtils.formatDecimal(value, decimals) else NON_DISPONIBLE

    fun formatPercentage(value: Double): String = pourcent(formatSmartDecimal(value))

    /** Densité énergétique, en kcal pour 100 g. */
    fun formatEnergyDensity(value: Double): String = "${formatSmartDecimal(value)} kcal/100 g"

    fun formatNutrientPer1000Kcal(value: Double): String = "${formatSmartDecimal(value)} g/1000 kcal"

    /** Poids, en kg. */
    fun formatWeight(value: Double): String = "${nombreLisible(value)} kg"
}
