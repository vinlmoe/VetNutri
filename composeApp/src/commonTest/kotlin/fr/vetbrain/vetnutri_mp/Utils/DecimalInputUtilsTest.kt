package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Nombre décimal en cours de saisie : texte affiché dans le champ, puis valeur lue. */
class DecimalInputUtilsTest {

    /** Une seule virgule, chiffres seuls : une seconde virgule est ignorée, les chiffres qui la suivent sont gardés. */
    @Test
    fun texteDuChamp_chiffresEtUneSeuleVirgule() {
        val cas = mapOf(
            "" to "", "123" to "123", "1.5" to "1,5", "1,5" to "1,5", "1.2.3" to "1,23", "abc" to "",
            "12abc34" to "1234", ".5" to "0,5", ",5" to "0,5"
        )
        for ((saisie, attendu) in cas) assertEquals(attendu, normalizeDecimalInput(saisie), "« $saisie »")
    }

    @Test
    fun valeurLue_strictementPositive() {
        val cas = mapOf("1.5" to 1.5, "1,5" to 1.5, "999.99" to 999.99, "0.001" to 0.001)
        for ((saisie, attendu) in cas) assertEquals(attendu, parsePositiveDecimal(saisie), "« $saisie »")
        for (saisie in listOf("0", "0.0", "-1", "abc", "")) assertNull(parsePositiveDecimal(saisie), "« $saisie »")
    }
}
