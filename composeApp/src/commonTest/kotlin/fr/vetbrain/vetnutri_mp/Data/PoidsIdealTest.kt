package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Poids idéal déduit du poids et de la note d'état corporel. */
class PoidsIdealTest {

    @Test
    fun chienEtChatDixPourCentParPoint() {
        assertEquals(26.67, CalculMetabolique.estimerPoidsIdeal(32.0, 7, Espece.CHIEN), 0.01)
        assertEquals(5.0, CalculMetabolique.estimerPoidsIdeal(6.0, 7, Espece.CHAT), 1e-9)
        assertEquals(26.67, CalculMetabolique.estimerPoidsIdeal(32.0, 7, null), 0.01)
    }

    @Test
    fun chevalSeizeAVingtKilosParPoint() {
        // NRC 2007 : 16 à 20 kg par point pour un cheval de 500 kg
        for (nec in listOf(6, 7, 8, 9)) {
            val points = nec - 5
            val perte = 500.0 - CalculMetabolique.estimerPoidsIdeal(500.0, nec, Espece.CHEVAL)
            assertTrue(perte in 16.0 * points..20.0 * points, "NEC $nec : $perte kg")
        }
        assertEquals(462.96, CalculMetabolique.estimerPoidsIdeal(500.0, 7, Espece.CHEVAL), 0.01)
    }

    @Test
    fun chevalMaigreEtNecIdeale() {
        assertEquals(500.0, CalculMetabolique.estimerPoidsIdeal(480.0, 4, Espece.CHEVAL), 1e-9)
        assertEquals(500.0, CalculMetabolique.estimerPoidsIdeal(500.0, 5, Espece.CHEVAL), 1e-9)
    }
}
