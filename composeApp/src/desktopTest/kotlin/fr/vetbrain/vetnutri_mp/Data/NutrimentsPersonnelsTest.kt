package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Utils.avecDepots
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Nutriments personnels dans les fichiers de l'application : un nutriment que la base qui reçoit ne connaît pas n'est
 * jamais pris pour le plus ressemblant (glucosamine lue comme potassium).
 */
class NutrimentsPersonnelsTest {
    private val code = "ESSAIKERATINASE"
    private val kEtPerso = mapOf("K" to 0.7, code to 40.0)

    @BeforeTest
    @AfterTest
    fun oublier() = listOf(code, "CAL").forEach { CustomNutrientRegistry.removeByLabel(it) }

    private fun fichier(vararg definitions: CustomNutrientApi, nutriments: Map<String, Double> = kEtPerso) =
        ApiEnvelope(
            version = "2.0.0", generatedAtEpochMs = 0, animals = emptyList(),
            foods = listOf(FoodApi(uuid = "np-1", name = "Croquettes", nutrients = nutriments)),
            customNutrients = definitions.toList()
        )

    @Test
    fun lExportDonneLaDefinitionEtLImportLaReprend() {
        CustomNutrientRegistry.register(CustomNutrient("Essai kératinase", code, "mg", UnitEnum.BUmg))
        val export = avecDepots { d, _ ->
            d.foodRepository.insertFood(fichier().foods.single().toDomain())
            d.exportImportRepository.exportAll()
        }
        CustomNutrientRegistry.removeByLabel(code)
        assertEquals(
            listOf(CustomNutrientApi(code, "Essai kératinase", "mg", "BUmg", "OTHER")),
            assertNotNull(lireEnveloppe(export, "test")).customNutrients
        )

        // Autre appareil : le nutriment n'y existe pas
        avecDepots { d, db ->
            d.exportImportRepository.importAll(export).requireComplete()
            val lu = assertNotNull(d.foodRepository.getFoodById("np-1")).valMap
            assertEquals(0.7, lu[NutrientMacro.K]?.value, "le potassium garde sa valeur")
            val perso = assertNotNull(lu.keys.filterIsInstance<CustomNutrient>().singleOrNull { it.label == code })
            assertEquals("mg", perso.unite)
            assertEquals(40.0, lu[perso]?.value)
            assertEquals("Essai kératinase", db.customNutrientDao().getAll().single { it.label == code }.displayName)
        }
    }

    @Test
    fun uneDefinitionRecueNeRemplaceNiUnNutrimentCourantNiUnConnu() {
        // Un fichier hostile ne redéfinit pas le calcium
        val refuses = listOf("CAL", "CALCIUM", "a b")
        fichier(*refuses.map { CustomNutrientApi(it, "Faux calcium") }.toTypedArray()).avecNutrimentsPersonnels()
        refuses.forEach { assertNull(CustomNutrientRegistry.getByLabel(it), it) }

        // Déjà connu en mg, reçu en g : converti ; reçu en UI : retiré plutôt que faux
        CustomNutrientRegistry.register(CustomNutrient("Le mien", code, "mg", UnitEnum.BUmg))
        fun recu(unite: String, uniteEnum: String) = fichier(CustomNutrientApi(code, "Le leur", unite, uniteEnum))
            .avecNutrimentsPersonnels().foods.single().nutrients
        assertEquals(40_000.0, recu("g", "BUg").getValue(code), 1e-6)
        assertEquals(setOf("K"), recu("UI", "AUui").keys)
        val connu = assertNotNull(CustomNutrientRegistry.getByLabel(code))
        assertEquals("Le mien" to "mg", connu.nameToString() to connu.unite)
    }

    @Test
    fun unFichierSansDefinitionResteLisible() {
        val enveloppe = fichier(nutriments = mapOf("K" to 0.7))
        assertEquals(enveloppe, enveloppe.avecNutrimentsPersonnels())
        assertTrue(nutrimentsPersonnelsCites(enveloppe.foods).isEmpty())
        assertEquals(0.7, enveloppe.foods.single().toDomain().valMap[NutrientMacro.K]?.value)
    }

    /** Fichier d'une version antérieure : le code inconnu ressemble au potassium, dont la valeur est aussi donnée. */
    @Test
    fun unCodeApprochantNeRemplacePasUneValeurDonnee() {
        val lu = fichier(nutriments = mapOf("K" to 0.7, "GLUCOKSAMIDE" to 40.0)).foods.single().toDomain().valMap
        assertEquals(0.7, lu[NutrientMacro.K]?.value)
        assertTrue(
            lu.none { (n, v) -> v.value == 40.0 && n !is CustomNutrient },
            "la valeur inconnue n'est attribuée à aucun nutriment courant"
        )
    }
}
