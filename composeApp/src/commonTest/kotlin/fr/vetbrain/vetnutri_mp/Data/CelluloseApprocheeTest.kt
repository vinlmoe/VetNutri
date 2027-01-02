package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

/**
 * Cellulose absente d'un aliment : approchée par la fibre totale (équation complémentaire des données initiales), dans
 * l'énergie (DEcom chien) comme dans l'ENA calculée, sans compter la fibre deux fois. Scripts identiques à
 * vetnutri_export_init.json.
 */
class CelluloseApprocheeTest {

    private val decom = "(5.7*PROTEINE + 9.4*LIPIDE + 4.1*(ENA + CELLULOSE)) * " +
        "(91.2 - (1.43*CELLULOSE*100/(100 - HUMIDITE)))/100 - 1.04*PROTEINE"

    private fun complementaire(nutriment: NutrientMain, script: String) = Equation(
        equationScript = script, specie = Espece.CH, kind = EquationKind.COMPLEMENTARY_NUTRIENT, nutrient = nutriment
    )

    /** Apports de la ration d'un seul aliment complet, analysée avec les équations du chien. */
    private suspend fun apports(grammes: Double, vararg teneurs: Pair<NutrientMain, Double>): (NutrientMain) -> Double {
        val equations = listOf(
            complementaire(NutrientMain.CELLULOSE, "FIBRETOT"),
            complementaire(NutrientMain.ENA, "100-PROTEINE-HUMIDITE-CELLULOSE-CENDRE-LIPIDE")
        )
        val depot = InMemoryEquationRepository()
        equations.forEach { depot.saveEquation(it) }
        val reference = ReferenceEv(espece = Espece.CHIEN).apply {
            equationDEcom = Equation(equationScript = decom)
            equationsNut = equations.toMutableList()
        }
        val ration = ration(AlimentEv(typeAliment = FoodKind.COMPLET).avecTeneurs(*teneurs) to grammes)
        val valeurs = analyserValeursNutritionnellesRationAvecEquations(ration, depot, reference)
        return { valeurs.getValue(it.label).valeur }
    }

    private fun energieDecom(p: Double, l: Double, ena: Double, cell: Double, h: Double) =
        (5.7 * p + 9.4 * l + 4.1 * (ena + cell)) * (91.2 - 1.43 * cell * 100 / (100 - h)) / 100 - 1.04 * p

    /** 200 g de lait pour chiot : ENA connue, fibre totale 0,5 %, cellulose non renseignée. */
    @Test
    fun laitChiot_fibreTotaleSeule_entreDansLEnergie() = runTest {
        val apport = apports(
            200.0,
            NutrientMain.HUMIDITE to 3.0, NutrientMain.PROTEINE to 33.0, NutrientMain.LIPIDE to 39.0,
            NutrientMain.ENA to 19.5, NutrientMain.CENDRE to 6.0, NutrientMain.FIBRETOT to 0.5
        )
        // 541,66 kcal/100 g, et non 544,48 avec une cellulose nulle
        assertEquals(2 * energieDecom(33.0, 39.0, 19.5, 0.5, 3.0), apport(NutrientMain.ENERGIE), 0.01)
        assertEquals(1083.3, apport(NutrientMain.ENERGIE), 0.1)
        assertEquals(1.0, apport(NutrientMain.CELLULOSE), 0.01)
    }

    /** Ni ENA ni cellulose : ENA = 100 − 25 − 8 − 10 − 7 − 15 = 35, fibre comptée une seule fois. */
    @Test
    fun enaCalculee_retireLaCelluloseApprochee() = runTest {
        val apport = apports(
            100.0,
            NutrientMain.HUMIDITE to 8.0, NutrientMain.PROTEINE to 25.0, NutrientMain.LIPIDE to 15.0,
            NutrientMain.CENDRE to 7.0, NutrientMain.FIBRETOT to 10.0
        )
        assertEquals(35.0, apport(NutrientMain.ENA), 0.01)
        assertEquals(10.0, apport(NutrientMain.CELLULOSE), 0.01)
        assertEquals(energieDecom(25.0, 15.0, 35.0, 10.0, 8.0), apport(NutrientMain.ENERGIE), 0.01)
    }

    @Test
    fun celluloseRenseignee_resteUtilisee() = runTest {
        val apport = apports(
            100.0,
            NutrientMain.HUMIDITE to 8.0, NutrientMain.PROTEINE to 25.0, NutrientMain.LIPIDE to 15.0,
            NutrientMain.CENDRE to 7.0, NutrientMain.CELLULOSE to 3.0, NutrientMain.FIBRETOT to 10.0
        )
        assertEquals(3.0, apport(NutrientMain.CELLULOSE), 0.01)
        assertEquals(42.0, apport(NutrientMain.ENA), 0.01)
        assertEquals(energieDecom(25.0, 15.0, 42.0, 3.0, 8.0), apport(NutrientMain.ENERGIE), 0.01)
    }
}
