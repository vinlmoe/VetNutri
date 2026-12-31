package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ChoixConflit
import fr.vetbrain.vetnutri_mp.Sync.ConflitAffiche
import fr.vetbrain.vetnutri_mp.Sync.ConflitSync
import fr.vetbrain.vetnutri_mp.Sync.DetailConflit
import fr.vetbrain.vetnutri_mp.Sync.EtatConflit
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Un conflit à montrer, avec ses deux versions. */
data class ConflitATraiter(val conflit: ConflitSync, val titre: String, val detail: DetailConflit)

/** État de l'écran des conflits de synchronisation. */
data class EcranConflits(
        val conflits: List<ConflitATraiter> = emptyList(),
        val charge: Boolean = false,
        /** Conflit dont le choix est en cours d'enregistrement. */
        val enCours: Long? = null,
        val erreur: String? = null
)

/**
 * Conflits pas encore consultés : ceux où il faut choisir une version d'abord. L'écran suit les
 * réceptions (un collègue peut avoir modifié la fiche pendant qu'il est ouvert).
 */
class ConflitsViewModel(private val service: SynchronisationService) : ViewModel() {

    private val _ecran = MutableStateFlow(EcranConflits())
    val ecran: StateFlow<EcranConflits> = _ecran.asStateFlow()

    init {
        viewModelScope.launch {
            val nombres = service.etat.map { it.conflitsNonVus to it.conflitsADecider }
            combine(nombres, service.receptions) { n, r -> n to r }.distinctUntilChanged().collectLatest { charger() }
        }
    }

    private suspend fun charger() {
        try {
            val conflits = service.conflitsAffiches().filter { !it.conflit.vu }
                    .sortedByDescending { it.conflit.aDecider }
                    .take(MAX_CONFLITS).map { aTraiter(it) }
            _ecran.update { it.copy(conflits = conflits, charge = true) }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w("ConflitsViewModel", "Conflits non relus : ${e.message}")
            _ecran.update { it.copy(charge = true, erreur = e.message ?: translate("sync.erreur.impossible")) }
        }
    }

    private suspend fun aTraiter(c: ConflitAffiche) = ConflitATraiter(
            c.conflit, c.libelle,
            if (c.conflit.aDecider) service.detailConflit(c.conflit) else DetailConflit(EtatConflit.INFORMATION)
    )

    /** Enregistre le choix de l'utilisateur, un à la fois (voir [SynchronisationService.trancherConflit]). */
    fun trancher(conflit: ConflitSync, choix: ChoixConflit, colonnes: Set<String> = emptySet()) {
        if (_ecran.value.enCours != null) return
        _ecran.update { it.copy(enCours = conflit.id, erreur = null) }
        viewModelScope.launch {
            val erreur = service.trancherConflit(conflit, choix, colonnes)
            _ecran.update { e ->
                val restants = if (erreur != null) e.conflits else e.conflits.filterNot { it.conflit.id == conflit.id }
                e.copy(enCours = null, erreur = erreur, conflits = restants)
            }
        }
    }

    /** Conflits d'information consultés ; ceux où il faut choisir restent signalés. */
    fun marquerVus() {
        viewModelScope.launch {
            service.marquerConflitsVus()
            charger()
        }
    }

    companion object {
        /** Au-delà, la suite apparaît à mesure que les premiers sont traités. */
        const val MAX_CONFLITS = 30
    }
}
