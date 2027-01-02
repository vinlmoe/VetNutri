package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Calcul d'une expression et variables qu'elle utilise. */
class ExpressionEvaluatorTest {

    @Test
    fun evaluer_avecOuSansVariable() {
        assertEquals(5.0, ExpressionEvaluator.evaluer("2 + 3", emptyMap()))
        assertEquals(20.0, ExpressionEvaluator.evaluer("BW * 2", mapOf("BW" to 10.0)))
        assertNull(ExpressionEvaluator.evaluer("BW + * 2", mapOf("BW" to 5.0)), "expression mal formée")
    }

    @Test
    fun extraireVariables_chacuneUneFois() {
        val variables = ExpressionEvaluator.extraireVariables("BW + BEE * MW")
        assertEquals(setOf("BW", "BEE", "MW"), variables.toSet())
        assertEquals(3, variables.size)
        assertTrue(ExpressionEvaluator.extraireVariables("2 + 3 * 4").isEmpty())
    }
}
