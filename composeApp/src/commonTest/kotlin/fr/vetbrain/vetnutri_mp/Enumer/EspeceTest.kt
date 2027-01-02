package fr.vetbrain.vetnutri_mp.Enumer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Espèce lue d'un texte ou d'une fiche, espèces proposées et traitement d'un code inconnu. */
class EspeceTest {

    @Test
    fun texteReconnu_parEtiquetteNomOuNumero() {
        val cas = mapOf(
            "DOG" to Espece.CHIEN,
            "  DOG  " to Espece.CHIEN,
            "0" to Espece.CHIEN,
            "cat" to Espece.CHAT,
            "[\"CAT\"]" to Espece.CHAT,
            "1" to Espece.CHAT,
            "LAPIN" to Espece.LAPIN
        )
        for ((texte, espece) in cas) assertEquals(espece, Espece.getFromString(texte), "« $texte »")
        for (texte in listOf("", "UNKNOWN_ANIMAL_XYZ", "99", "-1", "INCONNUE")) {
            assertNull(Espece.getFromString(texte), "« $texte »")
        }
    }

    @Test
    fun codeDUneFiche_inconnuNEstJamaisUnChien() {
        assertEquals(Espece.CHIEN, Espece.depuisCode(null))
        assertEquals(Espece.CHIEN, Espece.depuisCode(""))
        assertEquals(Espece.CHAT, Espece.depuisCode("CHAT"))
        assertEquals(Espece.CHAT, Espece.depuisCode("CAT"))
        for (code in listOf("LAMA", "99", "INCONNUE", "-1")) {
            assertEquals(Espece.INCONNUE, Espece.depuisCode(code), code)
        }
    }

    @Test
    fun codesInconnus_seulementCeuxQuAucuneEspeceNePorte() {
        assertEquals(listOf("LAMA", "99"), Espece.codesInconnus(listOf("0", "LAMA", "CHAT", "", "99")))
    }

    @Test
    fun memeEspece_jamaisVraiPourLEspeceInconnue() {
        assertTrue(Espece.LAPIN.memeEspece(Espece.LAPIN))
        assertFalse(Espece.LAPIN.memeEspece(Espece.CHIEN))
        assertFalse(Espece.LAPIN.memeEspece(null))
        assertFalse(Espece.INCONNUE.memeEspece(Espece.INCONNUE))
    }

    @Test
    fun especesProposees_niToutesNiInconnue() {
        assertEquals(Espece.entries - Espece.INCONNUE, Espece.connues)
        val proposees = Espece.entries - Espece.INCONNUE - Espece.CH
        assertEquals(proposees.toSet(), Espece.valuesExcept().toSet())
        assertEquals(proposees.size, Espece.valuesExcept().size)
        val sans = Espece.valuesExcept(Espece.CHIEN, Espece.CHAT)
        assertTrue(sans.none { it == Espece.CHIEN || it == Espece.CHAT || it == Espece.INCONNUE })
        assertTrue(Espece.LAPIN in sans)
        assertTrue(Espece.CHAT in Espece.valuesExcept(Espece.CHIEN))
    }

    @Test
    fun statut_chienEtChatPrisEnChargeChevalEtLapinEnTest() {
        val parStatut = Espece.entries.groupBy { it.statut }
        assertEquals(listOf(Espece.CH, Espece.INCONNUE), parStatut[null])
        assertEquals(listOf(Espece.CHIEN, Espece.CHAT), parStatut[StatutEspece.PRISE_EN_CHARGE])
        assertEquals(setOf(Espece.CHEVAL, Espece.LAPIN), parStatut[StatutEspece.EN_TEST]?.toSet())
        assertEquals(Espece.valuesExcept().toSet(), Espece.parStatut.toSet())
        assertEquals(Espece.parStatut.map { it.statut }.sortedBy { it?.ordinal }, Espece.parStatut.map { it.statut })
        assertEquals(listOf(Espece.CHIEN, Espece.CHAT), Espece.parStatut.take(2))
    }

    @Test
    fun etiquetteExacte() {
        assertEquals(Espece.CHIEN, Espece.getByLabel("DOG"))
        assertNull(Espece.getByLabel("UNKNOWN"))
        assertNull(Espece.getByLabel(Espece.INCONNUE.label))
    }
}
