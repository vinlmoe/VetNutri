package fr.vetbrain.vetnutri_mp.Enumer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Nutriments de base : catégorie, code et étiquette de chacun. */
class NutrientMainTest {

    @Test
    fun categorieEtEtiquetteDeChaqueNutriment() {
        for (nutriment in NutrientMain.entries) {
            assertEquals(MainNutrientEnum.BASE, nutriment.getMNE(), nutriment.name)
            assertTrue(nutriment.label.isNotBlank(), nutriment.name)
        }
    }

    @Test
    fun codes_uniques() {
        val codes = NutrientMain.entries.map { it.coef }
        assertEquals(codes.size, codes.toSet().size)
    }
}
