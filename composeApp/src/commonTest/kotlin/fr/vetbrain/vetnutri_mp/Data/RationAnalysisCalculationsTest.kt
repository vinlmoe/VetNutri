package fr.vetbrain.vetnutri_mp.Data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Coefficients K, besoin total, couverture du besoin et coefficient observé. */
class RationAnalysisCalculationsTest {

    @Test
    fun coefficientGlobal_produitDesCoefficientsRenseignes() {
        assertEquals(1.0, RationAnalysisCalculations.calculerCoefficientGlobal(null))
        val partiel = ConsultationEv(k1Value = 1.2, k3Value = 0.8, coefficientAjustement = 1.1)
        assertEquals(1.2 * 0.8 * 1.1, RationAnalysisCalculations.calculerCoefficientGlobal(partiel), 0.0001)
        val complet = ConsultationEv(
            k1Value = 1.1, k2Value = 0.9, k3Value = 1.2, k4Value = 0.8, k5Value = 1.05, coefficientAjustement = 1.15
        )
        assertEquals(
            1.1 * 0.9 * 1.2 * 0.8 * 1.05 * 1.15, RationAnalysisCalculations.calculerCoefficientGlobal(complet), 0.0001
        )
    }

    @Test
    fun besoin_standardInconnu_puisEnergieDeLaMaladieAjoutee() {
        assertNull(RationAnalysisCalculations.calculerBesoinApresK(null, 1.5))
        assertEquals(650.0, RationAnalysisCalculations.calculerBesoinTotal(600.0, 50.0))
    }

    @Test
    fun couvertureEtCoefficientObserve_zeroSansBesoinPositif() {
        assertEquals(80.0, RationAnalysisCalculations.calculerPourcentageCouverture(400.0, 500.0), 0.0001)
        assertEquals(1.25, RationAnalysisCalculations.calculerCoefficientObserve(500.0, 400.0), 0.0001)
        for (besoin in listOf(null, 0.0, -1.0)) {
            assertEquals(0.0, RationAnalysisCalculations.calculerPourcentageCouverture(400.0, besoin), "$besoin")
            assertEquals(0.0, RationAnalysisCalculations.calculerCoefficientObserve(500.0, besoin), "$besoin")
        }
    }

    @Test
    fun ecartCible_a10Et20PourCent() {
        assertEquals(EcartCible.PROCHE, EcartCible.de(110.0, 100.0))
        assertEquals(EcartCible.ACCEPTABLE, EcartCible.de(81.0, 100.0))
        assertEquals(EcartCible.ELOIGNE, EcartCible.de(121.0, 100.0))
    }

    @Test
    fun bilanEnergetique_besoinTotalCouvertureEtKObserve() {
        val bilan = BilanEnergetique(400.0, energieAdditionnelle = 100.0, energieApportee = 600.0, kCalcule = 1.25)
        assertEquals(600.0, bilan.besoinTotal)
        assertEquals(100.0, bilan.couverture, 1e-9)
        assertEquals(1.5, bilan.kObserve, 1e-9)
        assertNull(bilan.ecartEnergie)
        assertEquals(EcartEnergie.EXCESSIVE, bilan.copy(energieApportee = 700.0 * 1.1).ecartEnergie)
    }

    @Test
    fun bilanEnergetique_besoinNonCalcule() {
        val bilan = BilanEnergetique(null, energieAdditionnelle = 0.0, energieApportee = 600.0, kCalcule = 1.0)
        assertNull(bilan.besoinTotal)
        assertEquals(0.0, bilan.couverture)
        assertNull(bilan.ecartEnergie)
    }
}
