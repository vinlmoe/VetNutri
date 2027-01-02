package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.calculerEnergieRation
import fr.vetbrain.vetnutri_mp.View.analyserAliments
import fr.vetbrain.vetnutri_mp.View.rationFoodGraphData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

/** Énergie et origine de l'énergie selon le type de l'aliment : ménager ou industriel. */
class OrigineEnergieTest {
    private val equations = InMemoryEquationRepository()

    private fun aliment(type: FoodKind?, vararg teneurs: Pair<NutrientMain, Double>) =
        AlimentEv(uuid = "$type", nom = "$type", typeAliment = type).avecTeneurs(
            NutrientMain.PROTEINE to 20.0, NutrientMain.LIPIDE to 10.0, NutrientMain.ENA to 30.0,
            NutrientMain.HUMIDITE to 30.0, *teneurs
        )

    private suspend fun origine(ration: Ration) = calculerOrigineEnergetique(
        analyserValeursNutritionnellesRationAvecEquations(ration, equations, referenceAvecEquationsEnergie())
    ).associate { it.nutriment to it.quantite }

    @Test
    fun coefficients_selonLeTypeDeLAliment() = runTest {
        val menager = mapOf(NutrientMain.PROTEINE to 80.0, NutrientMain.LIPIDE to 90.0, NutrientMain.ENA to 120.0)
        val industriel = mapOf(NutrientMain.PROTEINE to 70.0, NutrientMain.LIPIDE to 85.0, NutrientMain.ENA to 105.0)
        for (type in FoodKind.entries + null) {
            val attendue = if (type == FoodKind.COMPLET || type == FoodKind.COMPLEMENTAIRE) industriel else menager
            assertEquals(attendue, origine(ration(aliment(type) to 100.0)), "$type")
        }
        // Une ration est la somme de ses aliments
        assertEquals(
            menager.mapValues { (n, kcal) -> kcal + 2 * industriel.getValue(n) },
            origine(ration(aliment(FoodKind.MEN) to 100.0, aliment(FoodKind.COMPLET) to 200.0))
        )
    }

    /** L'énergie de la fiche ne change pas l'origine : 100 % en tout, comme le supposent les droites de l'ENA. */
    @Test
    fun memesParts_dansLeCamembertEtLesNuages() = runTest {
        val croquettes = aliment(FoodKind.COMPLET, NutrientMain.ENERGIE to 400.0)
        val viande = aliment(FoodKind.MEN)
        val reference = referenceAvecEquationsEnergie()
        for (ration in listOf(
            ration(croquettes to 100.0), ration(viande to 100.0), ration(croquettes to 60.0, viande to 140.0)
        )) {
            val kcal = origine(ration)
            val (proteines, lipides) = listOf(NutrientMain.PROTEINE, NutrientMain.LIPIDE)
                .map { kcal.getValue(it) / kcal.values.sum() * 100 }
            val evolution = assertNotNull(calculerEnergieRation(ration, reference, equations))
            assertEquals(proteines, evolution.pourcentageProteines, 1e-9)
            assertEquals(lipides, evolution.pourcentageLipides, 1e-9)
            val parmiLesAliments = assertNotNull(rationFoodGraphData(ration, 1, false, reference, equations, false))
            assertEquals(proteines, parmiLesAliments.pourcentageProteines, 1e-9)
            assertEquals(lipides, parmiLesAliments.pourcentageLipides, 1e-9)
            val seul = ration.alimentMutableList.singleOrNull()?.aliment ?: continue
            val analyse = analyserAliments(listOf(seul), reference, equations, false).single()
            assertEquals(proteines, analyse.pourcentageProteines, 1e-9)
            assertEquals(lipides, analyse.pourcentageLipides, 1e-9)
        }
    }

    /** Ni la fiche ni le référentiel ne donnent l'énergie : une équation de la base n'en tient pas lieu. */
    @Test
    fun energieInconnue_plutotQuUneEquationDeLaBase() = runTest {
        for (ratio in listOf(true, false)) equations.saveEquation(
            Equation(equationScript = "999", nutrient = NutrientMain.ENERGIE, ratio = ratio)
        )
        val lignes = ration(aliment(FoodKind.COMPLET) to 100.0, aliment(FoodKind.MEN) to 100.0)
        lignes.alimentMutableList.forEach { assertNull(it.energiePour100g(ReferenceEv(), equations)) }
        val energie = analyserValeursNutritionnellesRationAvecEquations(lignes, equations, ReferenceEv())
            .getValue(NutrientMain.ENERGIE.label)
        assertEquals(0.0, energie.valeur)
        assertFalse(energie.complete)

        // L'un des deux connu : un minimum, et non un total
        val brut = ReferenceEv().apply { equationDEraw = Equation(equationScript = "PROTEINE*3") }
        val partielle = analyserValeursNutritionnellesRationAvecEquations(lignes, equations, brut)
            .getValue(NutrientMain.ENERGIE.label)
        assertEquals(60.0, partielle.valeur, 1e-9)
        assertFalse(partielle.complete)
    }

    @Test
    fun energieDeLaFiche_avantLesEquations() = runTest {
        val reference = referenceAvecEquationsEnergie()
        for (type in listOf(FoodKind.COMPLET, FoodKind.MEN)) {
            val fiche = AlimentRation(aliment = aliment(type, NutrientMain.ENERGIE to 333.0), quantite = 50.0)
            assertEquals(333.0, fiche.energiePour100g(reference, equations))
            assertEquals(333.0, fiche.energiePour100g(null, equations))
            assertEquals(166.5, fiche.getEnergie(reference, equations), 1e-9)
        }
    }
}
