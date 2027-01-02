package fr.vetbrain.vetnutri_mp.Data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Teneur en un nutriment : alias de l'unité et égalité. */
class NutrientQuantityTest {

    @Test
    fun unite_etEgalite() {
        val teneur = NutrientQuantity(5.0, "g")
        assertEquals("g", teneur.unit)
        assertEquals(NutrientQuantity(5.0, "g"), teneur)
        assertNotEquals(NutrientQuantity(6.0, "g"), teneur)
    }
}
