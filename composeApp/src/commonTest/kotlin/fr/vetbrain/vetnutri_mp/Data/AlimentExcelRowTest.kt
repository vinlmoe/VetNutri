package fr.vetbrain.vetnutri_mp.Data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ligne d'un classeur d'aliments : énergie par espèce et références, écrites en texte puis relues. */
class AlimentExcelRowTest {

    private val energies = mapOf("CHIEN" to 340.0, "CHAT" to 330.0)

    @Test
    fun energies_ecritesEspeceParEspece() {
        assertEquals("", AlimentExcelRow.encodeEnergieParEspece(emptyMap()))
        assertEquals("CHIEN:340.0", AlimentExcelRow.encodeEnergieParEspece(mapOf("CHIEN" to 340.0)))
        assertEquals("CHIEN:340.0;CHAT:330.0", AlimentExcelRow.encodeEnergieParEspece(energies))
    }

    @Test
    fun energies_relues_lesEntreesIllisiblesIgnorees() {
        val cas = listOf<Pair<String?, Map<String, Double>>>(
            null to emptyMap(),
            "   " to emptyMap(),
            "CHIEN:340" to mapOf("CHIEN" to 340.0),
            "CHIEN:340;CHAT:330" to energies,
            " CHIEN : 340 ; CHAT : 330 " to energies,
            "CHIEN:340,5" to mapOf("CHIEN" to 340.5),
            "CHIEN:340;CHAT" to mapOf("CHIEN" to 340.0),
            "CHIEN:abc;CHAT:330" to mapOf("CHAT" to 330.0)
        )
        for ((texte, attendu) in cas) {
            assertEquals(attendu, AlimentExcelRow.decodeEnergieParEspece(texte), "« $texte »")
        }
    }

    @Test
    fun energies_allerRetour() {
        val origine = energies + ("FURET" to 300.0)
        assertEquals(
            origine, AlimentExcelRow.decodeEnergieParEspece(AlimentExcelRow.encodeEnergieParEspece(origine))
        )
    }

    @Test
    fun aliment_gardeSesEnergiesParEspece() {
        val aliment = AlimentEv(nom = "Croquettes", energieParEspece = energies)
        val ligne = AlimentExcelRow.fromAlimentEv(aliment)
        assertEquals(energies, ligne.energieParEspece)
        assertEquals(energies, AlimentExcelRow.toAlimentEv(ligne).energieParEspece)
        assertTrue(AlimentExcelRow.fromAlimentEv(AlimentEv(nom = "Sans énergie")).energieParEspece.isEmpty())
    }

    @Test
    fun references_texteAbsentOuIllisible_aucuneReference() {
        assertNull(AlimentExcelRow.encodeBiblioRefs(emptyList()))
        for (texte in listOf(null, "   ", "not valid json", "Référence sans année")) {
            assertEquals(emptyList(), AlimentExcelRow.decodeBiblioRefs(texte), "« $texte »")
        }
    }

    @Test
    fun references_texteLibreAvecUneAnnee_accepte() {
        val reference = AlimentExcelRow.decodeBiblioRefs("Product Book scientifique (2026)").single()
        assertEquals("Product Book scientifique", reference.firstAuthor)
        assertEquals(2026, reference.year)
    }

    private val dupont = BiblioRef(
        uuid = "biblio-1", firstAuthor = "Dupont", year = 2020, completeRef = "Dupont et al., 2020",
        comments = "Etude importante", bibtex = "@article{dupont2020}", consistent = 1
    )
    private val martin = BiblioRef(
        uuid = "biblio-2", firstAuthor = "Martin", year = 2021, completeRef = "Martin J., Nutrition canine, 2021"
    )

    /** Guillemets, points-virgules et retours à la ligne casseraient un format à séparateurs. */
    private val dupontAuTexteLibre = dupont.copy(
        firstAuthor = "Dupont; Martin",
        completeRef = "Dupont et al., \"Etude complète\", 2020",
        comments = "Commentaire avec\nretour à la ligne et \"guillemets\"",
        bibtex = "@article{dupont2020, note=\"a;b\"}"
    )

    @Test
    fun references_allerRetour() {
        for (origine in listOf(listOf(dupont), listOf(dupontAuTexteLibre, martin))) {
            assertEquals(origine, AlimentExcelRow.decodeBiblioRefs(AlimentExcelRow.encodeBiblioRefs(origine)))
        }
    }

    @Test
    fun aliment_gardeSesReferences() {
        val references = listOf(dupont.copy(comments = "", bibtex = ""), martin)
        val aliment = AlimentEv(nom = "Croquettes", biblioRefs = references)
        val restaure = AlimentExcelRow.toAlimentEv(AlimentExcelRow.fromAlimentEv(aliment))
        assertEquals(references, restaure.biblioRefs)
        assertNull(AlimentExcelRow.fromAlimentEv(AlimentEv(nom = "Sans biblio")).biblioRefsJson)
    }
}
