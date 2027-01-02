package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.MenuParametres
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.OngletParametres
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.SelecteurParametres
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Menu (écran large) et liste déroulante (écran étroit) des sections des paramètres. */
@OptIn(ExperimentalTestApi::class)
class NavigationParametresTest {
    private var choisi by mutableStateOf(OngletParametres.INTERFACE)

    @BeforeTest
    fun enFrancais() = LocalizationManager.initialize("fr")

    @Test
    fun menu_choisitUneSection_saufCelleQuiEstIndisponible() = runComposeUiTest {
        setContent { MenuParametres(choisi, OngletParametres.RECETTES, { choisi = it }) }
        onNodeWithText("Interface").assertIsSelected()
        onNodeWithText("Recettes").assertIsNotEnabled()
        onNodeWithText("Administration").performClick()
        onNodeWithText("Administration").assertIsSelected()
        assertEquals(OngletParametres.ADMINISTRATION, choisi)
    }

    @Test
    fun selecteur_montreToutesLesSections_puisSeReferme() = runComposeUiTest {
        setContent { Column { SelecteurParametres(choisi, OngletParametres.RECETTES, { choisi = it }) } }
        onNodeWithText("Interface").performClick()
        onNodeWithText("Recettes").assertIsNotEnabled()
        onNodeWithText("Compte et synchronisation").performClick()
        assertEquals(OngletParametres.SYNCHRONISATION, choisi)
        onAllNodesWithText("Administration").fetchSemanticsNodes().let { assertEquals(0, it.size) }
    }
}
