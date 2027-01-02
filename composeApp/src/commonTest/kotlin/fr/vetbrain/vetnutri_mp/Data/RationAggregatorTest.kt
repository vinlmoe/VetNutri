package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.RationAnalysisScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ration moyenne d'un groupe (actuelles ou proposées), pondérée par le coefficient de chaque ration. */
class RationAggregatorTest {

    private fun ligne(id: String, quantite: Double, proteines: Double? = null) = AlimentRation(
        uuidUnif = id,
        quantite = quantite,
        aliment = AlimentEv(uuid = id, nom = id).apply { proteines?.let { setNutrient(NutrientMain.PROTEINE, it) } }
    )

    private fun groupe(coef: Double, actuelle: Boolean, vararg lignes: AlimentRation) =
        Ration(coef = coef, actual = actuelle, alimentMutableList = lignes.toMutableList())

    private fun agreger(portee: RationAnalysisScope, vararg rations: Ration): Ration = assertNotNull(
        RationAggregator.agreger(ConsultationEv(uuid = "consult-1", rations = rations.toMutableList()), portee)
    )

    @Test
    fun agregerMoyenneLesQuantitesPondereesParLeCoefficient() {
        val agregat = agreger(
            RationAnalysisScope.GROUPE_ACTUELLES,
            groupe(1.0, true, ligne("croquettes", 100.0)),
            groupe(2.0, true, ligne("pâtée", 50.0))
        )

        assertEquals(RationAggregator.UUID_GROUPE_ACTUELLES, agregat.uuid)
        assertTrue(agregat.actual)
        assertEquals(2, agregat.alimentMutableList.size)
        // Moyenne pondérée, pas somme : (100 × 1 + 50 × 2) / (1 + 2)
        assertEquals(66.6667, agregat.getQuantiteTotale(), 0.001)
    }

    @Test
    fun agregerFusionneUnMemeAlimentPresentDansPlusieursRations() {
        val ligne = agreger(
            RationAnalysisScope.GROUPE_PROPOSEES,
            groupe(1.0, false, ligne("croquettes", 100.0)),
            groupe(0.5, false, ligne("croquettes", 200.0))
        ).alimentMutableList.single()

        // (100 × 1 + 200 × 0,5) / (1 + 0,5)
        assertEquals(133.3333, ligne.quantite, 0.001)
        assertEquals(100.0, ligne.proportion, 0.0001)
    }

    @Test
    fun agregerMoyenneLesApportsNutritionnelsPonderes() {
        val agregat = agreger(
            RationAnalysisScope.GROUPE_ACTUELLES,
            groupe(1.0, true, ligne("a", 100.0, proteines = 20.0)),
            groupe(3.0, true, ligne("b", 100.0, proteines = 40.0))
        )

        // (20 × 1 + 40 × 3) / (1 + 3) : l'apport reste à l'échelle d'une ration journalière
        assertEquals(35.0, agregat.getNutrient(NutrientMain.PROTEINE)!!, 0.0001)
    }

    /** Deux rations équivalentes ne doublent pas la couverture du besoin. */
    @Test
    fun rationsIdentiquesDonnentUnAgregatIdentiqueAUneSeuleRation() {
        val agregat = agreger(
            RationAnalysisScope.GROUPE_ACTUELLES,
            groupe(1.0, true, ligne("a1", 300.0, proteines = 25.0)),
            groupe(1.0, true, ligne("a2", 300.0, proteines = 25.0))
        )

        assertEquals(300.0, agregat.getQuantiteTotale(), 0.0001)
        assertEquals(75.0, agregat.getNutrient(NutrientMain.PROTEINE)!!, 0.0001)
    }

    @Test
    fun agregerNeRetientQueLesRationsDuGroupeDemande() {
        val rations = arrayOf(groupe(1.0, true, ligne("a", 100.0)), groupe(1.0, false, ligne("b", 400.0)))
        val actuelles = agreger(RationAnalysisScope.GROUPE_ACTUELLES, *rations)
        val proposees = agreger(RationAnalysisScope.GROUPE_PROPOSEES, *rations)

        assertEquals(100.0, actuelles.getQuantiteTotale(), 0.0001)
        assertEquals(400.0, proposees.getQuantiteTotale(), 0.0001)
        assertEquals(RationAggregator.UUID_GROUPE_PROPOSEES, proposees.uuid)
    }

    /** Les rations venues de la version 2 ont un coefficient nul : poids neutre, pas d'exclusion. */
    @Test
    fun coefficientNonRenseigneEstTraiteCommeUnPoidsNeutre() {
        val agregat = agreger(
            RationAnalysisScope.GROUPE_ACTUELLES,
            groupe(0.0, true, ligne("a", 100.0)),
            groupe(0.0, true, ligne("b", 300.0))
        )

        assertEquals(200.0, agregat.getQuantiteTotale(), 0.0001)
    }

    @Test
    fun coefficientInvalideRetombeSurUn() {
        for ((coef, attendu) in listOf(-2.0 to 1.0, 0.0 to 1.0, 1.5 to 1.5)) {
            assertEquals(attendu, RationAggregator.coefficientEffectif(Ration(coef = coef)), 0.0001, "$coef")
        }
    }

    @Test
    fun laNormalisationNAffectePasLaCompositionRelative() {
        val agregat = agreger(
            RationAnalysisScope.GROUPE_PROPOSEES,
            groupe(1.0, false, ligne("a", 100.0, proteines = 30.0)),
            groupe(4.0, false, ligne("a", 400.0, proteines = 30.0))
        )

        val proteines = agregat.getNutrient(NutrientMain.PROTEINE)!!
        assertEquals(30.0, proteines / agregat.getQuantiteTotale() * 100.0, 0.0001)
    }

    @Test
    fun aucunGroupeSansRationOuPourUneRationUnique() {
        val proposee = ConsultationEv(rations = mutableListOf(groupe(1.0, false)))
        assertNull(RationAggregator.agreger(proposee, RationAnalysisScope.GROUPE_ACTUELLES))
        assertNull(RationAggregator.agreger(null, RationAnalysisScope.GROUPE_PROPOSEES))

        val actuelle = ConsultationEv(rations = mutableListOf(groupe(1.0, true)))
        assertTrue(RationAggregator.rationsDuGroupe(actuelle, RationAnalysisScope.RATION_UNIQUE).isEmpty())
        assertNull(RationAggregator.uuidPour(RationAnalysisScope.RATION_UNIQUE))
    }

    @Test
    fun estRationGroupeeReconnaitLesUuidVirtuels() {
        assertTrue(RationAggregator.estRationGroupee(RationAggregator.UUID_GROUPE_ACTUELLES))
        assertTrue(RationAggregator.estRationGroupee(RationAggregator.UUID_GROUPE_PROPOSEES))
        assertFalse(RationAggregator.estRationGroupee("r1"))
        assertFalse(RationAggregator.estRationGroupee(null))
    }
}
