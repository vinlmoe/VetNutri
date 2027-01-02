package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import fr.vetbrain.vetnutri_mp.Utils.ExpressionEvaluator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.runBlocking

/** L'énergie d'un aliment : teneurs connues jamais recalculées, même valeur dans la fiche et dans la ration. */
class EnergieDesAlimentsTest {

    /** Thon cru : 5 g pour 100 g que l'analyse n'explique pas, et aucun glucide. */
    private val thon = mapOf(
        NutrientMain.HUMIDITE to 70.0, NutrientMain.PROTEINE to 22.0, NutrientMain.LIPIDE to 1.0,
        NutrientMain.CENDRE to 2.0
    )

    private fun aliment(type: FoodKind, teneurs: Map<NutrientMain, Double>) =
        AlimentEv(typeAliment = type).apply { teneurs.forEach { (n, v) -> setNutrient(n, v) } }

    private fun dansLaRation(aliment: AlimentEv, reference: ReferenceEv) =
        assertNotNull(runBlocking { DonneesInitiales.energiePour100g(aliment, reference) })

    /** Premier référentiel livré de l'espèce, hors maladies. */
    private fun referentiel(espece: Espece) = DonneesInitiales.domaine(
        DonneesInitiales.donnees.references.first { it.espece == espece.name && !it.maladie }
    )

    @Test
    fun glucidesConnusNuls_neSontPasRecalcules() {
        val chien = referentiel(Espece.CHIEN)
        val connus = thon + (NutrientMain.ENA to 0.0) + (NutrientMain.CELLULOSE to 0.0)
        assertEquals(4 * 22 + 9 * 1.0, dansLaRation(aliment(FoodKind.MEN, connus), chien), 1e-9)
        // ENA inconnue : la part que l'analyse n'explique pas
        assertEquals(4 * 22 + 9 * 1.0 + 4 * 5, dansLaRation(aliment(FoodKind.MEN, thon), chien), 1e-9)
    }

    /**
     * Le type de l'aliment choisit l'une des deux équations du référentiel, dont les scripts sont ici relus dans le
     * fichier livré ; une équation d'énergie de la base ne sert jamais, et l'énergie de la fiche passe avant toutes.
     */
    @Test
    fun chaqueReferentielLivre_seSertDeSesDeuxEquations() = runBlocking {
        val base = InMemoryEquationRepository()
        for (ratio in listOf(true, false)) {
            base.saveEquation(Equation(equationScript = "9999", nutrient = NutrientMain.ENERGIE, ratio = ratio))
        }
        val analyse = mapOf(
            NutrientMain.HUMIDITE to 10.0, NutrientMain.PROTEINE to 25.0, NutrientMain.LIPIDE to 12.0,
            NutrientMain.CELLULOSE to 6.0, NutrientMain.CENDRE to 7.0, NutrientMain.ENA to 40.0
        )
        val variables = analyse.mapKeys { it.key.label } + mapOf("ADF" to 0.0, "NDF" to 0.0)
        val industriels = setOf(FoodKind.COMPLET, FoodKind.COMPLEMENTAIRE)
        val sansEquation = mutableSetOf<String>()
        for (r in DonneesInitiales.donnees.references) {
            val reference = DonneesInitiales.domaine(r)
            val parType = FoodKind.entries.associateWith { type ->
                val prevue = if (type in industriels) r.equationDEcom else r.equationDEraw
                val attendue = prevue?.let {
                    assertNotNull(ExpressionEvaluator.evaluer(DonneesInitiales.equation(it).script, variables))
                }
                val cas = "${r.espece} ${r.nom} $type"
                val aliment = aliment(type, analyse)
                assertEquals(attendue, DonneesInitiales.energiePour100g(aliment, reference, base), cas)
                assertEquals(attendue, aliment.getNutrient(NutrientMain.ENERGIE, reference), cas)
                val connue = aliment(type, analyse + (NutrientMain.ENERGIE to 123.0))
                assertEquals(123.0, DonneesInitiales.energiePour100g(connue, reference, base), cas)
                if (attendue == null && !r.maladie) {
                    sansEquation += "${r.espece} ${if (type in industriels) "industriel" else "ménager"}"
                }
                attendue
            }
            // Chien et chat : croquettes et viande de même analyse n'ont pas la même énergie
            if (!r.maladie && r.espece in listOf("CHIEN", "CHAT")) {
                assertNotEquals(parType[FoodKind.COMPLET], parType[FoodKind.MEN], r.nom)
            }
        }
        assertEquals(setOf("PRIMATE industriel"), sansEquation)
    }

    @Test
    fun memeEnergieDansLaFicheEtDansLaRation() {
        val analyses = listOf(
            thon, thon + (NutrientMain.ENA to 0.0), thon + (NutrientMain.CELLULOSE to 3.0),
            mapOf(
                NutrientMain.HUMIDITE to 10.0, NutrientMain.PROTEINE to 12.0, NutrientMain.LIPIDE to 3.0,
                NutrientMain.CELLULOSE to 18.0, NutrientMain.CENDRE to 8.0, NutrientMain.ENA to 49.0
            )
        )
        for (r in listOf(Espece.CHIEN, Espece.CHAT, Espece.CHEVAL, Espece.LAPIN).map(::referentiel)) {
            for (type in listOf(FoodKind.COMPLET, FoodKind.MEN, FoodKind.FOURRAGE)) for (a in analyses) {
                val aliment = aliment(type, a)
                val dansLaFiche = assertNotNull(aliment.getNutrient(NutrientMain.ENERGIE, r))
                assertEquals(dansLaRation(aliment, r), dansLaFiche, 1e-9, "${r.nom} $type $a")
            }
        }
    }
}
