package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Ajout en une fois de références bibliographiques existantes à un lot d'aliments (depuis les paramètres). */
class BulkAddBiblioToFoodsViewModel(
        private val foodRepository: FoodRepository,
        private val biblioRefRepository: BiblioRefRepository
) : ViewModel(porteeViewModel()) {
    val allFoods: StateFlow<List<AlimentEv>> =
            foodRepository.observeAllFoods().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _availableBiblioRefs = MutableStateFlow<List<BiblioRef>>(emptyList())
    val availableBiblioRefs: StateFlow<List<BiblioRef>> = _availableBiblioRefs.asStateFlow()

    private val _selectedBiblioRefIds = MutableStateFlow<Set<String>>(emptySet())
    val selectedBiblioRefIds: StateFlow<Set<String>> = _selectedBiblioRefIds.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val _error = MutableStateFlow("")
    val error: StateFlow<String> = _error.asStateFlow()

    private val _resultMessage = MutableStateFlow<String?>(null)
    val resultMessage: StateFlow<String?> = _resultMessage.asStateFlow()

    init {
        viewModelScope.launch {
            avecErreurAffichee("biblioAliments.erreurLecture") {
                _availableBiblioRefs.value = biblioRefRepository.getAllBiblioRefs().first()
            }
        }
    }

    /** Coche ou décoche la référence [uuid]. */
    fun toggleBiblioRef(uuid: String) =
            _selectedBiblioRefIds.update { if (uuid in it) it - uuid else it + uuid }

    /** Le résultat ou l'erreur affichés ont été lus. */
    fun clearMessages() {
        _resultMessage.value = null
        _error.value = ""
    }

    /** Ajoute les références cochées aux aliments [foodUuids], qui gardent celles qu'ils ont déjà. */
    fun applyToFoods(foodUuids: List<String>) {
        val references = _availableBiblioRefs.value.filter { it.uuid in _selectedBiblioRefIds.value }
        if (foodUuids.isEmpty() || references.isEmpty()) return
        viewModelScope.launch {
            _loading.value = true
            _error.value = ""
            avecErreurAffichee("biblioAliments.erreurAjout") {
                _resultMessage.value = translate("biblioAliments.ajoutee", "${ajouter(references, foodUuids)}")
            }
            _loading.value = false
        }
    }

    /** Nombre d'aliments complétés. */
    private suspend fun ajouter(references: List<BiblioRef>, foodUuids: List<String>): Int {
        foodRepository.beginBatch()
        try {
            // Un par un : la lecture groupée omet les espèces, que l'enregistrement effacerait alors
            return foodUuids.count { uuid ->
                val aliment = foodRepository.getFood(uuid) ?: return@count false
                foodRepository.updateFood(
                        aliment.copy(biblioRefs = (aliment.biblioRefs + references).distinctBy { it.uuid })
                )
                true
            }
        } finally {
            foodRepository.endBatch()
        }
    }

    private suspend fun avecErreurAffichee(cleErreur: String, action: suspend () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e("BulkAddBiblioToFoodsViewModel", cleErreur, e)
            _error.value = translate(cleErreur, e.messageLisible())
        }
    }
}
