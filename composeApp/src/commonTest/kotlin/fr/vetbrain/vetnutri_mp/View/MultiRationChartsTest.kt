package fr.vetbrain.vetnutri_mp.View

import androidx.compose.ui.graphics.Color
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ScenarioExploration
import fr.vetbrain.vetnutri_mp.Data.StatutScenario
import fr.vetbrain.vetnutri_mp.Data.apportCourbeExploration
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Courbes de l'exploration de plusieurs rations. */
class MultiRationChartsTest {
    private val reference = ReferenceEv().apply {
        definirNutriment(50.0, NutrientMain.PROTEINE, Reflevel.MIN, UnitReqEnum.PERKCAL, BiblioRef())
    }
    private val viande = AlimentEv(uuid = "viande", nom = "Viande")
    private val riz = AlimentEv(uuid = "riz", nom = "Riz")

    private fun scenario(k: Double, statut: StatutScenario, vararg doses: Pair<AlimentEv, Double>) =
        ScenarioExploration(
            id = "$k", combinaison = 1, reference = reference, poids = 16.0, k = k, besoinStandard = 800.0,
            besoinTotal = 800.0 * k, poidsMetabolique = 8.0,
            ration = Ration(alimentMutableList = doses.map { (aliment, dose) ->
                AlimentRation(aliment = aliment, quantite = dose)
            }.toMutableList()),
            roles = emptyList(), energie = null, statut = statut
        )

    @Test
    fun `une dose par aliment et par scenario et une coupure sans solution`() {
        val conforme = StatutScenario.entries.first {
            it != StatutScenario.NON_CALCULABLE && it != StatutScenario.CIBLE_ABSENTE
        }
        val series = seriesDesDoses(
            listOf(
                scenario(1.0, conforme, viande to 80.0, riz to 100.0),
                scenario(2.0, StatutScenario.NON_CALCULABLE, viande to 80.0, riz to 0.0),
                scenario(3.0, conforme, viande to 90.0)
            )
        )
        assertEquals(listOf("Viande", "Riz"), series.map { it.nom })
        assertEquals(listOf(80.0, null, 90.0), series[0].valeurs)
        assertEquals(listOf(100.0, null, 0.0), series[1].valeurs)
    }

    @Test
    fun `l apport precede les seuls seuils connus du referentiel`() {
        val scenarios = listOf(scenario(1.0, StatutScenario.entries.first(), viande to 80.0))
        val series = seriesDuNutriment(scenarios, NutrientMain.PROTEINE, Color.Black)
        assertEquals(2, series.size)
        assertFalse(series[0].pointilles)
        assertEquals(scenarios.map { apportCourbeExploration(it, NutrientMain.PROTEINE) }, series[0].valeurs)
        assertTrue(series[1].pointilles)
        assertEquals(40.0, series[1].valeurs.single()!!, 1e-9)
    }
}
