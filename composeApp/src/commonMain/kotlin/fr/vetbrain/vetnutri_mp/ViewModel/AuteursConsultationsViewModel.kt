package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Compte.AuteursConsultation
import fr.vetbrain.vetnutri_mp.Compte.ServiceAuteurs
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Auteurs des consultations d'un animal (créée par, modifiée par), lus sur le serveur. Sans
 * compte, sans espace ou en cas d'échec, la carte reste vide : c'est une information, jamais un
 * blocage de la fiche.
 */
class AuteursConsultationsViewModel(
        private val fournisseur: suspend () -> ServiceAuteurs?,
        private val animalId: String,
        dispatcher: CoroutineDispatcher = AppDispatchers.Main
) : ViewModel(porteeViewModel(dispatcher)) {
    private val _auteurs = MutableStateFlow<Map<String, AuteursConsultation>>(emptyMap())
    val auteurs: StateFlow<Map<String, AuteursConsultation>> = _auteurs.asStateFlow()

    /** Relit les auteurs (ouverture de la fiche, consultation ajoutée ou enregistrée). */
    fun charger(): Job = viewModelScope.launch {
        lireOuNull("Auteurs", "Auteurs des consultations illisibles") { fournisseur()?.auteursConsultations(animalId) }
                ?.let { _auteurs.value = it }
    }
}
