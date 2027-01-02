package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Adresses à ouvrir dans le texte d'une référence : DOI, adresse web, ou fiche BibTeX à défaut. */
class LiensReferenceTest {

    /** Passages cliquables de [texte] et leur adresse. */
    private fun liens(texte: String) =
        LiensReference.liens(texte).map { texte.substring(it.debut, it.fin) to it.adresse }

    @Test
    fun unDoiOuvreSaPage_quelleQueSoitSonEcriture() {
        // Import par DOI, puis références saisies à la main du catalogue
        val textes = mapOf(
            "10.1111/j.1365-2621.1981.tb14523.x" to
                "Journal of Food Science, 46(1), 32. DOI: 10.1111/j.1365-2621.1981.tb14523.x",
            "10.1002/9781118785669.ch18" to "ISBN : 978-1-118-78566-9. DOI : 10.1002/9781118785669.ch18 ",
            "10.1016/S0140-6736(05)12345-6" to "Lancet (doi:10.1016/S0140-6736(05)12345-6)."
        )
        for ((doi, texte) in textes) assertEquals(listOf(doi to "https://doi.org/$doi"), liens(texte))
        assertEquals(
            "https://doi.org/10.1002/(SICI)1097-0010(1999)79:1%3C1::AID-JSFA1%3E3.0.CO;2-X",
            LiensReference.adresse("10.1002/(SICI)1097-0010(1999)79:1<1::AID-JSFA1>3.0.CO;2-X")
        )
    }

    @Test
    fun uneAdressePublique_sansLaPonctuationDeLaPhrase() {
        val doi = "https://doi.org/10.1093/jn/132.6.1771S"
        val editeur = "https://www.sciencedirect.com/science/article/pii/S002231662215217X"
        val zeyner = "Pages 1771S-1773S,\n$doi.\n($editeur)\nKeywords: horse"
        assertEquals(listOf(doi, editeur), liens(zeyner).map { it.second })
        assertEquals(
            listOf("www.fao.org/4/x6932e" to "https://www.fao.org/4/x6932e"),
            liens("FAO, www.fao.org/4/x6932e, consulté en 2026")
        )
        val dejaCodee = "https://irp.cdn-website.com/a/Plan%2Bde%2Btravail.jpg"
        assertEquals(dejaCodee, LiensReference.adresse("consulté le 28/09/2026 : $dejaCodee"))
    }

    @Test
    fun rienAOuvrir() {
        val textes = listOf(
            "", "NRC2006", "Product Book scientifique 2026.pdf", "version 210.1234/5", "10.12/3", "10.1234/", "http://",
            "www.", "javascript:alert(1)", "file:///etc/passwd"
        )
        for (texte in textes) assertEquals(emptyList(), liens(texte), texte)
    }

    @Test
    fun aDefautDuTexte_laFicheBibtex() {
        val doi = "10.1111/j.1939-1676.2006.tb00709.x"
        val bibtex = "@article{freeman,\n doi = {$doi},\n url = {https://exemple.test/a\\_b}}"
        assertEquals("https://doi.org/$doi", LiensReference.adresse("Freeman 2006", bibtex))
        assertEquals("https://exemple.test/a_b", LiensReference.adresse("", "url = {https://exemple.test/a\\_b}}"))
        assertEquals("https://texte.test", LiensReference.adresse("Voir https://texte.test", bibtex))
        assertNull(LiensReference.adresse("NRC2006", ""))
    }
}
