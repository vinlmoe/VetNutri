package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals

/** Base d'origine d'un aliment : code enregistré et nom affiché. */
class DataBMappingTest {

    @Test
    fun vetFood2026_isAvailableWithExpectedDisplayName() {
        assertEquals(DataB.VETFOOD_2026, DataB.fromCode("VF2026"))
        assertEquals("VetFood 2026", DataB.getDisplayName("VF2026"))
        assertEquals("VetFood 2026", DataB.getAllMappings()["VF2026"])
    }

    @Test
    fun feedipediaPorteSonNom() {
        assertEquals(DataB.FEEDIPEDIA, DataB.fromCode("FEEDIPEDIA"))
        assertEquals("Feedipedia", DataB.getDisplayName("FEEDIPEDIA"))
    }
}
