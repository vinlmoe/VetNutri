package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals

/** Nombres des graphiques : graduations sans bruit de calcul et décimales fixes. */
class GraphFormattingUtilsTest {

    @Test
    fun phosphorusTicksDoNotDisplayFloatRoundingNoise() {
        val range = 0.4f..1.3f
        val ticks = (8..11).map { it * 0.1f }
        assertEquals(
            listOf("0.8", "0.9", "1", "1.1"),
            ticks.map { GraphFormattingUtils.formatAxisTick(it, range) }
        )
        assertEquals("0.9", GraphFormattingUtils.formatAxisTick(0.9000004f, range))
    }

    @Test
    fun smallRangesKeepDistinctDecimalTicks() {
        val range = 0.001f..0.002f
        assertEquals("0.0012", GraphFormattingUtils.formatAxisTick(0.0012000001f, range))
        assertEquals("0.0013", GraphFormattingUtils.formatAxisTick(0.0013000001f, range))
    }

    @Test
    fun pannedAxesHandleNegativeValuesAndZero() {
        val range = -1f..1f
        assertEquals("-0.9", GraphFormattingUtils.formatAxisTick(-0.90000004f, range))
        assertEquals("0", GraphFormattingUtils.formatAxisTick(-0.00000004f, range))
        assertEquals("0", GraphFormattingUtils.formatAxisTick(0f, range))
    }

    /** (6,8 − 6) × 100 vaut 79,999… en binaire : une troncature afficherait « 6.79 ». */
    @Test
    fun formatDecimal_partieDecimaleSansTroncatureBinaire() {
        val cas = listOf(
            Triple(3.4 / 0.5, 2, "6.80"), Triple(1.1 / 0.8, 2, "1.38"), Triple(19.0 / 1.5, 2, "12.67"),
            Triple(2.3, 1, "2.3"), Triple(0.05, 2, "0.05"), Triple(-1.5, 1, "-1.5"), Triple(-0.5, 1, "-0.5"),
            Triple(-0.001, 1, "0.0"), Triple(1666.5, 0, "1667")
        )
        for ((valeur, decimales, attendu) in cas) {
            val texte = GraphFormattingUtils.formatDecimal(valeur, decimales)
            assertEquals(attendu, texte, "$valeur à $decimales décimales")
        }
    }
}
