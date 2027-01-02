package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Export.RichTextContent
import fr.vetbrain.vetnutri_mp.Export.TextBlock
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Éditeur de texte mis en forme : le bloc sur lequel agit la barre d'outils. */
@OptIn(ExperimentalTestApi::class)
class RichTextEditorTest {
    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    /** Le paragraphe ajouté est choisi : la barre de mise en forme agit sur lui, pas sur le bloc précédent. */
    @Test
    fun leParagrapheAjouteEstChoisi() = runDesktopComposeUiTest(900, 700) {
        var contenu by mutableStateOf(RichTextContent(listOf(TextBlock.Paragraph("a", text = "Avant"))))
        setContent { RichTextEditor(contenu, onContentChange = { contenu = it }) }
        onNodeWithContentDescription("Paragraphe").performClick()
        onNodeWithContentDescription("Gras").performClick()
        waitForIdle()
        assertEquals(listOf(false, true), contenu.blocks.map { (it as TextBlock.Paragraph).formatting.isBold })
    }
}
