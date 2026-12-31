package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Repository.RecipeRepository
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/** Recettes : liste avec recherche, et édition d'une recette (rien n'est écrit avant [saveRecipe]). */
class RecipeEditViewModel(
    private val recipeRepository: RecipeRepository,
    private val foodRepository: FoodRepository
) : ViewModel(porteeViewModel()) {
    private val _recipes = mutableStateListOf<Ration>()
    val recipes: List<Ration> = _recipes

    private val _isLoading = mutableStateOf(false)
    val isLoading: State<Boolean> = _isLoading

    private val _isEditMode = mutableStateOf(false)
    val isEditMode: State<Boolean> = _isEditMode

    private val _editingRecipe = mutableStateOf<Ration?>(null)
    /** Recette ouverte, telle qu'enregistrée ; null pour une nouvelle recette. */
    val editingRecipe: State<Ration?> = _editingRecipe

    private val _newRecipeName = mutableStateOf("")
    val newRecipeName: State<String> = _newRecipeName

    private val _selectedIngredients = mutableStateListOf<AlimentRation>()
    val selectedIngredients: List<AlimentRation> = _selectedIngredients

    private val _searchQuery = mutableStateOf("")
    val searchQuery: State<String> = _searchQuery

    private val _message = mutableStateOf<String?>(null)
    val message: State<String?> = _message

    /** Vrai si [message] annonce un échec (couleur de la carte). */
    var messageErreur by mutableStateOf(false)
        private set

    private val _showDeleteConfirmation = mutableStateOf<Ration?>(null)
    /** Recette dont la suppression est à confirmer. */
    val showDeleteConfirmation: State<Ration?> = _showDeleteConfirmation

    private val _showSaveConfirmation = mutableStateOf(false)
    val showSaveConfirmation: State<Boolean> = _showSaveConfirmation

    init {
        viewModelScope.launch { relireRecettes() }
    }

    private fun annoncer(texte: String, erreur: Boolean) {
        messageErreur = erreur
        _message.value = texte
    }

    private suspend fun relireRecettes() = avecChargement("recipe.error.load") {
        val relues = recipeRepository.getAllRecipes()
        _recipes.clear()
        _recipes.addAll(relues)
    }

    /** Exécute [action] en affichant le chargement ; un échec s'affiche avec le texte [cleErreur]. */
    private suspend fun avecChargement(cleErreur: String, action: suspend () -> Unit) {
        _isLoading.value = true
        try {
            action()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e("RecipeEditViewModel", cleErreur, e)
            annoncer(translate(cleErreur, e.messageLisible()), erreur = true)
        } finally {
            _isLoading.value = false
        }
    }

    /** Lance [ecriture], puis relit la liste. */
    private fun ecrire(cleErreur: String, ecriture: suspend () -> Unit) {
        viewModelScope.launch {
            avecChargement(cleErreur, ecriture)
            relireRecettes()
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /** Recettes dont le nom ou les aliments contiennent tous les mots cherchés. */
    fun getFilteredRecipes(): List<Ration> {
        val mots = Recherche.mots(_searchQuery.value)
        if (mots.isEmpty()) return _recipes
        return _recipes.filter { recipe ->
            val noms = recipe.alimentMutableList.map { it.aliment?.nom }
            Recherche.correspond(mots, Recherche.indexer(recipe.name, *noms.toTypedArray()))
        }
    }

    /** Ouvre [recipe] pour la modifier. */
    fun startEditingRecipe(recipe: Ration) = ouvrir(recipe)

    /** Ouvre une recette vide. */
    fun startCreatingRecipe() = ouvrir(null)

    private fun ouvrir(recipe: Ration?) {
        remplirSaisie(recipe)
        _isEditMode.value = true
    }

    /** Referme la recette sans l'enregistrer. */
    fun cancelEditing() {
        remplirSaisie(null)
        _isEditMode.value = false
    }

    private fun remplirSaisie(recipe: Ration?) {
        _editingRecipe.value = recipe
        _newRecipeName.value = recipe?.name.orEmpty()
        _selectedIngredients.clear()
        _selectedIngredients.addAll(recipe?.alimentMutableList.orEmpty())
    }

    fun updateRecipeName(name: String) {
        _newRecipeName.value = name
    }

    /** Ajoute [quantite] grammes d'[aliment] à la recette ; un aliment n'y figure qu'une fois. */
    fun addAliment(aliment: AlimentEv, quantite: Double) {
        if (_selectedIngredients.any { it.refAlimUnif == aliment.uuid }) {
            annoncer(translate("recipe.error.alimentAlreadyAdded"), erreur = true)
            return
        }
        _selectedIngredients.add(
            AlimentRation(
                uuidUnif = aliment.uuid,
                quantite = quantite,
                aliment = aliment,
                refAlimUnif = aliment.uuid,
                refTarget = 0
            )
        )
    }

    fun removeAlimentFromRecipe(alimentRation: AlimentRation) {
        _selectedIngredients.remove(alimentRation)
    }

    /** Change la quantité d'un aliment ; un texte qui n'est pas un nombre positif est ignoré. */
    fun updateAlimentQuantity(alimentRation: AlimentRation, newQuantity: String) {
        val quantite = newQuantity.toDoubleOrNull()?.takeIf { it > 0 } ?: return
        val index = _selectedIngredients.indexOf(alimentRation)
        if (index >= 0) _selectedIngredients[index] = alimentRation.copy(quantite = quantite)
    }

    /** Enregistre la recette ouverte, nouvelle ou modifiée, puis la referme ; après un échec, elle reste ouverte. */
    fun saveRecipe() {
        val nom = _newRecipeName.value
        val aliments = _selectedIngredients.toList()
        val manque = when {
            nom.isBlank() -> "recipe.error.nameRequired"
            aliments.isEmpty() -> "recipe.error.ingredientRequired"
            else -> null
        }
        if (manque != null) {
            annoncer(translate(manque), erreur = true)
            return
        }
        if (_isLoading.value) return // un enregistrement est déjà en cours
        _isLoading.value = true
        ecrire("commun.erreurEnregistrementDetail") {
            val existante = _editingRecipe.value
            if (existante != null) {
                recipeRepository.renameRecipe(existante.uuid, nom)
                recipeRepository.replaceAliments(existante.uuid, aliments)
                annoncer(translate("recipe.success.updated"), erreur = false)
            } else {
                val nouvelle = recipeRepository.createRecipe(name = nom, espece = Espece.CHIEN.name, description = "")
                recipeRepository.addAliments(nouvelle.uuid, aliments)
                annoncer(translate("recipe.success.created"), erreur = false)
            }
            cancelEditing()
        }
    }

    /** Supprime [recipe]. */
    fun deleteRecipe(recipe: Ration) = ecrire("recipe.error.delete") {
        recipeRepository.deleteRecipe(recipe.uuid)
        annoncer(translate("recipe.success.deleted"), erreur = false)
    }

    /** Enregistre une copie de [recipe]. */
    fun duplicateRecipe(recipe: Ration) = ecrire("recipe.error.duplicateDetail") {
        val copie = recipeRepository.cloneRecipe(recipe.uuid)
        val cle = if (copie != null) "recipe.success.duplicated" else "recipe.error.duplicate"
        annoncer(translate(cle), erreur = copie == null)
    }

    fun showDeleteConfirmation(recipe: Ration) {
        _showDeleteConfirmation.value = recipe
    }

    fun hideDeleteConfirmation() {
        _showDeleteConfirmation.value = null
    }

    fun showSaveConfirmation() {
        _showSaveConfirmation.value = true
    }

    fun hideSaveConfirmation() {
        _showSaveConfirmation.value = false
    }

    fun clearMessage() {
        _message.value = null
    }

    /** Vrai si la recette a un nom et au moins un aliment. */
    fun canSaveRecipe(): Boolean = _newRecipeName.value.isNotBlank() && _selectedIngredients.isNotEmpty()

    /** Aliments à proposer, tenus à jour par le dépôt. */
    fun observeAllFoods(): Flow<List<AlimentEv>> = foodRepository.observeAllFoods()
}
