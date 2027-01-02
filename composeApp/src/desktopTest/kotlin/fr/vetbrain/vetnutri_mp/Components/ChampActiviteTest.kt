package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Data.avecBesoinsCalcules
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.View.AnalNut.BandeauBesoinsNonCalcules
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Activité d'un animal, demandée par les équations du référentiel. */
@OptIn(ExperimentalTestApi::class)
class ChampActiviteTest {
    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    /** Le bandeau nomme l'activité qui manque, et disparaît dès qu'elle est choisie. */
    @Test
    fun activiteChoisie_leBesoinEstCalcule() = runDesktopComposeUiTest(700, 700) {
        val calcium = Equation(
            uuid = "eq", equationScript = "0.04 * BW + ACT", kind = EquationKind.NEED, nutrient = NutrientMacro.CAL
        )
        val reference = ReferenceEv(uuid = "ref", nom = "Cheval").apply { equationsNut = mutableListOf(calcium) }
        var activite by mutableStateOf<Double?>(null)
        setContent {
            Column {
                ChampActivite("Activité du cheval", activite, onChange = { activite = it })
                val variables = listOfNotNull(activite?.let { SupplementalvariableP(VariableKind.Activity, it) })
                val calculee = reference.avecBesoinsCalcules(500.0, 105.7, 16000.0, variables)
                BandeauBesoinsNonCalcules(listOf(calculee), Ration())
            }
        }
        val manque = "Besoins non calculés : Calcium. À renseigner : Activité du cheval."
        onNodeWithText(manque, substring = true).assertIsDisplayed()
        onNodeWithText("À choisir").performClick()
        onNodeWithText("Travail modéré").performClick()
        waitForIdle()
        assertEquals(2.0, activite)
        onNodeWithText(manque, substring = true).assertDoesNotExist()

        // Un choix fait par erreur se retire
        onNodeWithText("Travail modéré").performClick()
        onNodeWithText("À choisir").performClick()
        waitForIdle()
        assertNull(activite)
        onNodeWithText(manque, substring = true).assertIsDisplayed()
    }
}
