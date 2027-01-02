package fr.vetbrain.vetnutri_mp.Utils

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals

/** Évaluations d'équations sur plusieurs fils à la fois, comme pour l'analyse d'un troupeau : rien n'est partagé. */
class ExpressionEvaluatorConcurrenceTest {

    private class Cas(val equation: String, val poids: Double, val attendu: Double)

    @Test
    fun evaluationsSimultanees_chacuneSonResultat() {
        val cas = (1..8).map { i ->
            val poids = 5.0 * i
            val metabolique = poids.pow(0.75)
            if (i % 2 == 0) Cas("130*BW^0.75", poids, 130 * metabolique)
            else Cas("(70*BW^0.75)+BW*2", poids, 70 * metabolique + poids * 2)
        }
        val fils = Executors.newFixedThreadPool(cas.size)
        try {
            val erreurs = fils.invokeAll(cas.map { c ->
                Callable {
                    (1..3000).count {
                        val obtenu = ExpressionEvaluator.evaluer(c.equation, mapOf("BW" to c.poids)) ?: Double.NaN
                        // Faux aussi pour un NaN
                        !(abs(obtenu - c.attendu) <= 1e-9)
                    }
                }
            }).sumOf { it.get() }
            assertEquals(0, erreurs, "évaluations fausses ou nulles sous concurrence")
        } finally {
            fils.shutdown()
        }
    }
}
