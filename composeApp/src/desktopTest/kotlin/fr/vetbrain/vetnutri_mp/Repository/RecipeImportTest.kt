package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.RecipeApi
import fr.vetbrain.vetnutri_mp.Data.RecipeIngredientApi
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Utils.LignesJournal
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** Import de recettes : réimport sans doublon, écriture refusée annulée en entier, aliment absent créé une fois. */
class RecipeImportTest {
    private val base = BaseDeTest()
    private val depots = RoomRepositories(base.db)
    private val recettes = base.db.recipeDao()

    @AfterTest
    fun fermer() = base.close()

    private fun enveloppe(vararg recettes: RecipeApi) = ApiEnvelope("test", 0, emptyList(), recipes = recettes.toList())

    @Test
    fun repeatedImportUpdatesRecipeAndReplacesIngredients() = runTest {
        depots.foodRepository.insertFood(AlimentEv(uuid = "food", nom = "Test"))
        // Sans dépôt d'aliments : un aliment inconnu ne peut pas être créé, l'écriture de l'ingrédient échoue
        val importeur = ExportImportRepository(InMemoryAnimalRepository(), recipeRepository = depots.recipeRepository)
        val ingredient = RecipeIngredientApi("ingredient", "food", 50.0)
        val recette = RecipeApi("recipe", "Original", aliments = listOf(ingredient))
        repeat(2) {
            assertEquals(1, importeur.importAll(enveloppe(recette)).requireComplete().recipes)
            assertEquals(1, recettes.getAllRecipes().size)
            assertEquals(1, recettes.getAlimentsForRecipe("recipe").size)
        }
        val modifiee = recette.copy(
            name = "Updated", number = 3, aliments = listOf(RecipeIngredientApi("ingredient", "food", 75.0, 2))
        )
        importeur.importAll(enveloppe(modifiee)).requireComplete()
        assertEquals("Updated" to 3, recettes.getRecipeById("recipe")?.let { it.name to it.number })
        val enBase = recettes.getAlimentsForRecipe("recipe").single()
        assertEquals(75.0 to 2, enBase.quantity to enBase.refTarget)

        // Un ingrédient refusé rend à la recette son état d'avant, ingrédients compris
        val refusee = modifiee.copy(
            name = "Invalid", aliments = listOf(RecipeIngredientApi("missing", "unknown-food", 10.0))
        )
        val journal = mutableListOf<String>()
        val suivi = ExportImportRepository.ImportProgressListener({}, { journal += it })
        assertEquals(1, importeur.importAll(enveloppe(refusee), suivi).errorCount)
        // L'élément refusé est nommé : c'est ce que montre le résultat de l'import
        assertTrue("Invalid" in journal.filter(LignesJournal::estErreur).map(LignesJournal::texte).single())
        assertEquals("Updated", recettes.getRecipeById("recipe")?.name)
        assertEquals(enBase, recettes.getAlimentsForRecipe("recipe").single())

        importeur.importAll(enveloppe(modifiee.copy(aliments = emptyList()))).requireComplete()
        assertTrue(recettes.getAlimentsForRecipe("recipe").isEmpty())
    }

    @Test
    fun alimentAbsentCiteParDeuxRecettes_creeUneSeuleFois() = runTest {
        val importeur = ExportImportRepository(
            InMemoryAnimalRepository(), foodRepository = depots.foodRepository,
            recipeRepository = depots.recipeRepository
        )
        val (r1, r2) = listOf("r1", "r2").map { id ->
            RecipeApi(id, "Recette $id", aliments = listOf(RecipeIngredientApi("ing-$id", "absent", 10.0)))
        }

        val compte = importeur.importAll(enveloppe(r1, r2)).requireComplete()

        assertEquals(2, compte.recipes)
        assertEquals(1, compte.foods)
        assertEquals(listOf("absent"), depots.foodRepository.getAllFoods().map { it.uuid })
        // Identifiants d'ingrédients conservés
        assertEquals("ing-r1", recettes.getAlimentsForRecipe("r1").single().uuid)
    }
}
