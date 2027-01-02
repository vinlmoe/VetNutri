package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Part de l'énergie imposée aux aliments complets, dans les deux méthodes d'ajustement. */
class CompleteFoodEnergyShareTest {

    private val reference = ReferenceEv()

    private fun food(kind: FoodKind, quantity: Double) = AlimentRation(
        aliment = aliment(kind.name, NutrientMain.ENERGIE to 400.0).copy(typeAliment = kind), quantite = quantity
    )

    private suspend fun adjust(
        lp: Boolean,
        foods: List<AlimentRation>,
        percentage: Double?,
        locked: Set<String> = emptySet()
    ): RationAdjustmentResult {
        val ration = Ration(alimentMutableList = foods.toMutableList())
        val data = foods.map {
            AlimentAdjustmentData(it, selectedNutrient = "ENERGIE", isLocked = it.uuid in locked)
        }
        return if (lp) {
            val result =
                adjustRationByConstraints(ration, data, reference, 1000.0, 1000.0, null, null, null, percentage)
            RationAdjustmentResult(result.success, result.message, result.adjustedAliments)
        } else {
            calculerAjustement(ration, data, reference, 1000.0, 1000.0, null, null, null, percentage)
        }
    }

    private suspend fun AlimentRation.energie() = getEnergie(reference, null)

    @Test
    fun fixedShare_isRespectedByBothMethods_includingZeroAndHundredAndFractionalQuantities() = runTest {
        for (lp in listOf(false, true)) {
            for (percentage in listOf(0.0, 33.3, 50.0, 100.0)) {
                val result = adjust(lp, listOf(food(FoodKind.COMPLET, 250.0), food(FoodKind.MEN, 0.0)), percentage)
                assertTrue(result.success, "lp=$lp percentage=$percentage: ${result.message}")
                val (complete, other) = result.adjustedAliments!!.map { it.energie() }
                assertEquals(percentage * 10.0, complete, 0.001, "lp=$lp percentage=$percentage")
                assertEquals(1000.0, complete + other, 0.001, "lp=$lp percentage=$percentage")
            }
        }
    }

    @Test
    fun lockedCompleteFood_isIncludedInTheFixedShare() = runTest {
        for (lp in listOf(false, true)) {
            val locked = food(FoodKind.COMPLET, 40.0)
            val foods = listOf(locked, food(FoodKind.COMPLET, 250.0), food(FoodKind.MEN, 0.0))
            val result = adjust(lp, foods, 50.0, setOf(locked.uuid))
            assertTrue(result.success, result.message)
            val adjusted = result.adjustedAliments!!
            assertEquals(40.0, adjusted.first().quantite)
            assertEquals(500.0, adjusted[0].energie() + adjusted[1].energie(), 0.001, "lp=$lp")
        }
    }

    @Test
    fun impossibleShare_returnsFailure() = runTest {
        for (lp in listOf(false, true)) {
            val locked = food(FoodKind.COMPLET, 150.0)
            assertFalse(adjust(lp, listOf(locked, food(FoodKind.MEN, 0.0)), 50.0, setOf(locked.uuid)).success)
            assertFalse(adjust(lp, listOf(food(FoodKind.COMPLET, 250.0)), 50.0).success)
            assertFalse(adjust(lp, listOf(food(FoodKind.MEN, 250.0)), 50.0).success)
        }
    }

    @Test
    fun invalidPercentage_returnsFailure() = runTest {
        for (lp in listOf(false, true)) {
            for (percentage in listOf(-1.0, 101.0, Double.NaN, Double.POSITIVE_INFINITY)) {
                val foods = listOf(food(FoodKind.COMPLET, 250.0), food(FoodKind.MEN, 0.0))
                assertFalse(adjust(lp, foods, percentage).success, "lp=$lp percentage=$percentage")
            }
        }
    }

    @Test
    fun emptyPercentage_keepsCompleteFoodAvailableForAllEnergy() = runTest {
        for (lp in listOf(false, true)) {
            val result = adjust(lp, listOf(food(FoodKind.COMPLET, 250.0)), null)
            assertTrue(result.success, result.message)
            assertEquals(1000.0, result.adjustedAliments!!.single().energie(), 0.001, "lp=$lp")
        }
    }
}
