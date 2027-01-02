package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.NutrientQuantity
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.FoodEdit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SaisieAlimentTest {
    private val nutriment = NutrientMain.entries.first()
    private val autreNutriment = NutrientMain.entries[1]
    private val acideAmine = AAEnum.entries.first()

    private fun aliment(vararg teneurs: Pair<Nutrient, Double>, base: String? = null) = AlimentEv(
        uuid = "a",
        nom = "Croquettes",
        rationUUID = "ration",
        dataB = base,
        cont = ContEnum.SACHET,
        especes = mutableListOf(Espece.CHAT.name, "licorne"),
        valMap = teneurs.associate { (n, valeur) -> n to NutrientQuantity(valeur, n.label) }.toMutableMap(),
        energieParEspece = mapOf(Espece.CHAT.name to 350.0)
    )

    private fun saisie(aliment: AlimentEv) = SaisieAliment().apply { charger(aliment) }

    @Test
    fun une_fiche_ouverte_puis_enregistree_ne_perd_rien() {
        val ouvert = aliment(nutriment to 12.5, autreNutriment to 0.0)
        val saisi = saisie(ouvert).alimentSaisi(ouvert)
        assertEquals(ouvert.valMap.toMap(), saisi.valMap.toMap())
        assertEquals(ouvert.energieParEspece, saisi.energieParEspece)
        assertEquals("ration", saisi.rationUUID)
        assertEquals(ContEnum.SACHET, saisi.cont)
        assertEquals(listOf(Espece.CHAT.id, "licorne"), saisi.especes.toList())
    }

    @Test
    fun une_revision_garde_l_ecriture_des_especes() {
        val ouvert = aliment()
        assertEquals(ouvert.especes.toList(), saisie(ouvert).alimentSaisi(ouvert, pourRevision = true).especes.toList())
    }

    @Test
    fun une_teneur_effacee_disparait_et_la_virgule_est_lue() {
        val ouvert = aliment(nutriment to 12.5, autreNutriment to 3.0)
        val saisie = saisie(ouvert)
        saisie.teneurs[nutriment] = " "
        saisie.teneurs[autreNutriment] = "4,5"
        saisie.prix = "2,5"
        saisie.energies[Espece.CHAT.name] = "0"
        val saisi = saisie.alimentSaisi(ouvert)
        assertEquals(mapOf<Nutrient, Double>(autreNutriment to 4.5), saisi.valMap.mapValues { it.value.value })
        assertEquals(2.5, saisi.price)
        assertEquals(emptyMap(), saisi.energieParEspece)
    }

    @Test
    fun l_aminogramme_protege_ne_ressort_que_dans_une_revision() {
        val ouvert = aliment(acideAmine to 1.2, base = "VF24")
        val saisie = saisie(ouvert)
        assertEquals(emptyMap(), saisie.alimentSaisi(ouvert).valMap.toMap())
        assertEquals(ouvert.valMap.toMap(), saisie.alimentSaisi(ouvert, pourRevision = true).valMap.toMap())
    }

    @Test
    fun le_controle_donne_la_premiere_erreur() {
        val saisie = saisie(aliment(nutriment to 1.0))
        assertNull(saisie.controler())
        saisie.teneurs[nutriment] = "-1"
        assertEquals(FoodEdit.ERROR_NUTRIENTS_INVALID, saisie.controler())
        assertEquals(setOf<Nutrient>(nutriment), saisie.teneursFausses.keys.toSet())
        saisie.especes = emptyList()
        assertEquals(FoodEdit.ERROR_SPECIES_REQUIRED, saisie.controler())
        saisie.nom = " "
        assertEquals(FoodEdit.ERROR_NAME_REQUIRED, saisie.controler())
    }
}
