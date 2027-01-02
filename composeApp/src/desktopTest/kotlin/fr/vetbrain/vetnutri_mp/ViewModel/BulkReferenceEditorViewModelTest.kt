package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers

/** Tableau de plusieurs référentiels : une valeur corrigée garde l'unité et l'expression de son seuil. */
class BulkReferenceEditorViewModelTest {
    @AfterTest
    fun fin() = AppDispatchers.resetDispatchers()

    @Test
    fun valeurCorrigee_gardeSonUnite_etLaVirguleEstLue() {
        val direct = Dispatchers.Unconfined
        AppDispatchers.setDispatchers(io = direct, default = direct, main = direct)
        val reference = ReferenceEv(uuid = "ref", nom = "Adulte").apply {
            definirNutriment(800.0, NutrientMacro.CAL, Reflevel.MIN, UnitReqEnum.PERKCAL, BiblioRef(), UnitEnum.BUmg)
        }
        val viewModel = BulkReferenceEditorViewModel(
            faux { methode, _ -> reference.takeIf { methode == "getReferenceEvById" } }
        )
        viewModel.loadReferences(listOf("ref"))
        viewModel.updateCell("ref", NutrientMacro.CAL, "812,5")
        var ferme = false
        viewModel.saveAll { ferme = true }

        assertTrue(ferme, viewModel.error.value)
        val seuil = reference.obtenirNutrimentRef(NutrientMacro.CAL, Reflevel.MIN)
        assertEquals(
            Triple(812.5, UnitEnum.BUmg, UnitReqEnum.PERKCAL), seuil?.let { Triple(it.quantite, it.unite, it.uniteReq) }
        )
    }
}
