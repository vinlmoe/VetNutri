package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Export.HtmlDocumentBuilder.formatAlimentDisplayName
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Nom affiché d'un aliment, avec des noms réels (accents, apostrophes, tirets, ponctuation) : le moteur d'expressions
 * régulières de Kotlin/Native (iOS) refuse les classes `\p{L}` et `\p{N}` que la JVM accepte.
 */
class FormatAlimentDisplayNameTest {

    @Test
    fun nullAliment_returnsPlaceholder() {
        assertEquals("?", formatAlimentDisplayName(null))
    }

    @Test
    fun accentsApostrophesAndHyphens_areKeptAsIs() {
        val aliment = AlimentEv(
            brand = "Royal Canin",
            gamme = "Veterinary Diet",
            nom = "Pâtée à l'agneau - saveur bœuf"
        )
        assertEquals(
            "Royal Canin, Veterinary Diet, Pâtée à l'agneau - saveur bœuf",
            formatAlimentDisplayName(aliment)
        )
    }

    @Test
    fun parenthesesAndPunctuation_areKeptAsIs() {
        val aliment = AlimentEv(
            brand = null,
            gamme = null,
            nom = "Croquettes (chat stérilisé) - 3kg"
        )
        assertEquals("Croquettes (chat stérilisé) - 3kg", formatAlimentDisplayName(aliment))
    }

    @Test
    fun quotedAndBlankFields_areClearedOrTrimmed() {
        val aliment = AlimentEv(
            brand = "  \"Hill's\"  ",
            gamme = "   ",
            nom = "'Science Plan'"
        )
        assertEquals("Hill's, Science Plan", formatAlimentDisplayName(aliment))
    }

    @Test
    fun placeholderValues_areTreatedAsAbsent() {
        val aliment = AlimentEv(
            brand = "null",
            gamme = "N/A",
            nom = "Purina Pro Plan"
        )
        assertEquals("Purina Pro Plan", formatAlimentDisplayName(aliment))
    }

    @Test
    fun allPlaceholderOrBlankFields_fallsBackToPlaceholder() {
        val aliment = AlimentEv(brand = "none", gamme = "na", nom = "   ")
        assertEquals("?", formatAlimentDisplayName(aliment))
    }
}
