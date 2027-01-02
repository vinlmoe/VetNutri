package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Énergie d'une ration selon l'équation de chaque aliment ; rapports et valeurs absolues d'analyse. */
class RationNutrientAnalyzerTest {

    private val equations = InMemoryEquationRepository()

    private suspend fun energies(type: FoodKind?): List<Double> {
        val ration = ration(AlimentEv(typeAliment = type).avecTeneurs(NutrientMain.PROTEINE to 10.0) to 100.0)
        val reference = referenceAvecEquationsEnergie()
        val energie = NutrientMain.ENERGIE.label
        return listOf(
            analyserValeursNutritionnellesRationAvecEquations(ration, equations, reference),
            analyserValeursNutritionnellesRationSelective(ration, listOf(energie), equations, reference)
        ).map { it.getValue(energie).valeur }
    }

    /** DEcom (20 kcal/100 g) pour un aliment industriel, DEraw (30) pour un brut, dans les deux analyses. */
    @Test
    fun energie_memeEquationDansLesDeuxAnalyses() = runTest {
        for ((type, kcal) in listOf(FoodKind.COMPLET to 20.0, null to 30.0)) {
            energies(type).forEach { assertEquals(kcal, it, 0.001, "$type") }
        }
    }

    @Test
    fun estNutrimentAnalysisRatio_separeRapportsEtValeursAbsolues() {
        val rapports: List<Nutrient> = listOf(
            NutrientAnalysis.NaK, NutrientAnalysis.PCa, NutrientAnalysis.o6o3,
            NutrientAnalysis.ZnCu, NutrientAnalysis.PhosphProt, NutrientAnalysis.nonOsPP
        )
        val absolues = listOf(
            NutrientAnalysis.nonOsPhos, NutrientAnalysis.nonOsProt,
            NutrientAnalysis.MethCys, NutrientAnalysis.PhenTyr, NutrientMain.PROTEINE
        )
        assertEquals(rapports, (rapports + absolues).filter(::estNutrimentAnalysisRatio))
    }

    private suspend fun valeur(nutriment: Nutrient, ration: Ration) =
        analyserValeursNutritionnellesRationAvecEquations(ration, equations, null).getValue(nutriment.label).valeur

    /** Méthionine + cystine s'additionne en grammes ; Ca/P se calcule sur les totaux de la ration. */
    @Test
    fun valeurAbsolueSommee_rapportCalculeSurLaRation() = runTest {
        val soufres = AlimentEv(typeAliment = FoodKind.COMPLET).avecTeneurs(NutrientAnalysis.MethCys to 5.0)
        assertEquals(10.0, valeur(NutrientAnalysis.MethCys, ration(soufres to 200.0)), 0.001)
        val calcium = AlimentEv().avecTeneurs(NutrientMacro.CAL to 2.0, NutrientMacro.PHOS to 1.0)
        assertEquals(2.0, valeur(NutrientAnalysis.PCa, ration(calcium to 100.0)), 0.001)
    }
}
