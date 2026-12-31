package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * ViewModel dont chaque [action] appelle un service du serveur. [fournisseur] donne le service [S] de
 * la session, null sans compte connecté ; [journal] nomme l'écran dans les journaux.
 */
abstract class ServeurViewModel<S : Any, E>(
        initial: E,
        private val journal: String,
        private val fournisseur: suspend () -> S?,
        dispatcher: CoroutineDispatcher
) : ViewModel(porteeViewModel(dispatcher)) {
    protected val _ecran: MutableStateFlow<E> = MutableStateFlow(initial)
    val ecran: StateFlow<E> = _ecran.asStateFlow()

    /** Écran quand aucun compte n'est connecté. */
    protected open fun E.indisponible(): E = this

    /** Écran au début d'une action : chargement montré, messages effacés. */
    protected abstract fun E.enCours(): E

    /** Écran après l'échec [e] d'une action. */
    protected abstract fun E.echec(e: Exception): E

    /** Écran à la fin d'une action, réussie ou non. */
    protected abstract fun E.termine(): E

    /** Exécute [bloc] avec le service de la session ; son échec est montré par l'écran ([echec]). */
    protected fun action(bloc: suspend (S) -> Unit): Job = viewModelScope.launch {
        val service = lireOuNull(journal, "Service indisponible") { fournisseur() }
        if (service == null) {
            _ecran.update { it.indisponible() }
            return@launch
        }
        _ecran.update { it.enCours() }
        try {
            bloc(service)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w(journal, "Action refusée : ${e.message}")
            _ecran.update { it.echec(e) }
        } finally {
            _ecran.update { it.termine() }
        }
    }

    /** Tâche déjà finie : l'action demandée n'a rien à faire. */
    protected fun rienAFaire(): Job = Job().apply { complete() }
}
