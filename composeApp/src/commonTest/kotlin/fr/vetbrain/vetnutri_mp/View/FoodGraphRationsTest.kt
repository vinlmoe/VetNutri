package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationAggregator
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.aliment
import fr.vetbrain.vetnutri_mp.Data.ration
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.RationAnalysisScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Rations tracées avec les aliments : même énergie, mêmes unités, sommes pondérées. */
class FoodGraphRationsTest {

    private fun rationActuelle(id: String, proteines: Double, energie: Double, coefficient: Double) = ration(
        aliment(
            id, NutrientMain.PROTEINE to proteines, NutrientMain.ENERGIE to energie, NutrientMain.HUMIDITE to 50.0,
            NutrientVitam.VITE to 2.0
        ) to 100.0
    ).copy(uuid = id, actual = true, coef = coefficient)

    private suspend fun trace(ration: Ration, index: Int, somme: Boolean, matiereSeche: Boolean) =
        assertNotNull(rationFoodGraphData(ration, index, somme, ReferenceEv(), null, matiereSeche))

    @Test
    fun sumUsesWeightedIngredientsBeforeNormalizingAndKeepsEnergyPercentagesInDryMatter() = runTest {
        val sum = assertNotNull(
            RationAggregator.agregerRations(
                listOf(rationActuelle("a", 10.0, 200.0, 1.0), rationActuelle("b", 30.0, 300.0, 3.0)),
                RationAnalysisScope.GROUPE_ACTUELLES
            )
        )
        val reference = ReferenceEv()
        val perEnergy = trace(sum, 0, somme = true, matiereSeche = false)
        val dry = trace(sum, 0, somme = true, matiereSeche = true)
        assertEquals(275.0, perEnergy.densiteEnergetique, 0.0001)
        assertEquals(25.0 / 275.0 * 1000, perEnergy.proteinePer1000Kcal, 0.0001)
        assertEquals(550.0, dry.densiteEnergetique, 0.0001)
        assertEquals(50.0, dry.proteinePer1000Kcal, 0.0001)
        assertEquals(perEnergy.pourcentageProteines, dry.pourcentageProteines, 0.0001)
        assertEquals(4.0, dry.getNutrimentValue("vitamine_e", reference, null, true), 0.0001)
        assertEquals(2.0 / 275.0 * 1000, perEnergy.getNutrimentValue("vitamine_e", reference, null), 0.0001)
        assertEquals("Σ", perEnergy.graphLabel)
        assertEquals(true, perEnergy.rationActual)
    }

    @Test
    fun emptyRationsAreOmittedAndIndividualRationsHaveDistinctLabels() = runTest {
        assertNull(rationFoodGraphData(Ration(), 1, false, ReferenceEv(), null, false))
        val individual = trace(rationActuelle("a", 10.0, 200.0, 1.0), 1, somme = false, matiereSeche = false)
        assertEquals("R1", individual.graphLabel)
        assertEquals(50.0, individual.aliment.getNutrient(NutrientMain.HUMIDITE))
    }

    /** Un acide aminé est gardé en g pour 100 g de protéines ; les graphiques le montrent en g pour 1000 kcal. */
    @Test
    fun aminoAcidsFollowTheProteinContentOfEachFood() = runTest {
        val sansProteines = aliment(
            "", NutrientMain.ENERGIE to 200.0, NutrientMain.HUMIDITE to 50.0, AAEnum.LYSINE to 8.0
        )
        fun lysine(proteines: Double) = aliment(
            "p$proteines", NutrientMain.PROTEINE to proteines, NutrientMain.ENERGIE to 200.0,
            NutrientMain.HUMIDITE to 50.0, AAEnum.LYSINE to 8.0
        )
        fun analyse(a: AlimentEv) = AlimentAnalyseData(a, 1, 200.0, 0.0, 0.0, energyAsFed = 200.0)
        assertEquals(8.0, analyse(lysine(20.0)).getNutrimentValue("lysine", null, null), 1e-9)
        assertEquals(4.0, analyse(lysine(10.0)).getNutrimentValue("lysine", null, null), 1e-9)
        assertEquals(3.2, analyse(lysine(20.0)).getNutrimentValue("lysine", null, null, true), 1e-9)
        assertNull(analyse(lysine(20.0)).valeurNutriment(AAEnum.ARGININE, null, null, false))
        val inconnue = analyse(sansProteines).valeurNutriment(AAEnum.LYSINE, null, null, false)
        assertNull(inconnue, "Protéines inconnues : pas de 0")
        // Moitié-moitié : la moyenne des quantités, pas celle des parts de protéines
        val moitie = ration(lysine(20.0) to 100.0, lysine(10.0) to 100.0).copy(actual = true)
        val graphe = trace(moitie, 1, somme = false, matiereSeche = false)
        assertEquals(6.0, graphe.getNutrimentValue("lysine", null, null), 1e-9)
    }
}
