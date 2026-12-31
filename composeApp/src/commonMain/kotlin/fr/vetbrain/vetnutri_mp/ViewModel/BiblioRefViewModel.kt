package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Service.CrossRefService
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Références bibliographiques : liste, formulaire de saisie (aussi rempli par un DOI), duplication, suppression. */
class BiblioRefViewModel(private val repository: BiblioRefRepository) : ViewModel(porteeViewModel()) {

    /** Relectures demandées (enregistrement, duplication, suppression, retour sur l'écran). */
    private val relectures = MutableStateFlow(0)

    /** Toutes les références, relues à chaque demande, par premier auteur puis par année. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val allBiblioRefs: StateFlow<List<BiblioRef>> =
            relectures
                    .flatMapLatest { repository.getAllBiblioRefs() }
                    .map { refs -> refs.sortedWith(compareBy({ Recherche.normaliser(it.firstAuthor) }, { it.year })) }
                    .stateIn(viewModelScope, PARTAGE_ECRAN, emptyList())

    private val _currentBiblioRef = MutableStateFlow(BiblioRef())
    val currentBiblioRef: StateFlow<BiblioRef> = _currentBiblioRef.asStateFlow()

    /** Vrai si [currentBiblioRef] vient de la base, faux pour une création. */
    private var existante = false

    private val _firstAuthor = mutableStateOf("")
    val firstAuthor: State<String> = _firstAuthor

    private val _year = mutableStateOf("")
    /** Année telle que tapée ; vide si elle n'est pas connue. */
    val year: State<String> = _year

    private val _completeRef = mutableStateOf("")
    val completeRef: State<String> = _completeRef

    private val _comments = mutableStateOf("")
    val comments: State<String> = _comments

    private val _bibtex = mutableStateOf("")
    val bibtex: State<String> = _bibtex

    /** Auteur, année et référence complète sont obligatoires. */
    val isValid: State<Boolean> = derivedStateOf {
        _firstAuthor.value.isNotBlank() && _year.value.isNotBlank() && _completeRef.value.isNotBlank()
    }

    private val _actionInProgress = MutableStateFlow(false)
    val actionInProgress: StateFlow<Boolean> = _actionInProgress.asStateFlow()

    private val _operationMessage = MutableStateFlow<String?>(null)
    /** Issue de la dernière opération, réussie ou non ; null : rien à montrer. */
    val operationMessage: StateFlow<String?> = _operationMessage.asStateFlow()

    private val _doiLoading = MutableStateFlow(false)
    val doiLoading: StateFlow<Boolean> = _doiLoading.asStateFlow()

    private val _doiError = MutableStateFlow("")
    val doiError: StateFlow<String> = _doiError.asStateFlow()

    /** Relit les références en base. */
    fun refreshBiblioRefs() = relectures.update { it + 1 }

    /** Ouvre le formulaire sur la référence [biblioRefId] ; introuvable, un message le dit. */
    suspend fun loadBiblioRefById(biblioRefId: String) {
        _actionInProgress.value = true
        try {
            val biblioRef = repository.getBiblioRefById(biblioRefId)
            if (biblioRef != null) {
                ouvrir(biblioRef)
                existante = true
            } else {
                _operationMessage.value = translate("biblioRef.vm.introuvable", biblioRefId)
            }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e(TAG, "Référence illisible", e)
            _operationMessage.value = translate("biblioRef.vm.erreurLecture", e.messageLisible())
        } finally {
            _actionInProgress.value = false
        }
    }

    /** Vide le formulaire pour une nouvelle référence. */
    fun initForEdit() {
        ouvrir(BiblioRef())
        existante = false
    }

    private fun ouvrir(biblioRef: BiblioRef) {
        _currentBiblioRef.value = biblioRef
        _firstAuthor.value = biblioRef.firstAuthor
        _year.value = if (biblioRef.year > ANNEE_INCONNUE) biblioRef.year.toString() else ""
        _completeRef.value = biblioRef.completeRef
        _comments.value = biblioRef.comments
        _bibtex.value = biblioRef.bibtex
    }

    fun updateFirstAuthor(value: String) {
        _firstAuthor.value = value
    }

    /** Garde l'année tapée si elle n'a que des chiffres. */
    fun updateYear(value: String) {
        if (value.all { it.isDigit() }) _year.value = value
    }

    fun updateCompleteRef(value: String) {
        _completeRef.value = value
    }

    fun updateComments(value: String) {
        _comments.value = value
    }

    /** Remplit auteur, année et référence complète d'après un [doi] (service CrossRef). */
    fun importFromDoi(doi: String) {
        if (doi.isBlank()) return
        viewModelScope.launch {
            _doiLoading.value = true
            _doiError.value = ""
            try {
                val fiche = CrossRefService.importDoi(doi)
                _firstAuthor.value = fiche.firstAuthor
                if (fiche.year > 0) _year.value = fiche.year.toString()
                _completeRef.value = fiche.completeRef
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.w(TAG, "DOI non résolu", e)
                _doiError.value = translate("biblioRef.doiIntrouvable")
            } finally {
                _doiLoading.value = false
            }
        }
    }

    fun clearDoiError() {
        _doiError.value = ""
    }

    /** Enregistre la saisie, puis appelle [onSaved] ; après un échec, la saisie reste à l'écran. */
    fun saveBiblioRef(onSaved: () -> Unit = {}) {
        if (!isValid.value) return
        val saisie = _currentBiblioRef.value.copy(
                firstAuthor = _firstAuthor.value,
                year = _year.value.toIntOrNull() ?: ANNEE_INCONNUE,
                completeRef = _completeRef.value,
                comments = _comments.value,
                bibtex = _bibtex.value,
                consistent = 1 // saisie par l'utilisateur : supposée cohérente
        )
        val message = if (existante) "biblioRef.vm.modifiee" else "biblioRef.vm.ajoutee"
        lancerEcriture {
            repository.insertBiblioRef(saisie) // remplace la référence de même identifiant
            refreshBiblioRefs()
            initForEdit()
            _operationMessage.value = translate(message)
            onSaved()
        }
    }

    /** Enregistre une copie de [biblioRef], marquée « (copie) » sur l'auteur. */
    fun saveBiblioRefDuplicated(biblioRef: BiblioRef) = lancerEcriture {
        repository.insertBiblioRef(
                biblioRef.copy(uuid = genUUID(), firstAuthor = biblioRef.firstAuthor + translate("general.copySuffix"))
        )
        refreshBiblioRefs()
        _operationMessage.value = translate("biblioRef.vm.dupliquee")
    }

    /** Supprime [biblioRef], et vide le formulaire s'il la montrait. */
    fun deleteBiblioRef(biblioRef: BiblioRef) = lancerEcriture {
        repository.deleteBiblioRef(biblioRef)
        refreshBiblioRefs()
        _operationMessage.value = translate("biblioRef.vm.supprimee")
        if (_currentBiblioRef.value.uuid == biblioRef.uuid) initForEdit()
    }

    /** Lance [ecriture] en affichant l'opération en cours ; un échec s'affiche dans [operationMessage]. */
    private fun lancerEcriture(ecriture: suspend () -> Unit) {
        _actionInProgress.value = true
        viewModelScope.launch {
            try {
                ecriture()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(TAG, "Bibliographie non enregistrée", e)
                _operationMessage.value = translate("commun.erreurDetail", e.messageLisible())
            } finally {
                _actionInProgress.value = false
            }
        }
    }

    fun clearOperationMessage() {
        _operationMessage.value = null
    }

    private companion object {
        const val TAG = "BiblioRefViewModel"

        /** Année d'une référence qui n'en a pas ([BiblioRef.year] par défaut). */
        const val ANNEE_INCONNUE = 1800
    }
}
