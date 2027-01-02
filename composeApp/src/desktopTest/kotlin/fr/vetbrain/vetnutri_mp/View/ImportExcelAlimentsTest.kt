package fr.vetbrain.vetnutri_mp.View

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Service.ExcelFoodService
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

/** Import CSV des aliments : rien n'est écrit avant « Confirmer l'import », puis une seule fois. */
@OptIn(ExperimentalTestApi::class)
class ImportExcelAlimentsTest {
    private val base = BaseDeTest()
    private val depots = RoomRepositories(base.db)
    private val depot = depots.foodRepository
    private val service = ExcelFoodService(depot, depots.biblioRefRepository)

    // Sans UUID : un second enregistrement créerait des doublons
    private val csv = "Nom;PROTEINE (g);VITA (UI);RETINOL (µg)\nPoulet;12 %;26,5;40,5\nRiz;7;;"

    private fun nombreAliments() = runBlocking { depot.getAllFoodIds().size }

    @AfterTest
    fun fermer() = base.close()

    @Test
    fun annulerNEcritRienEtConfirmerEcritUneSeuleFois() = runDesktopComposeUiTest(width = 1000, height = 1400) {
        val importer = "auto.view.excelimportexportcomponents.importer_depuis_csv"
        val confirmer = "auto.view.excelimportexportcomponents.confirmer_l_import"
        setContent { ExcelImportExportSection(excelFoodService = service, choisirFichierCsv = { csv }) }
        fun ouvrirApercu() {
            onNodeWithText(translate(importer)).performClick()
            onNodeWithText(translate("commun.continuer")).performClick()
            attendreTexte("Rien n'est encore enregistré", extrait = true)
        }

        ouvrirApercu()
        onNodeWithText("nouveaux : 2, déjà dans la base : 0", substring = true).assertExists()
        onNodeWithText("« 12 % » n'est pas un nombre", substring = true).assertExists()
        assertEquals(0, nombreAliments())
        onNodeWithText(translate("general.cancel")).performClick()
        waitForIdle()
        assertEquals(0, nombreAliments())

        ouvrirApercu()
        onNodeWithText(translate(confirmer)).performClick()
        attendreTexte("Import réussi", extrait = true)
        assertEquals(2, nombreAliments())

        val poulet = runBlocking {
            depot.getFoodsByUuids(depot.getAllFoodIds().toList()).values.single { it.nom == "Poulet" }
        }
        assertEquals(
            mapOf("VITA" to 26.5, "RETINOL" to 40.5),
            poulet.valMap.entries.associate { it.key.label to it.value.value }
        )
    }
}
