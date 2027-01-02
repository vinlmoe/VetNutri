package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PlagesGraphiquesTest {

    /** KoalaPlot lève une exception quand un axe finit où il commence. */
    @Test
    fun `aucun axe n est vide`() {
        val valeurs = listOf(listOf(0f), listOf(0f, 0f), listOf(5f), listOf(0.001f), listOf(-3f), listOf(12f, 80f))
        valeurs.forEach {
            listOf(plageNuage(it), plageNuage(it, 100f), plageNuageElargie(it), plagePoids(it), plageBarres(it))
                .forEach { plage -> assertTrue(plage.endInclusive > plage.start, "$it : $plage") }
        }
        assertTrue(arrondirPlage(3f..3f).etendue > 0f)
    }

    @Test
    fun `les points d un nuage gardent une marge et le plafond coupe les valeurs extremes`() {
        assertEquals(9.5f..42f, plageNuage(listOf(10f, 40f)))
        assertEquals(9.5f..115f, plageNuage(listOf(10f, 300f), plafond = 100f))
        assertEquals(0f..1f, plageNuage(listOf(0f, 0f)))
    }

    @Test
    fun `des points confondus gardent un axe autour d eux`() {
        val plage = plageNuageElargie(listOf(20f, 20f))
        assertTrue(plage.start < 20f && plage.endInclusive > 20f)
    }

    @Test
    fun `le zoom se resserre autour du centre et se deplace`() {
        val plage = 0f..100f
        assertEquals(plage, ZoomNuage().plageX(plage))
        assertEquals(25f..75f, ZoomNuage(echelle = 2f).plageX(plage))
        assertEquals(35f..85f, ZoomNuage(echelle = 2f, decalageX = 10f).plageX(plage))
        assertEquals(20f..70f, ZoomNuage(echelle = 2f, decalageY = -5f).plageY(plage))
        assertEquals(5f, ZoomNuage(echelle = 4f).zoome(4f).echelle)
        assertEquals(0.5f, ZoomNuage(echelle = 1f).zoome(0.1f).echelle)
    }
}
