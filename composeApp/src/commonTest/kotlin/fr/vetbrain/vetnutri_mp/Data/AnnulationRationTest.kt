package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Annulation du dernier geste sur une ration, mise à niveau sur le besoin et pas des boutons de quantité. */
class AnnulationRationTest {

    private fun ligne(id: String, q: Double, ref: String = "ref-$id") =
        AlimentRation(uuid = id, refAlimUnif = ref, quantite = q)

    private fun List<AlimentRation>.contenu() = map { it.refAlimUnif to it.quantite }

    @Test
    fun ajustementAnnule_saufCeQuiAChangeDepuis() {
        val avant = listOf(ligne("a", 100.0), ligne("b", 50.0))
        val apres = listOf(ligne("a", 240.0), ligne("b", 120.0))
        // b corrigé à la main et c ajouté après l'ajustement
        val courant = listOf(ligne("a", 240.0), ligne("b", 90.0), ligne("c", 10.0))
        assertEquals(
            listOf("ref-a" to 100.0, "ref-b" to 90.0, "ref-c" to 10.0),
            annulerModificationRation(avant, apres, courant).contenu()
        )
    }

    @Test
    fun alimentRetireRemisASaPlace_sousUnNouvelIdentifiant() {
        val avant = listOf(ligne("a", 1.0), ligne("b", 2.0), ligne("c", 3.0))
        val apres = listOf(avant[0], avant[2])
        val resultat = annulerModificationRation(avant, apres, apres)
        assertEquals(avant.contenu(), resultat.contenu())
        assertNotEquals("b", resultat[1].uuid, "la ligne d'origine est supprimée, en base comme sur le serveur")
    }

    @Test
    fun alimentsAjoutesParLeGesteRetires_saufCorrigesDepuis() {
        val avant = listOf(ligne("a", 100.0))
        val apres = listOf(ligne("a", 130.0), ligne("b", 5.0), ligne("c", 7.0))
        // c corrigé à la main, d ajouté ensuite : gardés
        val courant = listOf(ligne("a", 130.0), ligne("b", 5.0), ligne("c", 9.0), ligne("d", 1.0))
        assertEquals(
            listOf("ref-a" to 100.0, "ref-c" to 9.0, "ref-d" to 1.0),
            annulerModificationRation(avant, apres, courant).contenu()
        )
    }

    @Test
    fun alimentRepriseEntreTemps_pasEnDouble() {
        val avant = listOf(ligne("a", 1.0))
        val courant = listOf(ligne("neuf", 80.0, ref = "ref-a"))
        assertEquals(listOf("ref-a" to 80.0), annulerModificationRation(avant, emptyList(), courant).contenu())
    }

    @Test
    fun quantitesCouvrantLeBesoin_gardeLesProportions() {
        val ration = Ration(alimentMutableList = mutableListOf(ligne("a", 100.0), ligne("b", 50.0)))
        val quantites = quantitesCouvrantLeBesoin(ration, 250.0, 1000.0)?.map { it.quantite }
        assertEquals(listOf(400.0, 200.0), quantites)
        assertNull(quantitesCouvrantLeBesoin(ration, 0.0, 1000.0))
        assertNull(quantitesCouvrantLeBesoin(ration, 250.0, null))
        assertNull(quantitesCouvrantLeBesoin(ration, 250.0, 0.0))
    }

    @Test
    fun bandeauSeulementLoinDuBesoin() {
        assertEquals(EcartEnergie.INSUFFISANTE, ecartEnergie(336.0, 17.0))
        assertEquals(EcartEnergie.EXCESSIVE, ecartEnergie(3000.0, 130.0))
        assertNull(ecartEnergie(1900.0, 95.0))
        assertNull(ecartEnergie(0.0, 0.0), "ration vide ou besoin inconnu")
    }

    /** Une ration trop petite n'explique pas un excès, ni une ration trop grande un manque. */
    @Test
    fun energie_nExpliqueQueLesAlertesDeSonSens() {
        val manque = ConformiteResult(ConformiteStatus.CARENCE, isCritical = true, description = "")
        val exces = ConformiteResult(ConformiteStatus.EXCES, isCritical = true, description = "")
        val proteine = NutrientMain.PROTEINE
        assertTrue(EcartEnergie.INSUFFISANTE.explique(manque, proteine))
        assertFalse(EcartEnergie.INSUFFISANTE.explique(exces, proteine))
        assertTrue(EcartEnergie.EXCESSIVE.explique(exces, proteine))
        assertFalse(EcartEnergie.EXCESSIVE.explique(manque, proteine))
        assertFalse(EcartEnergie.INSUFFISANTE.explique(manque, NutrientMain.ENERGIE), "l'énergie elle-même")
        assertFalse(EcartEnergie.INSUFFISANTE.explique(manque, NutrientAnalysis.PartFourrage), "un rapport")
    }

    @Test
    fun boutonsMoinsEtPlus() {
        val plus = listOf(5.5 to 6.0, 19.0 to 20.0, 20.0 to 25.0, 97.0 to 100.0, 100.0 to 110.0, 120.0 to 130.0)
        for ((de, vers) in plus) assertEquals(vers, quantiteVoisine(de, true), "$de g, bouton plus")
        val moins = listOf(
            5.5 to 5.0, 20.0 to 19.0, 25.0 to 20.0, 100.0 to 95.0, 110.0 to 100.0, 123.0 to 120.0, 0.4 to 0.0
        )
        for ((de, vers) in moins) assertEquals(vers, quantiteVoisine(de, false), "$de g, bouton moins")
    }
}
