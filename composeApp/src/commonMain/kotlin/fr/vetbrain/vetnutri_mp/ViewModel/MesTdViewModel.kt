package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.AccesPublics.AccesVisite
import fr.vetbrain.vetnutri_mp.AccesPublics.CodeSaisi
import fr.vetbrain.vetnutri_mp.AccesPublics.FicheDAcces
import fr.vetbrain.vetnutri_mp.AccesPublics.FicheVisitee
import fr.vetbrain.vetnutri_mp.AccesPublics.ServiceAccesPublics
import fr.vetbrain.vetnutri_mp.AccesPublics.codeSaisi
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Onglet « Mes TD » d'un étudiant connecté : le TD ouvert par son code. */
data class EcranMesTd(
    val saisie: String = "",
    val code: CodeSaisi? = null,
    val td: AccesVisite? = null,
    val enCours: Boolean = false,
    /** Fiche en cours de copie. */
    val copie: String? = null,
    val erreur: String? = null
)

/** Travaux dirigés d'un étudiant qui a un compte : il ouvre le code donné par l'enseignant et copie les fiches. */
class MesTdViewModel(
    private val fournisseur: suspend () -> ServiceAccesPublics?,
    dispatcher: CoroutineDispatcher = AppDispatchers.Main
) : ViewModel(porteeViewModel(dispatcher)) {
    private val _ecran = MutableStateFlow(EcranMesTd())
    val ecran: StateFlow<EcranMesTd> = _ecran.asStateFlow()

    fun saisir(texte: String) = _ecran.update { it.copy(saisie = texte.take(200)) }

    /** Ouvre le TD du code, ou du lien, saisi. */
    fun ouvrir(texte: String = _ecran.value.saisie): Job? {
        val code = codeSaisi(texte)
        _ecran.update { it.copy(saisie = code?.lisible ?: texte) }
        if (code == null) {
            _ecran.update { it.copy(erreur = translate("tp.code.invalide")) }
            return null
        }
        return agir { service ->
            val td = service.ouvrir(code.code)
            _ecran.update { it.copy(code = code, td = td) }
        }
    }

    /** Lit [fiche] et la donne à [importer], qui la range dans l'espace ouvert puis appelle [copieFinie]. */
    fun copier(fiche: FicheDAcces, importer: (FicheVisitee) -> Unit): Job? {
        val code = _ecran.value.code ?: return null
        if (_ecran.value.copie != null) return null
        return agir { service ->
            val lue = service.lireFiche(code.code, fiche.id)
            _ecran.update { it.copy(copie = fiche.id) }
            importer(lue)
        }
    }

    fun copieFinie(erreur: String?) = _ecran.update { it.copy(copie = null, erreur = erreur) }

    private fun agir(bloc: suspend (ServiceAccesPublics) -> Unit): Job? {
        if (_ecran.value.enCours) return null
        _ecran.update { it.copy(enCours = true, erreur = null) }
        return viewModelScope.launch {
            try {
                bloc(fournisseur() ?: throw IllegalStateException(translate("cas.sansCompte")))
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                _ecran.update { it.copy(erreur = e.messageLisible()) }
            } finally {
                _ecran.update { it.copy(enCours = false) }
            }
        }
    }
}
