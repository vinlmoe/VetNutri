package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ConseilRepository
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Conseils enregistrés et modèles de conseils : liste et édition. Un échec est montré dans le dialogue d'erreur de
 * l'application ([UserErrors]).
 */
class ConseilsViewModel(private val conseilRepository: ConseilRepository) : ViewModel() {
    private val _conseils = MutableStateFlow<List<HtmlSection>>(emptyList())
    val conseils: StateFlow<List<HtmlSection>> = _conseils.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _templates = MutableStateFlow<List<HtmlSection>>(emptyList())
    val templates: StateFlow<List<HtmlSection>> = _templates.asStateFlow()

    private val _templatesLoading = MutableStateFlow(false)
    val templatesLoading: StateFlow<Boolean> = _templatesLoading.asStateFlow()

    /** Exécute [action], [enCours] vrai pendant ce temps ; [messageEchec] : null pour citer l'erreur. */
    private fun lancer(
        enCours: MutableStateFlow<Boolean>? = null,
        messageEchec: String? = null,
        action: suspend () -> Unit
    ) {
        viewModelScope.launch {
            enCours?.value = true
            try {
                action()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                UserErrors.report(messageEchec ?: translate("commun.erreurDetail", e.messageLisible()), e)
            } finally {
                enCours?.value = false
            }
        }
    }

    fun loadConseils() = lancer(_isLoading, translate("conseil.erreurLecture")) {
        _conseils.value = conseilRepository.getConseils().getOrThrow()
    }

    fun deleteConseil(conseilId: String) = lancer(messageEchec = translate("conseil.erreurSuppression")) {
        conseilRepository.supprimerConseil(conseilId).getOrThrow()
        loadConseils()
    }

    /** Conseil [conseilId], même désactivé ; null s'il n'existe plus. */
    suspend fun conseil(conseilId: String): Result<HtmlSection?> =
        conseilRepository.getConseils().map { conseils -> conseils.find { it.id == conseilId } }

    /** Crée ou met à jour un conseil. */
    suspend fun saveAdvice(conseil: HtmlSection) = conseilRepository.saveConseil(conseil)

    fun loadTemplates() = lancer(_templatesLoading) {
        _templates.value = conseilRepository.getTemplatesConseils().getOrThrow()
    }

    /** Crée un conseil à partir d'un modèle puis le transmet à [onCreated] (ouverture en édition). */
    fun createFromTemplate(template: HtmlSection, onCreated: (HtmlSection) -> Unit) = lancer {
        val nouveau = conseilRepository
            .creerConseilDepuisTemplate(templateId = template.id, titre = template.title)
            .getOrThrow()
        _conseils.value += nouveau
        onCreated(nouveau)
    }
}
