package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Recherche.AccordRecherche
import fr.vetbrain.vetnutri_mp.Recherche.ServiceRecherche
import fr.vetbrain.vetnutri_mp.Recherche.VERSION_TEXTE_RECHERCHE
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.orUserError
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val JOURNAL = "Recherche"

/** État de la section « Recherche sur données anonymisées » de Paramètres. */
data class EcranAccordRecherche(
        /** null : pas encore vérifié ; faux : aucun compte connecté ni espace associé. */
        val disponible: Boolean? = null,
        val chargement: Boolean = false,
        val accord: AccordRecherche? = null,
        /** Case « J'ai lu… et je donne mon accord » cochée avant l'envoi (jamais cochée d'avance). */
        val caseCochee: Boolean = false,
        /** Retrait demandé : confirmation affichée. */
        val retraitDemande: Boolean = false,
        val message: String? = null,
        val erreur: String? = null,
        /** Version de la règle dont le texte est affiché (livré avec l'application). */
        val versionTexte: String = VERSION_TEXTE_RECHERCHE
) {
    /**
     * Faux quand la règle du serveur n'est plus celle du texte affiché (application à mettre à
     * jour) : l'accord ne peut pas être donné.
     */
    val texteAJour: Boolean get() = accord == null || accord.currentPolicyVersion == versionTexte
}

/** État de la case « Exclure de la recherche » de la fiche d'un animal. */
data class EcranExclusionRecherche(
        val disponible: Boolean? = null,
        val chargement: Boolean = false,
        val exclu: Boolean = false,
        /** Faux pour le rôle lecture (réponse du serveur) : case affichée mais désactivée. */
        val modifiable: Boolean = true,
        /**
         * Fiche d'un espace quitté (application installée) : son opposition est tenue par l'espace
         * qui la détient sur le serveur, pas par l'espace associé ; case masquée.
         */
        val ancienEspace: Boolean = false,
        val erreur: String? = null
)

/**
 * Accord de l'espace pour la recherche sur données anonymisées (Paramètres). [fournisseur] donne
 * le service de l'espace ouvert (version web) ou associé (application) ; null sans compte.
 */
class AccordRechercheViewModel(
        fournisseur: suspend () -> ServiceRecherche?,
        dispatcher: CoroutineDispatcher = AppDispatchers.Main,
        versionTexte: String = VERSION_TEXTE_RECHERCHE
) : ServeurViewModel<ServiceRecherche, EcranAccordRecherche>(
        EcranAccordRecherche(versionTexte = versionTexte), JOURNAL, fournisseur, dispatcher
) {
    override fun EcranAccordRecherche.indisponible() = copy(disponible = false, chargement = false)
    override fun EcranAccordRecherche.enCours() =
            copy(disponible = true, chargement = true, erreur = null, message = null)
    override fun EcranAccordRecherche.echec(e: Exception) =
            copy(erreur = translate("commun.actionImpossible", e.messageLisible()))
    override fun EcranAccordRecherche.termine() = copy(chargement = false)

    /** Relit l'accord de l'espace ; la case se décoche. */
    fun charger(): Job = action { s ->
        val accord = s.accord()
        _ecran.update { it.copy(accord = accord, caseCochee = false) }
    }

    fun cocher(valeur: Boolean) = _ecran.update { it.copy(caseCochee = valeur) }

    /**
     * Donne l'accord : seulement après la case cochée, pour la version du texte affiché (jamais
     * la version renvoyée par le serveur : un texte changé depuis donne 409 `policy_outdated`).
     */
    fun donnerAccord(): Job = action { s ->
        val etat = _ecran.value
        val accord = etat.accord.orUserError(translate("erreur.raison.accordNonCharge")) ?: return@action
        if (!etat.caseCochee || !accord.canDecide) return@action
        if (!etat.texteAJour) {
            val erreur = translate("recherche.accord.texteAncien", accord.currentPolicyVersion, etat.versionTexte)
            _ecran.update { it.copy(caseCochee = false, erreur = erreur) }
            return@action
        }
        val nouveau = s.definirAccord(true, etat.versionTexte)
        _ecran.update {
            it.copy(accord = nouveau, caseCochee = false, message = translate("recherche.accord.donne"))
        }
    }

    /** Ouvre la confirmation du retrait de l'accord. */
    fun demanderRetrait() = _ecran.update { it.copy(retraitDemande = true) }

    fun annulerRetrait() = _ecran.update { it.copy(retraitDemande = false) }

    /** Retire l'accord de l'espace. */
    fun confirmerRetrait(): Job = action { s ->
        _ecran.update { it.copy(retraitDemande = false) }
        val accord = _ecran.value.accord.orUserError(translate("erreur.raison.accordNonCharge")) ?: return@action
        // Retrait : toujours possible, quelle que soit la version (le serveur ne la vérifie pas).
        val nouveau = s.definirAccord(false, accord.currentPolicyVersion)
        _ecran.update { it.copy(accord = nouveau, message = translate("recherche.accord.retire")) }
    }
}

/**
 * Opposition du client à la réutilisation des données de son animal (« Exclure de la recherche »
 * sur la fiche). Enregistrée sur le serveur, pour l'espace ouvert ou associé.
 */
class ExclusionRechercheViewModel(
        fournisseur: suspend () -> ServiceRecherche?,
        private val animalId: String,
        dispatcher: CoroutineDispatcher = AppDispatchers.Main,
        /** Vrai pour une fiche d'un espace quitté (portée `former_workspace` de l'appareil). */
        private val ficheDUnAncienEspace: suspend () -> Boolean = { false }
) : ServeurViewModel<ServiceRecherche, EcranExclusionRecherche>(
        EcranExclusionRecherche(), JOURNAL, fournisseur, dispatcher
) {
    override fun EcranExclusionRecherche.indisponible() = copy(disponible = false, chargement = false)
    override fun EcranExclusionRecherche.enCours() =
            copy(disponible = true, ancienEspace = false, chargement = true, erreur = null)
    override fun EcranExclusionRecherche.echec(e: Exception) =
            copy(erreur = translate("commun.actionImpossible", e.messageLisible()))
    override fun EcranExclusionRecherche.termine() = copy(chargement = false)

    /** [action], sauf pour la fiche d'un espace quitté : l'espace associé ne la détient pas, rien n'est demandé. */
    private fun actionSurFiche(bloc: suspend (ServiceRecherche) -> Unit): Job = viewModelScope.launch {
        if (lireOuNull(JOURNAL, "Portée de la fiche inconnue") { ficheDUnAncienEspace() } == true) {
            _ecran.update { it.copy(disponible = true, ancienEspace = true, chargement = false) }
        } else {
            action(bloc).join()
        }
    }

    /** Relit l'opposition enregistrée pour l'animal et le droit de la changer. */
    fun charger(): Job = actionSurFiche { s ->
        val exclusion = s.exclusion(animalId)
        _ecran.update { it.copy(exclu = exclusion.optedOut, modifiable = exclusion.canChange) }
    }

    /** Sans effet pour le rôle lecture (le serveur refuserait). */
    fun definir(exclu: Boolean): Job = actionSurFiche { s ->
        if (!_ecran.value.modifiable) return@actionSurFiche
        val exclusion = s.definirExclusion(animalId, exclu)
        _ecran.update { it.copy(exclu = exclusion.optedOut, modifiable = exclusion.canChange) }
    }
}
