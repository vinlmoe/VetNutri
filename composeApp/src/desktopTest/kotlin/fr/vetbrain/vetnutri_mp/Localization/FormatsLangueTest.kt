package fr.vetbrain.vetnutri_mp.Localization

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Virgule décimale et ponctuation selon la langue de l'interface. */
class FormatsLangueTest {
    @AfterTest
    fun enFrancais() = LocalizationManager.initialize("fr")

    @Test
    fun leNombreEtLaPonctuationSuiventLaLangue() {
        LocalizationManager.initialize("fr")
        val nombres = listOf(30.5, 30.0, 4.25, 0.08, 4.199999999999999)
        assertEquals(listOf("30,5", "30", "4,25", "0,08", "4,2"), nombres.map { nombreLisible(it) })
        assertEquals("Poids :", "Poids" + deuxPoints())
        for (langue in listOf("en", "zh")) {
            LocalizationManager.initialize(langue)
            assertEquals(listOf("30.5", "30"), listOf(30.5, 30.0).map { nombreLisible(it) })
            assertEquals("Weight:", "Weight" + deuxPoints())
        }
    }
}
