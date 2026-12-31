package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AlimentRecette
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.Recette
import fr.vetbrain.vetnutri_mp.DataBase.AlimentRecetteEntity
import fr.vetbrain.vetnutri_mp.DataBase.FoodDao
import fr.vetbrain.vetnutri_mp.DataBase.FoodEntity
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toAlimentEv
import fr.vetbrain.vetnutri_mp.DataBase.RecetteEntity
import fr.vetbrain.vetnutri_mp.DataBase.RecipeDao
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlinx.coroutines.withContext

/** Implémentation Room de [RecipeRepository]. */
class DatabaseRecipeRepository(private val recipeDao: RecipeDao, private val foodDao: FoodDao) : RecipeRepository {

    override suspend fun importRecipe(recipe: Recette) = withContext(AppDispatchers.IO) {
        recipeDao.importRecipe(
            RecetteEntity(recipe.uuid, recipe.name, recipe.number, recipe.espece, recipe.description),
            recipe.aliments.map {
                AlimentRecetteEntity(
                    uuid = it.uuid.ifBlank { genUUID() },
                    refAlimUnif = it.refAlimUnif,
                    refRecipe = recipe.uuid,
                    quantity = it.quantity,
                    refTarget = it.refTarget
                )
            }
        )
    }

    override suspend fun createRecipe(name: String, espece: String?, description: String?): Ration =
        withContext(AppDispatchers.IO) {
            val recette = RecetteEntity(genUUID(), name, number = 1, espece, description)
            recipeDao.insertRecipe(recette)
            recette.versRation(emptyList())
        }

    override suspend fun getAllRecipes(): List<Ration> = withContext(AppDispatchers.IO) {
        val lignes = recipeDao.getAllAlimentsRecettes()
        val fiches = parLots(lignes.map { it.refAlimUnif }) { foodDao.getFoodsByIds(it) }.associateBy { it.uuid }
        val parRecette = lignes.groupBy { it.refRecipe }
        recipeDao.getAllRecipes().map { it.versRation(parRecette[it.uuid].orEmpty(), fiches) }
    }

    override suspend fun getAllRecipesAsRecette(): List<Recette> = withContext(AppDispatchers.IO) {
        val parRecette = recipeDao.getAllAlimentsRecettes().groupBy { it.refRecipe }
        recipeDao.getAllRecipes().map { r ->
            val aliments = parRecette[r.uuid].orEmpty().mapTo(mutableListOf()) {
                AlimentRecette(it.uuid, it.refAlimUnif, it.refRecipe, it.quantity, it.refTarget)
            }
            Recette(r.uuid, r.name, r.number, r.espece, r.description, aliments)
        }
    }

    override suspend fun getRecipeById(uuid: String): Ration? = withContext(AppDispatchers.IO) {
        recipeDao.getRecipeById(uuid)?.versRation(recipeDao.getAlimentsForRecipe(uuid))
    }

    override suspend fun addAliments(recipeId: String, aliments: List<AlimentRation>) =
        withContext(AppDispatchers.IO) { aliments.versLignes(recipeId).forEach { recipeDao.insertAlimentRecette(it) } }

    override suspend fun replaceAliments(recipeId: String, aliments: List<AlimentRation>) =
        withContext(AppDispatchers.IO) {
            recipeDao.getRecipeById(recipeId)?.let { recipeDao.importRecipe(it, aliments.versLignes(recipeId)) } ?: Unit
        }

    override suspend fun renameRecipe(recipeId: String, newName: String) = withContext(AppDispatchers.IO) {
        recipeDao.getRecipeById(recipeId)?.let { recipeDao.updateRecipe(it.copy(name = newName)) } ?: Unit
    }

    override suspend fun cloneRecipe(recipeId: String): Ration? = withContext(AppDispatchers.IO) {
        val source = recipeDao.getRecipeById(recipeId) ?: return@withContext null
        val copie = source.copy(uuid = genUUID(), name = source.name.orEmpty() + translate("general.copySuffix"))
        val lignes = recipeDao.getAlimentsForRecipe(recipeId).map { it.copy(uuid = genUUID(), refRecipe = copie.uuid) }
        recipeDao.importRecipe(copie, lignes)
        copie.versRation(lignes)
    }

    override suspend fun deleteRecipe(recipeId: String) = withContext(AppDispatchers.IO) {
        recipeDao.getRecipeById(recipeId)?.let { recipeDao.deleteRecipe(it) } ?: Unit
    }

    private fun List<AlimentRation>.versLignes(recipeId: String): List<AlimentRecetteEntity> = map {
        AlimentRecetteEntity(genUUID(), it.refAlimUnif ?: it.uuidUnif, recipeId, it.quantite, it.refTarget ?: 0)
    }

    /** Recette vue comme une ration ; ses lignes ont un identifiant neuf et leur fiche si elle est dans [fiches]. */
    private fun RecetteEntity.versRation(
        lignes: List<AlimentRecetteEntity>,
        fiches: Map<String, FoodEntity> = emptyMap()
    ) = Ration(
        uuid = uuid,
        name = name.orEmpty(),
        number = number,
        espece = espece,
        recette = true,
        description = description.orEmpty(),
        alimentMutableList = lignes.mapTo(mutableListOf()) {
            AlimentRation(
                uuidUnif = it.refAlimUnif,
                quantite = it.quantity,
                aliment = fiches[it.refAlimUnif]?.toAlimentEv(),
                refAlimUnif = it.refAlimUnif,
                refTarget = it.refTarget
            )
        }
    )
}
