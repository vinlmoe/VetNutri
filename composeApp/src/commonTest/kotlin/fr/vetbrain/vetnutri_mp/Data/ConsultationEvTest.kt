package fr.vetbrain.vetnutri_mp.Data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Poids des calculs d'une consultation. */
class ConsultationEvTest {

    @Test
    fun poidsDesCalculs_idealSinonActuel() {
        assertNull(ConsultationEv(weight = null, idealWeight = null).effectiveWeight)
        assertEquals(12.5, ConsultationEv(weight = 12.5, idealWeight = null).effectiveWeight)
        assertEquals(12.0, ConsultationEv(weight = 15.0, idealWeight = 12.0).effectiveWeight)
    }

    @Test
    fun poidsDesCalculs_suitLesModifications() {
        val c = ConsultationEv(weight = 10.0, idealWeight = null)
        repeat(2) { assertEquals(10.0, c.effectiveWeight, "lecture ${it + 1}") }
        c.weight = 20.0
        assertEquals(20.0, c.effectiveWeight)
        c.idealWeight = 8.0
        assertEquals(8.0, c.effectiveWeight)
    }
}
