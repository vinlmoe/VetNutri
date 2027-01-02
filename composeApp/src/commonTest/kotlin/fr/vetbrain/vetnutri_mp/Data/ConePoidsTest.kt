package fr.vetbrain.vetnutri_mp.Data

import kotlin.test.Test
import kotlin.test.assertEquals

/** Durée du cône de poids tracé autour d'un objectif. */
class ConePoidsTest {
    private fun verifier(semaines: Double, poids: Double, fin: Pair<Double, Double>) {
        assertEquals(semaines, fin.first, 1e-9)
        assertEquals(poids, fin.second, 1e-9)
    }

    @Test
    fun `la perte s arrete a l objectif`() {
        verifier(10.0, 32.0, finDuCone(40.0, 32.0, -0.02))
        verifier(40.0, 32.0, finDuCone(40.0, 32.0, -0.005))
    }

    @Test
    fun `un objectif plus lourd en fait une prise de poids`() = verifier(20.0, 24.0, finDuCone(20.0, 24.0, -0.01))

    @Test
    fun `sans objectif ou deja atteint le cone dure six mois`() {
        verifier(26.0, 40 * 0.48, finDuCone(40.0, null, -0.02))
        verifier(26.0, 40 * 0.48, finDuCone(40.0, 40.0, -0.02))
        verifier(26.0, 40.0, finDuCone(40.0, 32.0, 0.0))
    }
}
