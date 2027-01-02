package fr.vetbrain.vetnutri_mp.Navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class OuvertureAlimentTest {
    /** Un même éditeur servait à deux créations de suite : le second aliment remplaçait le premier. */
    @Test
    fun deuxNouveauxAlimentsDeSuite_ontChacunLeurEditeur() {
        val nav = AppNavController()
        nav.ouvrirAliment(null)
        val premiere = nav.ouvertureAliment
        // Paramètres ouvert pendant la saisie : au retour, l'éditeur est le même
        nav.ouvrirParametres()
        nav.navigate(nav.retourParametres)
        assertEquals(Screen.FoodEdit, nav.screen)
        assertEquals(premiere, nav.ouvertureAliment)

        nav.navigate(Screen.FoodList)
        nav.ouvrirAliment(null)
        assertNotEquals(premiere, nav.ouvertureAliment)
    }
}
