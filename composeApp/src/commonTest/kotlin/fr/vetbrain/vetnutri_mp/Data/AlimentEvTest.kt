package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Teneurs d'un aliment (valeurs déduites, énergie par espèce ou par équation), espèces et indications. */
class AlimentEvTest {

    /** Acides aminés enregistrés pour 100 g de protéines ; leur somme se lit pour 100 g d'aliment. */
    @Test
    fun methioninePlusCystine_calculeeDesDeuxOuInconnue() {
        val aliment = AlimentEv(dataB = "1").avecTeneurs(NutrientMain.PROTEINE to 20.0, AAEnum.METHIONINE to 1.5)
        assertNull(aliment.getNutrient(NutrientAnalysis.MethCys))
        aliment.setNutrient(AAEnum.CYSTEINE, 1.0)
        assertEquals(0.5, aliment.getNutrient(NutrientAnalysis.MethCys)!!, 1e-9)
        assertNull(aliment.getNutrient(NutrientAnalysis.PhenTyr))
        // Base dont l'aminogramme est protégé
        assertNull(aliment.copy(dataB = "VF24").getNutrient(NutrientAnalysis.MethCys))
        // Valeur enregistrée : gardée
        aliment.setNutrient(NutrientAnalysis.MethCys, 0.7)
        assertEquals(0.7, aliment.getNutrient(NutrientAnalysis.MethCys))
    }

    @Test
    fun teneurs_relues_jamaisNegatives_inconnuesSansValeur() {
        val aliment = AlimentEv()
        assertNull(aliment.getNutrient(NutrientMain.PROTEINE))
        for ((ecrite, lue) in listOf(25.0 to 25.0, -5.0 to 0.0, 0.0 to 0.0, 30.0 to 30.0)) {
            aliment.setNutrient(NutrientMain.PROTEINE, ecrite)
            assertEquals(lue, aliment.getNutrient(NutrientMain.PROTEINE), "$ecrite")
        }
        aliment.avecTeneurs(NutrientMain.LIPIDE to 12.0, NutrientMacro.CAL to 1.5)
        assertEquals(12.0, aliment.getNutrient(NutrientMain.LIPIDE))
        assertEquals(1.5, aliment.getNutrient(NutrientMacro.CAL))
        assertEquals(30.0, aliment.getNutrient(NutrientMain.PROTEINE))
    }

    @Test
    fun acideAmine_cacheSeulementPourLaBaseProtegee() {
        for ((base, attendu) in listOf("VF24" to null, "OTHER_DB" to 1.5, null to 1.5)) {
            val aliment = AlimentEv(dataB = base).avecTeneurs(AAEnum.ARGININE to 1.5)
            assertEquals(attendu, aliment.getNutrient(AAEnum.ARGININE), "base $base")
        }
    }

    @Test
    fun especes_reconnuesParLeurEtiquette_inconnuesIgnorees() {
        assertTrue(AlimentEv(especes = mutableListOf()).getEspecesList().isEmpty())
        assertTrue(AlimentEv(especes = mutableListOf("UNKNOWN_SPECIES")).getEspecesList().isEmpty())
        val aliment = AlimentEv(especes = mutableListOf(Espece.CHIEN.label, Espece.CHAT.label))
        assertEquals(listOf(Espece.CHIEN, Espece.CHAT), aliment.getEspecesList())
    }

    @Test
    fun indications_toutesRendues() {
        assertTrue(AlimentEv().getIndications().isEmpty())
        val aliment = AlimentEv(indicat = mutableListOf(AlimIndic.OBES, AlimIndic.DIAB))
        assertEquals(listOf(AlimIndic.OBES, AlimIndic.DIAB), aliment.getIndications())
    }

    @Test
    fun energie_equationSelonLeTypeDAliment() {
        val attendues = mapOf(
            FoodKind.COMPLET to 20.0, FoodKind.COMPLEMENTAIRE to 20.0, FoodKind.BARF to 30.0, null to 30.0
        )
        for ((type, kcal) in attendues) {
            val aliment = AlimentEv(typeAliment = type).avecTeneurs(NutrientMain.PROTEINE to 10.0)
            assertEquals(kcal, aliment.getNutrient(NutrientMain.ENERGIE, referenceAvecEquationsEnergie()), "$type")
        }
    }

    @Test
    fun energieParEspece_prevautSurLEquation_seulementPourSonEspece() {
        for ((espece, kcal) in listOf("CHIEN" to 42.0, "CHAT" to 20.0)) {
            val aliment = AlimentEv(typeAliment = FoodKind.COMPLET, energieParEspece = mapOf(espece to 42.0))
                .avecTeneurs(NutrientMain.PROTEINE to 10.0)
            assertEquals(kcal, aliment.getNutrient(NutrientMain.ENERGIE, referenceAvecEquationsEnergie()), espece)
        }
    }
}
