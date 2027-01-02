package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals

/** Nombres affichés et arrondis à un pas de pesée. */
class NumberUtilsTest {

    /** (1,38 − 1) × 100 vaut 37,999… en binaire : une troncature afficherait « 1.37 ». */
    @Test
    fun nombreCourt_arronditEtOmetLesZerosFinaux() {
        val cas = listOf(
            Triple(42.7, 0, "43"), Triple(1666.46, 0, "1666"), Triple(-3.0, 0, "-3"), Triple(0.0, 0, "0"),
            Triple(1.38, 2, "1.38"), Triple(3.4 / 0.5, 1, "6.8"), Triple(2.3, 1, "2.3"), Triple(3.1, 1, "3.1"),
            Triple(-1.5, 1, "-1.5"), Triple(-0.001, 2, "0"), Triple(3.14, 2, "3.14"), Triple(5.0, 2, "5"),
            Triple(1.5, 2, "1.5"),
            Triple(Double.NaN, 2, ""), Triple(0.0001, 4, "0.0001"),
            // Une moitié monte, et s'éloigne de zéro
            Triple(12.25, 1, "12.3"), Triple(-12.25, 1, "-12.3")
        )
        for ((valeur, decimales, attendu) in cas) {
            assertEquals(attendu, nombreCourt(valeur, decimales), "$valeur à $decimales décimales")
        }
    }

    @Test
    fun arrondirA_uneMoitieMonte() {
        assertEquals(listOf(12.3, 12.4, 12.0), listOf(12.25, 12.35, 12.04).map { arrondirA(it, 1) })
    }

    @Test
    fun arrondirAuPas_pasDecimal_sansErreurBinaire() {
        // round(0.34 / 0.1) × 0.1 vaudrait 0.30000000000000004
        assertEquals(0.3, NumberUtils.arrondirAuPas(0.34, 0.1))
        assertEquals(0.9, NumberUtils.arrondirAuPas(0.92, 0.3))
        assertEquals(1.7, NumberUtils.arrondirAuPas(1.68, 0.1))
        assertEquals(12.5, NumberUtils.arrondirAuPas(12.6, 2.5))
        assertEquals(125.0, NumberUtils.arrondirAuPas(123.0, 5.0))
        assertEquals(0.0, NumberUtils.arrondirAuPas(0.04, 0.1))
    }

    @Test
    fun arrondirAuPasSuperieur_multipleSuperieurOuEgal() {
        assertEquals(0.3, NumberUtils.arrondirAuPasSuperieur(0.21, 0.1))
        // Déjà multiple (à l'erreur binaire près) : inchangé
        assertEquals(0.3, NumberUtils.arrondirAuPasSuperieur(0.1 * 3, 0.1))
        assertEquals(7.5, NumberUtils.arrondirAuPasSuperieur(6.0, 2.5))
        assertEquals(1000.0, NumberUtils.arrondirAuPasSuperieur(1000.0, 25.0))
    }
}
