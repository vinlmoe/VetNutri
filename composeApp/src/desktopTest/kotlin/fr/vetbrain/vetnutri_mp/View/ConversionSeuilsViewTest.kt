package fr.vetbrain.vetnutri_mp.View

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.SaisieConversion
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Fenêtre de conversion des seuils d'un référentiel : aperçu, choix de l'unité, saisie manquante. */
@OptIn(ExperimentalTestApi::class)
class ConversionSeuilsViewTest {
    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    private fun reference(espece: Espece) = ReferenceEv(uuid = "ref", nom = "Adulte", espece = espece).apply {
        equationBW = Equation(uuid = "mw", equationScript = "BW^0.75")
        equationBEE = Equation(uuid = "bee", equationScript = "130*BW^0.75")
        definirNutriment(52.1, NutrientMain.PROTEINE, Reflevel.MIN, UnitReqEnum.PERKCAL, BiblioRef())
        definirNutriment(1.0, NutrientMacro.CAL, Reflevel.MIN, UnitReqEnum.PERKCAL, BiblioRef())
        definirNutriment(3.0, NutrientMacro.PHOS, Reflevel.MIN, UnitReqEnum.PERKG, BiblioRef())
    }

    /** Chien : poids et densité proposés, unité la plus fréquente choisie ; l'aperçu est ce qui sera écrit. */
    @Test
    fun chien_apercuPuisConversion() = runDesktopComposeUiTest(900, 1200) {
        var recue: SaisieConversion? = null
        setContent { DialogueConversionSeuils(reference(Espece.CHIEN), { recue = it }, {}) }
        onNodeWithText("Cet adulte mange 731 kcal par jour, soit 183 g de matière sèche (1,83 % de son poids).")
            .assertExists()
        onNodeWithText("52,1 → 208,4 g").assertExists()
        onNodeWithText("ne sont justes que pour un adulte", substring = true).assertDoesNotExist()
        onNodeWithText("Réécrire les seuils").performClick()
        assertEquals(SaisieConversion(UnitReqEnum.PERKGDM, setOf(UnitReqEnum.PERKCAL), 10.0, 4000.0), recue)

        onNodeWithText("par kg poids métabolique").performScrollTo().performClick()
        onNodeWithText("par kg poids vif (1)").performScrollTo().performClick()
        onNodeWithText("ne sont justes que pour un adulte de 10 kg", substring = true).assertExists()
    }

    /** Espèce sans densité publiée : rien n'est supposé à la place de l'utilisateur. */
    @Test
    fun especeSansValeurProposee_saisieDemandee() = runDesktopComposeUiTest(900, 1200) {
        setContent { DialogueConversionSeuils(reference(Espece.PRIMATE), {}, {}) }
        onNodeWithText("Indiquez le poids de l'adulte.").assertExists()
        onNodeWithText("Réécrire les seuils").assertIsNotEnabled()
        onNodeWithText("Poids de l'adulte (kg)").performTextInput("5")
        onNodeWithText("Indiquez l'énergie de l'aliment, en kcal par kg de matière sèche.").assertExists()
        onNodeWithText("Énergie de l'aliment (kcal/kg de matière sèche)").performTextInput("3500")
        onNodeWithText("Réécrire les seuils").assertIsEnabled()
    }
}
