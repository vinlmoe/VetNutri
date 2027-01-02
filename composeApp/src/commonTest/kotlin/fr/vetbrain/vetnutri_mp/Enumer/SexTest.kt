package fr.vetbrain.vetnutri_mp.Enumer

import kotlin.test.Test
import kotlin.test.assertEquals

/** Identifiants des sexes, enregistrés dans les fiches. */
class SexTest {

    @Test
    fun identifiants_uniques() {
        val ids = Sex.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }
}
