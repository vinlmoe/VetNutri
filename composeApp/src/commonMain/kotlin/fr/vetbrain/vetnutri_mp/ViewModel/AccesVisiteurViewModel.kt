package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.AccesPublics.AccesVisite
import fr.vetbrain.vetnutri_mp.AccesPublics.CodeSaisi
import fr.vetbrain.vetnutri_mp.AccesPublics.FicheDAcces
import fr.vetbrain.vetnutri_mp.AccesPublics.LecteurAccesPublic
import fr.vetbrain.vetnutri_mp.AccesPublics.codeSaisi
import fr.vetbrain.vetnutri_mp.EnLigne.DonneesVisiteur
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

/**
 * Fiche ouverte par un visiteur, sur ses propres données en mémoire ; [numero] : 0 si le serveur n'en donne pas.
 * [corrige] : le corrigé gardé à part, une fois montré par l'enseignant.
 */
data class FicheDuVisiteur(
    val id: String,
    val numero: Int,
    val titre: String,
    val donnees: DonneesVisiteur,
    val corrige: DonneesVisiteur? = null
)

/** État de la page d'un visiteur : l'accès ouvert, puis la fiche lue. */
data class EcranVisiteur(
    val code: String? = null,
    val acces: AccesVisite? = null,
    val fiche: FicheDuVisiteur? = null,
    /** Lecture de l'accès en cours. */
    val chargement: Boolean = false,
    /** Fiche en cours d'ouverture. */
    val ouverture: String? = null,
    val erreur: String? = null
)

/**
 * Page d'un visiteur sans compte : un code ouvre un accès, dont les fiches se lisent une à une ; un code
 * suivi d'un numéro (QR code d'un livre) ouvre directement cette fiche. Ne
 * reçoit que le [lecteur] des accès publics : rien d'autre de l'application ni du compte.
 */
class AccesVisiteurViewModel(
    private val lecteur: LecteurAccesPublic,
    /** Code ouvert, et numéro de la fiche lue, à garder dans l'adresse (elle se recharge et se met en favori). */
    private val onCode: (String) -> Unit = {},
    dispatcher: CoroutineDispatcher = AppDispatchers.Main
) : ViewModel(porteeViewModel(dispatcher)) {
    private val _ecran = MutableStateFlow(EcranVisiteur())
    val ecran: StateFlow<EcranVisiteur> = _ecran.asStateFlow()

    /** Ouvre l'accès du code tapé, ou du lien collé, dans [texte] ; et la fiche qu'il désigne. */
    fun ouvrir(texte: String): Job? {
        val saisi = codeSaisi(texte)
        if (saisi == null) {
            _ecran.update { it.copy(erreur = translate("tp.code.invalide")) }
            return null
        }
        _ecran.update { it.copy(chargement = true, erreur = null) }
        return viewModelScope.launch {
            try {
                val acces = lecteur.ouvrir(saisi.code)
                val ouvert = EcranVisiteur(code = saisi.code, acces = acces)
                _ecran.value = if (saisi.numero == null) ouvert else ouvert.avecLaFiche(saisi.code, saisi.numero)
                noterLAdresse()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                _ecran.update { it.copy(chargement = false, erreur = e.messageLisible()) }
            }
        }
    }

    /** Ouvre la fiche [numero] désignée par le lien ; à défaut, la liste des fiches et la raison. */
    private suspend fun EcranVisiteur.avecLaFiche(code: String, numero: Int): EcranVisiteur {
        val fiche = acces?.files?.firstOrNull { it.number == numero }
            ?: return copy(erreur = translate("tp.visite.numero.absent", numero.toString()))
        return try {
            copy(fiche = lire(code, fiche))
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            copy(erreur = e.messageLisible())
        }
    }

    /** Lit [fiche] et la prépare dans des données en mémoire. */
    private suspend fun lire(code: String, fiche: FicheDAcces): FicheDuVisiteur {
        val lue = lecteur.fiche(code, fiche.id)
        val corrige = lue.correction?.let { DonneesVisiteur.ouvrir(it) }
        return FicheDuVisiteur(lue.id, fiche.number, lue.title, DonneesVisiteur.ouvrir(lue.content), corrige)
    }

    /** Une seule ouverture à la fois. */
    fun ouvrirFiche(fiche: FicheDAcces): Job? {
        val e = _ecran.value
        val code = e.code ?: return null
        if (e.ouverture != null) return null
        _ecran.update { it.copy(ouverture = fiche.id, erreur = null) }
        return viewModelScope.launch {
            try {
                val lue = lire(code, fiche)
                _ecran.update { it.copy(fiche = lue, ouverture = null) }
                noterLAdresse()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                _ecran.update { it.copy(ouverture = null, erreur = e.messageLisible()) }
            }
        }
    }

    /** Retour à la liste : la fiche et ses données sont oubliées. */
    fun fermerFiche() {
        _ecran.update { it.copy(fiche = null) }
        noterLAdresse()
    }

    private fun noterLAdresse() {
        val e = _ecran.value
        if (e.code != null) onCode(CodeSaisi(e.code, e.fiche?.numero?.takeIf { it > 0 }).adresse)
    }
}
