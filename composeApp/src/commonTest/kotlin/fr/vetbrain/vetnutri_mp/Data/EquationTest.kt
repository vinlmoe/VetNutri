package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Valeurs par défaut d'une équation. */
class EquationTest {

    @Test
    fun valeursParDefaut() {
        val equation = Equation(
            uuid = "eq-uuid", name = "TestEq", equationScript = "BW * 70", kind = EquationKind.ENERGYNEED
        )
        assertTrue(equation.consistent)
        assertEquals(Espece.CHIEN, equation.specie)
        assertEquals(1.0, equation.correctionFactor)
        assertFalse(equation.ratio)
        assertTrue(equation.variables.isEmpty())
    }
}
