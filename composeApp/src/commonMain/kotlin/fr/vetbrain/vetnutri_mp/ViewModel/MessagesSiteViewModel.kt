package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Compte.MESSAGE_SITE_MAX
import fr.vetbrain.vetnutri_mp.Compte.MessageSite
import fr.vetbrain.vetnutri_mp.Compte.NatureMessage
import fr.vetbrain.vetnutri_mp.Compte.ServiceCompte
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.siPresente
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update

/** Fenêtre « Une idée, un bug ? » : formulaire et messages déjà envoyés par le compte. */
data class EcranMessagesSite(
        val chargement: Boolean = false,
        /** Aucun compte connecté, ou serveur d'une version antérieure sans les messages (404). */
        val indisponible: Boolean = false,
        val nature: String = NatureMessage.IDEE,
        /** Texte en cours ; vidé seulement quand le serveur l'a reçu. */
        val texte: String = "",
        val messages: List<MessageSite> = emptyList(),
        val message: String? = null,
        val erreur: String? = null
) {
    val envoiPossible: Boolean get() = !indisponible && !chargement && texte.isNotBlank()
}

/**
 * Messages du compte connecté aux administrateurs du site : écrire une idée ou signaler un bug,
 * relire ce qu'on a envoyé et l'effacer. [version] et [plateforme] partent avec le message et sont
 * montrées avant l'envoi.
 */
class MessagesSiteViewModel(
        fournisseur: suspend () -> ServiceCompte?,
        val version: String,
        val plateforme: String,
        dispatcher: CoroutineDispatcher = AppDispatchers.Main
) : ServeurViewModel<ServiceCompte, EcranMessagesSite>(
        EcranMessagesSite(), "MessagesSite", fournisseur, dispatcher
) {
    override fun EcranMessagesSite.indisponible() = copy(indisponible = true, chargement = false)
    override fun EcranMessagesSite.enCours() = copy(chargement = true, message = null, erreur = null)
    override fun EcranMessagesSite.echec(e: Exception) =
            copy(erreur = translate("commun.actionImpossible", e.messageLisible()))
    override fun EcranMessagesSite.termine() = copy(chargement = false)

    fun choisirNature(nature: String) = _ecran.update { it.copy(nature = nature) }

    fun ecrire(texte: String) = _ecran.update { it.copy(texte = texte.take(MESSAGE_SITE_MAX)) }

    private suspend fun lire(s: ServiceCompte) {
        val messages = siPresente { s.messages() }
        _ecran.update { it.copy(messages = messages.orEmpty(), indisponible = messages == null) }
    }

    /** Relit les messages du compte. */
    fun charger(): Job = action { lire(it) }

    /** Envoie le texte en cours. */
    fun envoyer(): Job {
        val saisie = _ecran.value
        if (!saisie.envoiPossible) return rienAFaire()
        // Dès l'appui : un second, avant la réponse, n'envoie pas le message deux fois
        _ecran.update { it.enCours() }
        return action { s ->
            s.envoyerMessage(saisie.nature, saisie.texte.trim(), version, plateforme)
            _ecran.update { it.copy(texte = "", message = translate("message.envoye")) }
            lire(s)
        }
    }

    /** Efface un message du compte, traité ou non. */
    fun effacer(message: MessageSite): Job = action { s ->
        s.effacerMessage(message.id)
        lire(s)
    }
}
