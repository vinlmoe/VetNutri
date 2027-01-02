package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** Totaux d'une ration (quantité, teneurs, densité énergétique) et valeurs incomplètes. */
class RationAnalysisTest {

    @Test
    fun quantitesEtTeneurs_sommeesSelonLesGrammes() {
        val ration = ration(
            aliment("A", NutrientMain.PROTEINE to 20.0) to 100.0, aliment("B", NutrientMain.PROTEINE to 40.0) to 50.0
        )
        assertEquals(150.0, ration.getQuantiteTotale())
        assertEquals(40.0, ration.getNutrient(NutrientMain.PROTEINE)!!, 0.0001)
        assertNull(ration.getNutrient(NutrientMacro.CAL), "teneur absente de tous les aliments")
    }

    /** Sans référentiel ni équation, la densité enregistrée sur chaque ligne sert aussi à la version suspendue. */
    @Test
    fun densiteEnergetiqueMoyenne_pondereeParLesGrammes() = runTest {
        val ration = Ration(
            alimentMutableList = mutableListOf(
                AlimentRation(aliment = AlimentEv(nom = "A"), quantite = 100.0, densiteEnergetique = 4.0),
                AlimentRation(aliment = AlimentEv(nom = "B"), quantite = 300.0, densiteEnergetique = 2.0)
            )
        )
        assertEquals(2.5, ration.getDensiteEnergetiqueMoyenne(), 0.0001)
        assertEquals(2.5, ration.getDensiteEnergetiqueMoyenne(null, null), 0.0001)
        assertEquals(0.0, Ration().getDensiteEnergetiqueMoyenne())
    }

    @Test
    fun analyse_teneurInconnue_resultatIncomplet() {
        val ration = ration(
            aliment("Avec protéines", NutrientMain.PROTEINE to 20.0) to 100.0, aliment("Sans protéines") to 100.0
        )

        val proteines = analyserValeursNutritionnellesRation(ration).getValue(NutrientMain.PROTEINE.label)

        assertEquals(20.0, proteines.valeur, 0.0001)
        assertFalse(proteines.complete)
        assertTrue("Sans protéines${deuxPoints()} NA" in proteines.description, proteines.description)
    }

    /** Cent onze aliments livrés ont « : » dans leur nom, qui sépare aussi le nom de la valeur dans la description. */
    @Test
    fun analyse_nomAvecDeuxPoints() = runTest {
        val melon = "Melon cantaloup (par ex.: Charentais)"
        val ration = ration(
            aliment(melon, NutrientMain.PROTEINE to 5.0) to 100.0,
            aliment("Riz", NutrientMain.PROTEINE to 15.0) to 100.0
        )
        val sansEquation = object : EquationSource {
            override suspend fun getAllEquations() = emptyList<Equation>()
            override suspend fun getEquationById(uuid: String): Equation? = null
        }
        listOf(
            analyserValeursNutritionnellesRation(ration),
            analyserValeursNutritionnellesRationAvecEquations(ration, sansEquation),
            analyserValeursNutritionnellesRationSelective(ration, listOf(NutrientMain.PROTEINE.label), sansEquation)
        ).forEach { analyse ->
            val proteines = analyse.getValue(NutrientMain.PROTEINE.label)
            assertEquals(20.0, proteines.valeur, 0.0001)
            assertTrue(proteines.description.startsWith("$melon${deuxPoints()} 5"), proteines.description)
        }
    }
}
