package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Data.AUCUNE_RATION_COCHEE
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.rationsDeLOrdonnance
import kotlin.test.Test
import kotlin.test.assertEquals

/** Rations cochées dans l'ordonnance : celles du traitement d'office, puis celles que l'utilisateur choisit. */
class SaisieOrdonnanceTest {
    private val actuelle = Ration(uuid = "actuelle", actual = true)
    private val proposee = Ration(uuid = "proposee", actual = false)
    private val seconde = Ration(uuid = "seconde", actual = false)

    private fun consultation(vararg rations: Ration) = ConsultationEv(uuid = "c", rations = rations.toMutableList())

    private fun saisie(consultation: ConsultationEv) = SaisieOrdonnance(consultation, emptyList())

    /** La fiche est ouverte avec la ration actuelle seule ; la ration proposée est créée ensuite. */
    @Test
    fun rationProposeeCreeePendantLaVisite_cochee() {
        val saisie = saisie(consultation(actuelle))
        assertEquals(emptySet(), saisie.rationsCochees(consultation(actuelle)))
        assertEquals(setOf("proposee"), saisie.rationsCochees(consultation(actuelle, proposee)))
    }

    @Test
    fun texteTape_neFigePasLesRations() {
        val ecrite = saisie(consultation(actuelle)).copy(anamnese = "Maigrit").ecriteDans(consultation(actuelle))
        assertEquals(emptyList(), ecrite.prescriptionSelectedRationIds)
        val apres = ecrite.copy(rations = mutableListOf(actuelle, proposee))
        assertEquals(setOf("proposee"), apres.rationsDeLOrdonnance())
    }

    @Test
    fun choixFait_laRationCreeeEnsuiteSAjoute() {
        val choisie = saisie(consultation(actuelle, proposee)).copy(rations = setOf("actuelle", "proposee"))
        val etape = Ration(uuid = "etape", actual = false, refRationParente = "seconde")
        val suivante = consultation(actuelle, proposee, seconde, etape)
        val suivie = choisie.avecNouvellesRations(suivante, setOf("actuelle", "proposee"))
        assertEquals(setOf("actuelle", "proposee", "seconde", "etape"), suivie.rations)
        // Décochée par l'utilisateur : déjà connue, elle le reste
        val sansProposee = choisie.copy(rations = setOf("actuelle"))
        assertEquals(sansProposee, sansProposee.avecNouvellesRations(suivante, suivante.rations.map { it.uuid }.toSet()))
    }

    @Test
    fun toutDecoche_resteDecoche() {
        val decochee = saisie(consultation(proposee)).copy(rations = emptySet())
        val suivante = consultation(proposee, seconde)
        assertEquals(emptySet(), decochee.avecNouvellesRations(suivante, setOf("proposee")).rationsCochees(suivante))
        val relue = decochee.ecriteDans(suivante)
        assertEquals(listOf(AUCUNE_RATION_COCHEE), relue.prescriptionSelectedRationIds)
        assertEquals(emptySet(), saisie(relue).rations)
    }
}
