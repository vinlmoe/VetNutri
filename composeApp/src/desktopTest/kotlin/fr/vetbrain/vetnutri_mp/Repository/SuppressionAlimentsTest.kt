package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRecette
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.Recette
import fr.vetbrain.vetnutri_mp.EnLigne.ajouter
import fr.vetbrain.vetnutri_mp.EnLigne.page
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Suppression d'aliments, sur le poste et dans la version web : un aliment utilisé reste, avec ce qui le cite. */
class SuppressionAlimentsTest {

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    @AfterTest
    fun nettoyer() = UserErrors.dismiss()

    @Test
    fun surLePoste() = runBlocking {
        BaseDeTest().use { base ->
            val depots = RoomRepositories(base.db)
            verifier(
                depots.foodRepository, depots.animalRepository, depots.consultationRepository, depots.recipeRepository
            )
        }
    }

    @Test
    fun dansLaVersionWeb() = runBlocking {
        val page = FauxServeur().page()
        verifier(page.aliments, page.animaux, page.consultations, page.recettes)
    }

    private suspend fun verifier(
        aliments: FoodRepository,
        animaux: AnimalRepository,
        consultations: ConsultationRepository,
        recettes: RecipeRepository
    ) {
        for (id in listOf("riz", "boeuf", "huile", "sel", "poivre")) aliments.insertFood(AlimentEv(uuid = id, nom = id))
        animaux.saveAnimal(AnimalEv(uuid = "a", nom = "Rex"))
        fun ration(id: String, vararg cites: String) =
            Ration(uuid = id, idConsult = "c", name = id).apply { cites.forEach { ajouter(it, 100.0) } }
        consultations.saveConsultation(
            ConsultationEv(
                uuid = "c", idAnim = "a",
                rations = mutableListOf(ration("r1", "riz", "boeuf"), ration("r2", "riz"))
            )
        )
        recettes.importRecipe(
            Recette(
                "rec", "Maison", espece = "CHIEN", description = null,
                aliments = mutableListOf(AlimentRecette("l1", "riz", "rec", 50.0), AlimentRecette("l2", "huile", "rec"))
            )
        )

        suspend fun lignes() = consultations.getConsultationById("c")!!.rations.sortedBy { it.uuid }
            .map { r -> r.alimentMutableList.map { it.refAlimUnif }.sortedBy { it } } +
            listOf(recettes.getAllRecipesAsRecette().single().aliments.map { it.refAlimUnif }.sorted())
        val citees = listOf(listOf("boeuf", "riz"), listOf("riz"), listOf("huile", "riz"))
        assertEquals(citees, lignes())

        for ((utilise, nombres) in mapOf("riz" to (2 to 1), "boeuf" to (1 to 0), "huile" to (0 to 1))) {
            val refus = assertFails(utilise) { aliments.deleteFood(utilise) }.message.orEmpty()
            assertTrue("${nombres.first} ration(s) et ${nombres.second} recette(s)" in refus, refus)
        }
        aliments.deleteFood("sel")
        assertNull(aliments.getFood("sel"))

        assertEquals(1, aliments.clearAllFoods(), "seul le poivre n'est pas utilisé")
        assertEquals(setOf("riz", "boeuf", "huile"), aliments.getAllFoodIds())
        assertEquals(citees, lignes())
    }
}
