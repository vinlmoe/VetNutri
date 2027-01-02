package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Filtre à plusieurs valeurs, incluses ou exclues, choisies dans une fenêtre. */
@OptIn(ExperimentalTestApi::class)
class MultiSelectDropdownFieldTest {
    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    /** Un appui inclut, le suivant exclut ; rien n'est transmis avant la validation, et l'exclusion se lit ensuite. */
    @Test
    fun uneExclusionSeLitDansLeChamp() = runDesktopComposeUiTest(900, 700) {
        var choix by mutableStateOf(emptySet<String>() to emptySet<String>())
        setContent {
            MultiSelectDropdownField(
                label = "Espèces",
                inclus = choix.first,
                exclus = choix.second,
                options = listOf("Chien", "Chat"),
                onChoix = { inclus, exclus -> choix = inclus to exclus },
                valueToString = { it }
            )
        }
        onNodeWithText("Espèces", substring = true).performClick()
        onNodeWithText("Chat").performClick()
        onNodeWithText("Chat").performClick()
        waitForIdle()
        assertEquals(emptySet<String>() to emptySet(), choix)
        onNodeWithContentDescription("Valider").performClick()
        waitForIdle()
        assertEquals(emptySet<String>() to setOf("Chat"), choix)
        onNodeWithText("− Chat").assertIsDisplayed()
    }
}
