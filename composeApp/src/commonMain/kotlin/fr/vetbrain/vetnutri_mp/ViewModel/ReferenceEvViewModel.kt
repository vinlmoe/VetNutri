package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Liste des référentiels nutritionnels : lecture, duplication, suppression.
 * L'édition est dans [NewReferenceEvViewModel].
 */
class ReferenceEvViewModel(private val repository: ReferenceEvRepositoryInterface) : ViewModel() {
    private val _allReferences = MutableStateFlow<List<ReferenceEv>>(emptyList())
    val allReferences: StateFlow<List<ReferenceEv>> = _allReferences.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    init {
        loadAllReferences()
    }

    /** Relit tous les référentiels. */
    fun loadAllReferences() {
        viewModelScope.launch {
            avecChargement(LocalizationKeys.Reference.VM_LOAD_ALL_ERROR_FORMAT) {
                _allReferences.value = repository.getAllReferenceEv()
            }
        }
    }

    /** Supprime un référentiel ; un échec est montré à l'utilisateur. */
    suspend fun deleteReference(referenceId: String) =
        avecChargement("reference.vm.deleteErrorFormat") {
            repository.delete(referenceId)
            loadAllReferences()
        }

    /** Copie [source] sous un nouvel identifiant ; équations et publications sont citées, pas dupliquées. */
    suspend fun duplicateReference(source: ReferenceEv) =
        avecChargement("reference.vm.duplicateErrorFormat") {
            val copie = source.deepCopy(uuid = genUUID())
            copie.nom = source.nom + translate("general.copySuffix")
            if (repository.create(copie)) loadAllReferences()
            else UserErrors.report(translate("reference.vm.duplicateError"))
        }

    /** Exécute [action] en affichant le chargement ; un échec est signalé avec le texte [cleErreur]. */
    private suspend fun avecChargement(cleErreur: String, action: suspend () -> Unit) {
        _loading.value = true
        try {
            action()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            signaler(cleErreur, e)
        } finally {
            _loading.value = false
        }
    }

    /** Un refus du serveur (version web) est déjà montré par l'enregistrement en ligne. */
    private fun signaler(cle: String, e: Exception) {
        AppLog.w("ReferenceEvViewModel", e.message ?: "Erreur", e)
        if (e !is SyncException) {
            UserErrors.report(translate(cle, e.message ?: translate(LocalizationKeys.General.UNKNOWN_ERROR)))
        }
    }
}
