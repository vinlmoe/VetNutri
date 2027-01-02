package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

/** Points des graphiques pour 200 g d'un aliment : 400 kcal, 20 % de protéines, 10 % de lipides, 40 % d'ENA. */
class CalculsRationsTest {
    private val aliment = AlimentEv(uuid = "a", nom = "Croquettes").apply {
        setNutrient(NutrientMain.ENERGIE, 400.0)
        setNutrient(NutrientMain.PROTEINE, 20.0)
        setNutrient(NutrientMain.LIPIDE, 10.0)
        setNutrient(NutrientMain.ENA, 40.0)
        setNutrient(NutrientMain.HUMIDITE, 10.0)
        setNutrient(NutrientMacro.CAL, 1.2)
        setNutrient(NutrientMacro.PHOS, 0.8)
    }

    private fun ration(id: String, vararg lignes: AlimentRation) =
        Ration(uuid = id, name = id, actual = true, alimentMutableList = lignes.toMutableList())

    private val ration = ration("r", AlimentRation(aliment = aliment, uuidUnif = "a", quantite = 200.0))

    @Test
    fun `l origine de l energie suit les coefficients d Atwater`() = runTest {
        val valeurs = assertNotNull(calculerEnergieRation(ration, ReferenceEv(), null))
        // Aliment sans type, donc ménager : 40 g × 4 + 20 g × 9 + 80 g × 4 = 660 kcal
        assertEquals(160.0 / 660 * 100, valeurs.pourcentageProteines, 1e-9)
        assertEquals(180.0 / 660 * 100, valeurs.pourcentageLipides, 1e-9)
        assertEquals(800.0, valeurs.energie, 1e-9)
        assertEquals(200.0, valeurs.poids, 1e-9)
        assertEquals(180.0, valeurs.matiereSeche, 1e-9)
    }

    @Test
    fun `les nutriments de la ration s ajoutent en quantite`() = runTest {
        val apports = assertNotNull(calculerNutrimentsRation(ration, ReferenceEv(), null))
        assertEquals(40.0, apports.getValue(NutrimentRation.PROTEINE), 1e-9)
        assertEquals(20.0, apports.getValue(NutrimentRation.LIPIDE), 1e-9)
        assertEquals(800.0, apports.getValue(NutrimentRation.ENERGIE), 1e-9)
        assertEquals(2.4, apports.getValue(NutrimentRation.CALCIUM), 1e-9)
        assertEquals(1.6, apports.getValue(NutrimentRation.PHOSPHORE), 1e-9)
    }

    @Test
    fun `une ration sans energie n a pas de point`() = runTest {
        val vide = ration("vide")
        assertNull(calculerEnergieRation(vide, ReferenceEv(), null))
        assertNull(calculerNutrimentsRation(vide, ReferenceEv(), null))
        val consultation = ConsultationEv(uuid = "c", rations = mutableListOf(vide, ration))
        val mesurees = mesurerRations(listOf(consultation)) { calculerEnergieRation(it, ReferenceEv(), null) }
        assertEquals(listOf("r"), mesurees.map { it.ration.rationId })
        // Le numéro reste celui de l'écran des rations
        assertEquals(numeroRationGraphique(0, consultation.rations, ration), mesurees.single().ration.numero)
    }

    /** Sur la droite « ENA 40 % », protéines et lipides font 60 % de l'énergie. */
    @Test
    fun `les droites de l ENA laissent la part annoncee`() {
        val droites = droitesEna(listOf("20", "40", "60"))
        assertEquals(listOf("20" to 80f, "40" to 60f, "60" to 40f), droites.map { it.libelle to it.ordonnee })
        assertEquals(setOf(-1f), droites.map { it.pente }.toSet())
    }
}
