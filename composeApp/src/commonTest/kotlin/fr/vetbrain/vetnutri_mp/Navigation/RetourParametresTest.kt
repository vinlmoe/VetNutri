package fr.vetbrain.vetnutri_mp.Navigation

import kotlin.test.Test
import kotlin.test.assertEquals

/** Écran rendu par le bouton Retour des paramètres. */
class RetourParametresTest {

    @Test
    fun sousEcransDeParametres_gardentLEcranDOrigine() {
        val nav = AppNavController()
        nav.navigate(Screen.Detail)
        nav.ouvrirParametres()
        assertEquals(Screen.Settings, nav.screen)
        nav.navigate(Screen.SpeciesPreferences)
        nav.navigate(Screen.Settings)
        nav.ouvrirParametres()
        assertEquals(Screen.Detail, nav.retourParametres)
    }
}
