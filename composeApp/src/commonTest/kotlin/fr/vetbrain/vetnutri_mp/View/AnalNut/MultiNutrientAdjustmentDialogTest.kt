package fr.vetbrain.vetnutri_mp.View.AnalNut

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.adjustmentNeedMultiplier
import fr.vetbrain.vetnutri_mp.Data.aliment
import fr.vetbrain.vetnutri_mp.Data.poserSeuil
import fr.vetbrain.vetnutri_mp.Data.suggestDefaultTargetNutrient
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import kotlin.test.Test
import kotlin.test.assertEquals

/** Nutriment proposé d'office pour régler chaque aliment, et besoin visé. */
class MultiNutrientAdjustmentDialogTest {

    @Test
    fun adjustmentNeedMultiplier_celluloseTargetsFiveTimesTheReferenceNeed() {
        assertEquals(5.0, adjustmentNeedMultiplier(NutrientMain.CELLULOSE))
        assertEquals(1.0, adjustmentNeedMultiplier(NutrientMacro.CAL))
    }

    /** Étiquette proposée pour 1 g de [aliment], le référentiel n'ayant que ces [besoins]. */
    private fun cible(aliment: AlimentEv, vararg besoins: Nutrient): String? {
        val reference = ReferenceEv()
        besoins.forEach { reference.poserSeuil(it, Reflevel.MIN, 1.0, UnitReqEnum.PERKG) }
        return suggestDefaultTargetNutrient(AlimentRation(aliment = aliment, quantite = 1.0), reference)
    }

    @Test
    fun sourceConcentree_regleeSurSonNutriment() {
        assertEquals(NutrientMacro.NA.label, cible(aliment("Sel", NutrientMacro.NA to 39.1), NutrientMacro.NA))
        val coquilles = aliment("Poudre de coquilles", NutrientMacro.CAL to 37.0)
        assertEquals(NutrientMacro.CAL.label, cible(coquilles, NutrientMacro.CAL))
    }

    @Test
    fun legumeHumideEtFibreux_regleSurSesFibresEtNonSonCalcium() {
        val haricotVert = aliment(
            "Haricot vert, appertisé, égoutté",
            NutrientMain.HUMIDITE to 92.0, NutrientMain.CENDRE to 1.22, NutrientMacro.CAL to 0.0427,
            NutrientMain.CELLULOSE to 3.36
        )
        assertEquals(NutrientMain.CELLULOSE.label, cible(haricotVert, NutrientMacro.CAL, NutrientMain.CELLULOSE))
    }
}
