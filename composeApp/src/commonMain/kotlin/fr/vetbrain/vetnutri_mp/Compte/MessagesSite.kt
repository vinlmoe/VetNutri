package fr.vetbrain.vetnutri_mp.Compte

import fr.vetbrain.vetnutri_mp.Utils.isWindowsPlatform
import fr.vetbrain.vetnutri_mp.getPlatform
import kotlinx.serialization.Serializable

/**
 * Nature d'un message aux administrateurs ; libellé `message.nature.<nature>` (serveur :
 * `Feedback/FeedbackMessages::KINDS`).
 */
object NatureMessage {
    const val IDEE = "idea"
    const val BUG = "bug"
    val TOUTES = listOf(IDEE, BUG)
}

/**
 * État d'un message ; libellé `message.etat.<état>` pour l'administration, `message.suivi.<état>` pour son
 * auteur (serveur : `Feedback/FeedbackMessages::STATUTS`).
 */
object EtatMessage {
    const val NOUVEAU = "new"
    const val TRAITE = "done"
    val TOUS = listOf(NOUVEAU, TRAITE)
}

/** Longueur maximale d'un message (serveur : `Feedback/FeedbackMessages::MESSAGE_MAX`). */
const val MESSAGE_SITE_MAX = 4000

/** Compte qui a écrit un message ; rendu à l'administration seulement, pour lui répondre. */
@Serializable
data class AuteurMessage(
        val id: String = "",
        val email: String = "",
        val displayName: String? = null,
        val profession: String? = null
)

/** Idée ou signalement de bug adressé aux administrateurs du site. */
@Serializable
data class MessageSite(
        val id: String,
        val kind: String = NatureMessage.IDEE,
        val status: String = EtatMessage.NOUVEAU,
        val message: String = "",
        val appVersion: String? = null,
        val platform: String? = null,
        val createdAt: String? = null,
        val handledAt: String? = null,
        val author: AuteurMessage? = null
)

/** Messages d'un compte, ou d'un état pour l'administration ([total] : leur nombre réel, la liste étant bornée). */
@Serializable
data class ReponseMessages(val messages: List<MessageSite> = emptyList(), val total: Int = 0)

/** Où tourne l'application (système, et Java ou navigateur), joint à un message : aide à reproduire un bug. */
fun plateformeDuMessage(): String =
        getPlatform().name.let { if (isWindowsPlatform && "Windows" !in it) "Windows, $it" else it }
