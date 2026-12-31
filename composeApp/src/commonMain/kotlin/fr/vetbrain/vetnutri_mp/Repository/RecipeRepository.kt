package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.Recette

/**
 * Recettes enregistrées (listes d'aliments réutilisables), indépendantes de toute consultation. L'application
 * les manipule comme des [Ration] ; l'export et l'import, comme des [Recette]. Implémentation Room :
 * [DatabaseRecipeRepository].
 */
interface RecipeRepository {
    /** Crée ou remplace une recette et ses ingrédients, en gardant leurs identifiants. */
    suspend fun importRecipe(recipe: Recette)

    /** Crée une recette vide. */
    suspend fun createRecipe(name: String, espece: String?, description: String?): Ration

    /** Recettes dont chaque ligne porte la fiche de son aliment, sans ses valeurs nutritionnelles. */
    suspend fun getAllRecipes(): List<Ration>

    suspend fun getAllRecipesAsRecette(): List<Recette>

    /** Recette sans les fiches de ses aliments, chargées quand elle est appliquée ; null si introuvable. */
    suspend fun getRecipeById(uuid: String): Ration?

    suspend fun addAliments(recipeId: String, aliments: List<AlimentRation>)

    /** Remplace les ingrédients ; sans effet si la recette n'existe pas. */
    suspend fun replaceAliments(recipeId: String, aliments: List<AlimentRation>)

    suspend fun renameRecipe(recipeId: String, newName: String)

    /** Copie une recette et ses ingrédients sous un nouvel identifiant ; null si introuvable. */
    suspend fun cloneRecipe(recipeId: String): Ration?

    suspend fun deleteRecipe(recipeId: String)
}
