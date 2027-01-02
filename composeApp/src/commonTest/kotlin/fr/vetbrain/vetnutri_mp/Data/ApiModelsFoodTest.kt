package fr.vetbrain.vetnutri_mp.Data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Passage d'un aliment au format d'échange et retour. */
class ApiModelsFoodTest {

    private fun reference(uuid: String, auteur: String) =
        BiblioRef(uuid = uuid, firstAuthor = auteur, year = 2020, completeRef = "Référence de $auteur")

    @Test
    fun toApi_neGardeQueLesIdentifiantsDesReferences() {
        assertTrue(AlimentEv(nom = "Sans biblio").toApi().biblioRefIds.isEmpty())
        val aliment = AlimentEv(nom = "Test", biblioRefs = listOf(reference("b1", "Dupont"), reference("b2", "Martin")))
        assertEquals(listOf("b1", "b2"), aliment.toApi().biblioRefIds)
        assertEquals(listOf("b1", "b2"), aliment.toApi().toDomain().biblioRefs.map { it.uuid })
    }

    @Test
    fun toDomain_metDesReferencesACompleter() {
        val api = FoodApi(uuid = "food-1", name = "Test", group = null, kind = null)
        assertTrue(api.toDomain().biblioRefs.isEmpty())
        val references = api.copy(biblioRefIds = listOf("b1", "b2")).toDomain().biblioRefs
        assertEquals(listOf("b1", "b2"), references.map { it.uuid })
        // consistent = 0 distingue une référence dont seul l'identifiant est connu
        assertTrue(references.all { it.consistent == 0 })
    }

    @Test
    fun allerRetour_conserveChaqueChampExporte() {
        val original = FoodApi(
            uuid = "food-all-fields",
            name = "Aliment complet",
            group = "AUTRES",
            kind = "COMPLET",
            brand = "Marque",
            price = 12.34,
            categoryPrice = "Premium",
            ingredients = "Poulet, riz",
            gamme = "Gamme vétérinaire",
            presentation = "CAN",
            presentationQuantity = 395.0,
            deprecated = true,
            dataB = "VF2026",
            consistent = true,
            lastUpdateDate = "2026-07-31T12:34:56Z",
            imageRef = "images/food-all-fields.png",
            rationId = "ration-1",
            species = listOf("CHIEN", "CHAT"),
            indications = listOf("PHYS", "DERM"),
            nutrients = mapOf("PROTEINE" to 24.5, "LIPIDE" to 13.2),
            energyPerSpecies = mapOf("CHIEN" to 365.0, "CHAT" to 380.0),
            biblioRefIds = listOf("biblio-1", "biblio-2")
        )
        assertEquals(original, original.toDomain().toApi())
    }
}
