package fr.vetbrain.vetnutri_mp.View

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.ViewModel.NewReferenceEvViewModel
import java.lang.reflect.Proxy
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Seuils d'un nutriment dans leur dialogue : la valeur et son unité restent ensemble, la virgule est acceptée. */
@OptIn(ExperimentalTestApi::class)
class NewReferenceEvNutrientDialogTest {
    @BeforeTest fun francais() = LocalizationManager.initialize("fr")

    private val depot = Proxy.newProxyInstance(
        javaClass.classLoader, arrayOf(ReferenceEvRepositoryInterface::class.java)
    ) { _, _, _ -> null } as ReferenceEvRepositoryInterface

    @Test
    fun uniteGardee_virguleAcceptee_saisieIllisibleRefusee() = runDesktopComposeUiTest(1000, 800) {
        val viewModel = NewReferenceEvViewModel(depot)
        val reference = ReferenceEv(uuid = "ref", nom = "Adulte").apply {
            definirNutriment(800.0, NutrientMacro.CAL, Reflevel.MIN, UnitReqEnum.PERKCAL, BiblioRef(), UnitEnum.BUmg)
        }
        setContent { NutrientEditDialog(NutrientMacro.CAL, reference, emptyList(), viewModel) {} }

        onNodeWithText("800.0").performTextReplacement("beaucoup")
        onNodeWithText("Enregistrer").assertIsNotEnabled()
        onNodeWithText("beaucoup").performTextReplacement("812,5")
        onNodeWithText("Enregistrer").performClick()

        val seuil = viewModel.currentReference.value.obtenirNutrimentRef(NutrientMacro.CAL, Reflevel.MIN)
        assertEquals(
            Triple(812.5, UnitEnum.BUmg, UnitReqEnum.PERKCAL), seuil?.let { Triple(it.quantite, it.unite, it.uniteReq) }
        )
    }
}
