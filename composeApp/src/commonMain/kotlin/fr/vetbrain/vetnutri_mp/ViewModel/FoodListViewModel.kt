package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Repository.toAlimentEv
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/** Liste des aliments, sans leurs valeurs nutritionnelles ; le filtrage est fait par `FoodSearchComponent`. */
class FoodListViewModel(private val foodRepository: FoodRepository) : ViewModel(porteeViewModel()) {
    private val _allFoods = MutableStateFlow<List<AlimentEv>>(emptyList())
    /** Tous les aliments, tenus à jour par le dépôt. */
    val allFoods: StateFlow<List<AlimentEv>> = _allFoods.asStateFlow()

    private val _filters = MutableStateFlow(FoodSearchFilters())
    /** Recherche en cours, retrouvée au retour d'une fiche. */
    val filters: StateFlow<FoodSearchFilters> = _filters.asStateFlow()

    init {
        foodRepository.observeAllFoods().onEach { _allFoods.value = it }.launchIn(viewModelScope)
    }

    /** Relit la liste en base : une synchronisation y écrit sans passer par le dépôt. */
    fun loadFoods() {
        viewModelScope.launch {
            try {
                _allFoods.value = foodRepository.getAllFoodsLight().map { it.toAlimentEv() }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("FoodListViewModel", "Liste des aliments illisible", e)
            }
        }
    }

    /** Change la recherche ; la liste n'est pas filtrée par groupe d'aliments. */
    fun setFilters(filters: FoodSearchFilters) {
        _filters.value = filters.copy(selectedFoodGroup = null)
    }

    /** Supprime [food] ; le dépôt met la liste à jour, ou refuse si une ration ou une recette l'utilise. */
    fun deleteFood(food: AlimentEv) {
        viewModelScope.lancerEcriture("multiration.erreur.suppression") { foodRepository.deleteFood(food.uuid) }
    }

    /** Valeurs des nutriments demandés, par aliment. */
    suspend fun loadNutrientsForFoods(
        foodUuids: List<String>,
        nutrients: List<Nutrient>
    ): Map<String, Map<Nutrient, Double>> = foodRepository.loadNutrientsForFoods(foodUuids, nutrients)
}
