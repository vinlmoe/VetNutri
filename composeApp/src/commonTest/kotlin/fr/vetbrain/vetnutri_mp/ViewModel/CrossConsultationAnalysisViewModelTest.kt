package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.View.ApportExpression
import fr.vetbrain.vetnutri_mp.View.baseDExpression
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.RationSummary
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Comparaison de rations de plusieurs consultations : énergie totale, statistiques et expression des apports. */
class CrossConsultationAnalysisViewModelTest {

    private val tolerance = 0.001

    private fun ration(actuelle: Boolean, proteines: Double) = RationSummary(
        rationId = "r$proteines", name = "R", actual = actuelle, quantity = 100.0,
        energyTotalKcal = 400.0, energyDensity = 4.0, beeKcal = null,
        animalWeightKg = 10.0, animalMetabolicWeightKg = 5.6, proteins = proteines,
        nutrientValues = mapOf("PROTEINE" to proteines),
        ratioValues = emptyMap(), ingredients = emptyList(), animalName = "A",
        consultationDate = "", referenceLabel = null, speciesLabel = ""
    )

    @Test
    fun statistiquesDescriptives_ecarteLesValeursNonRenseignees() {
        val s = assertNotNull(statistiquesDescriptives("PROTEINE", listOf(10.0, 0.0, 20.0, 30.0)))
        assertEquals(20.0, s.mean, tolerance)
        assertEquals(20.0, s.median, tolerance)
        assertEquals(10.0, s.min, tolerance)
        assertEquals(30.0, s.max, tolerance)
        assertEquals(3, s.count)
        assertNull(statistiquesDescriptives("X", listOf(0.0)))
    }

    @Test
    fun comparerStatistiques_ecartRelatifDesMoyennes() {
        val comparaison = comparerStatistiques(
            listOf(ration(true, 40.0), ration(true, 60.0)),
            listOf(ration(false, 75.0))
        ).single()
        assertEquals(50.0, assertNotNull(comparaison.actual).mean, tolerance)
        assertEquals(75.0, assertNotNull(comparaison.proposed).mean, tolerance)
        assertEquals(50.0, assertNotNull(comparaison.ecartPourcent), tolerance)
        val sansProposition = comparerStatistiques(listOf(ration(true, 40.0)), emptyList()).single()
        assertNull(sansProposition.ecartPourcent)
    }

    /** La densité moyenne d'une ration est en kcal/g, et non pour 100 g : aucune division par 100. */
    @Test
    fun energieTotale_densiteParGrammeFoisLaQuantite() {
        assertEquals(1000.0, energyTotalKcalFromDensity(4.0, 250.0), tolerance)
        assertEquals(0.0, energyTotalKcalFromDensity(4.0, 0.0), tolerance)

        val lignes = List(2) { AlimentRation(quantite = 100.0, weight = 1.0, densiteEnergetique = 4.0) }
        val ration = Ration(alimentMutableList = lignes.toMutableList())
        val energie = energyTotalKcalFromDensity(ration.getDensiteEnergetiqueMoyenne(), ration.getQuantiteTotale())
        assertEquals(800.0, energie, tolerance)
    }

    /** Besoin, poids ou quantité inconnus : la ration n'est pas tracée, au lieu de l'être à zéro. */
    @Test
    fun expressionSansDiviseur_nEstPasZero() {
        val r = ration(true, 40.0)
        fun verifier(attendu: Double, expression: ApportExpression, ration: RationSummary = r) =
            assertEquals(attendu, assertNotNull(baseDExpression(ration, expression)), tolerance, "$expression")
        assertNull(baseDExpression(r, ApportExpression.PER_MCAL_REF))
        verifier(1.2, ApportExpression.PER_MCAL_REF, r.copy(beeKcal = 1200.0))
        verifier(0.4, ApportExpression.PER_MCAL_RATION)
        verifier(1.0, ApportExpression.PER_100G_RATION)
        verifier(5.6, ApportExpression.PER_KG_METAB)
        assertNull(baseDExpression(r.copy(animalWeightKg = 0.0), ApportExpression.PER_KG_ANIMAL))
        verifier(1.0, ApportExpression.ABSOLU)
    }
}
