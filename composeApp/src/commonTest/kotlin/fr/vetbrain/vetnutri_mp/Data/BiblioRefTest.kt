package fr.vetbrain.vetnutri_mp.Data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Publication : texte affiché, renvoi par identifiant, fiche vide et copie. */
class BiblioRefTest {

    @Test
    fun texteAffiche_auteurEtAnnee() {
        assertEquals("Martin, 2020", BiblioRef(firstAuthor = "Martin", year = 2020).toString())
        assertEquals(", 1800", BiblioRef(uuid = "fixed-uuid").toString())
    }

    @Test
    fun renvoiParIdentifiant_nonCoherentEtSansAuteur() {
        val renvoi = BiblioRef("my-uuid")
        assertEquals("my-uuid", renvoi.uuid)
        assertEquals(0, renvoi.consistent)
        assertEquals("", renvoi.firstAuthor)
    }

    @Test
    fun ficheVide_sansAuteur() {
        assertEquals("", BiblioRef.EMPTY.firstAuthor)
    }

    @Test
    fun egalite_surTousLesChampsIdentifiantCompris() {
        val reference = BiblioRef(uuid = "x", firstAuthor = "A", year = 2000, consistent = 1)
        assertEquals(BiblioRef(uuid = "x", firstAuthor = "A", year = 2000, consistent = 1), reference)
        assertNotEquals(BiblioRef(uuid = "y", firstAuthor = "A", year = 2000, consistent = 1), reference)
    }

    @Test
    fun copie_autresChampsInchanges() {
        val copie = BiblioRef(uuid = "u", firstAuthor = "Dupont", year = 2010, consistent = 1).copy(year = 2023)
        assertEquals("Dupont", copie.firstAuthor)
        assertEquals(2023, copie.year)
        assertEquals(1, copie.consistent)
    }
}
