package fr.vetbrain.vetnutri_mp.Utils

import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals

/** Besoin énergétique d'office : 130 kcal par kg de poids métabolique. */
class EquationEvaluatorTest {

    @Test
    fun calculerBesoinEnergetiqueBase_10kg_returns730() {
        assertEquals(730.9, EquationEvaluator.calculerBesoinEnergetiqueBase(10.0), 1.0)
    }

    @Test
    fun calculerBesoinEnergetiqueBase_suitLePoidsMetabolique() {
        assertEquals(130.0 * 25.0.pow(0.75), EquationEvaluator.calculerBesoinEnergetiqueBase(25.0), 1e-9)
    }
}
