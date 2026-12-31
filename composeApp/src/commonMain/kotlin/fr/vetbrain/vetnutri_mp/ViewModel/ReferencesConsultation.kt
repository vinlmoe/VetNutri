package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Repository.ConsultationRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Référentiels nutritionnels et mots-clés proposés dans les consultations de la fiche animal.
 * Détenu par [AnimalDetailViewModel], qui en expose l'état et lui délègue les chargements.
 */
internal class ReferencesConsultation(
        private val referenceRepository: ReferenceEvRepositoryInterface,
        private val consultationRepository: ConsultationRepository,
        private val scope: CoroutineScope
) {
    private val _availableReferences = MutableStateFlow<List<ReferenceEv>>(emptyList())
    val availableReferences: StateFlow<List<ReferenceEv>> = _availableReferences.asStateFlow()

    private val _availableKeywords = MutableStateFlow<List<ConsultationKeyword>>(emptyList())
    val availableKeywords: StateFlow<List<ConsultationKeyword>> = _availableKeywords.asStateFlow()

    /** Charge tous les référentiels (le filtrage par espèce est fait par les écrans). */
    fun chargerReferencesDisponibles() {
        scope.launch {
            try {
                _availableReferences.value = referenceRepository.getAllReferenceEv()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(TAG, "Référentiels illisibles", e)
                _availableReferences.value = emptyList()
            }
        }
    }

    /** Charge les mots-clés déjà employés, proposés à la saisie. */
    fun chargerMotsClesConsultation() {
        scope.launch {
            try {
                _availableKeywords.value = consultationRepository.getAllKeywords()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(TAG, "Mots-clés illisibles", e)
                _availableKeywords.value = emptyList()
            }
        }
    }

    /** Ajoute un mot-clé s'il n'existe pas déjà (comparaison insensible à la casse). */
    fun ajouterMotCleConsultation(keyword: ConsultationKeyword) {
        scope.lancerEcriture {
            if (_availableKeywords.value.none { it.label.equals(keyword.label, ignoreCase = true) }) {
                consultationRepository.saveKeyword(keyword)
                _availableKeywords.value = consultationRepository.getAllKeywords()
            }
        }
    }

    private companion object {
        const val TAG = "ReferencesConsultation"
    }
}
