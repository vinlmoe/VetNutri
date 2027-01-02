package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals

/** Textes de nombres : décimales fixes, exposants, poids métabolique et quantités. */
class TextUtilsTest {

    @Test
    fun formatDecimal_nombreDeDecimalesFixe() {
        val cas = listOf(
            Triple(3.14159, 2, "3.14"), Triple(10.0, 0, "10"), Triple(3.6, 0, "4"), Triple(-5.5, 1, "-5.5"),
            Triple(0.0, 2, "0.00"), Triple(Double.NaN, 2, "NaN"), Triple(Double.POSITIVE_INFINITY, 2, "Infinity")
        )
        for ((valeur, decimales, attendu) in cas) {
            assertEquals(attendu, TextUtils.formatDecimal(valeur, decimales), "$valeur à $decimales décimales")
        }
        assertEquals("1.23", TextUtils.formatDecimal(1.234), "deux décimales par défaut")
    }

    @Test
    fun toSuperscript_chiffresEtSeparateurSeulement() {
        val cas = mapOf(
            "0123456789" to "⁰¹²³⁴⁵⁶⁷⁸⁹", "0.75" to "⁰·⁷⁵", "0,75" to "⁰·⁷⁵", "abc" to "abc", "2x" to "²x", "" to ""
        )
        for ((texte, attendu) in cas) assertEquals(attendu, TextUtils.toSuperscript(texte), "« $texte »")
    }

    /** Sans exposant lisible, celui du poids métabolique usuel : 0,75. */
    @Test
    fun exposantDuPoidsMetabolique_luDansLEquation() {
        val cas = mapOf(
            "BW ^ 0.75" to "0.75", "BW^0.67" to "0.67", "bw ^ 1" to "1", "130 * BEE" to "0.75", "" to "0.75",
            null to "0.75"
        )
        for ((equation, attendu) in cas) {
            assertEquals(attendu, TextUtils.extrairePuissanceEquationBW(equation), "« $equation »")
        }
        assertEquals("5.62 kg⁰·⁶⁷", TextUtils.formatKgAvecPuissanceDynamique(5.62, "BW^0.67", 2))
        assertEquals("5.62 kg⁰·⁷⁵", TextUtils.formatKgAvecPuissanceDynamique(5.62, null, 2))
    }

    @Test
    fun formatQuantite_retireLeBruitSansPerdreLesPetitesQuantites() {
        assertEquals("104.6", TextUtils.formatQuantite(104.60000000000001))
        assertEquals("250", TextUtils.formatQuantite(250.0))
        assertEquals("1.25", TextUtils.formatQuantite(1.25))
        assertEquals("0.04", TextUtils.formatQuantite(0.04))
        assertEquals("0.0045", TextUtils.formatQuantite(0.0045))
        assertEquals("0", TextUtils.formatQuantite(0.0))
    }
}
