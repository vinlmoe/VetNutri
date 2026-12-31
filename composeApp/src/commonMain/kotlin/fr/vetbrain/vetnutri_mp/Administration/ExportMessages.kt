package fr.vetbrain.vetnutri_mp.Administration

import fr.vetbrain.vetnutri_mp.Compte.AuteurMessage
import fr.vetbrain.vetnutri_mp.Compte.MessageSite
import fr.vetbrain.vetnutri_mp.Compte.NatureMessage
import fr.vetbrain.vetnutri_mp.Localization.translate

private val ADRESSE = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+")
private val MOT = Regex("\\p{L}+")

/**
 * Messages des utilisateurs mis en forme pour une IA (texte Markdown) : une consigne, puis chaque
 * message avec sa nature, sa date, la version et la plateforme. Ce texte est destiné à un service
 * extérieur : ni l'auteur, ni son adresse, ni un identifiant n'y figurent, et [sansIdentite] les
 * retire du message lui-même. Le reste du texte est libre : l'administrateur le relit avant l'envoi.
 *
 * Chaque ligne d'un message est citée (« > ») et la consigne dit de n'y voir que des données : un
 * message ne peut pas se faire passer pour une consigne.
 */
fun exporterPourIa(messages: List<MessageSite>, dateExport: String): String = buildString {
    val bugs = messages.count { it.kind == NatureMessage.BUG }
    fun paragraphe(texte: String) = appendLine(texte).appendLine()
    paragraphe("# " + translate("admin.messages.ia.enTete"))
    paragraphe(
            translate("admin.messages.ia.resume", dateExport, "${messages.size}", "$bugs", "${messages.size - bugs}")
    )
    paragraphe("## " + translate("admin.messages.ia.consigne.titre"))
    paragraphe(translate("admin.messages.ia.consigne"))
    appendLine(translate("admin.messages.ia.donnees"))
    messages.forEachIndexed { i, m ->
        appendLine()
        paragraphe("## ${i + 1}. " + translate("message.nature.${m.kind}"))
        listOf(
                "date" to m.createdAt?.take(10), "version" to m.appVersion, "plateforme" to m.platform,
                "etat" to translate("message.etat.${m.status}")
        ).forEach { (cle, valeur) ->
            if (!valeur.isNullOrBlank()) appendLine("- " + translate("admin.messages.ia.$cle", valeur))
        }
        appendLine()
        sansIdentite(m.message, m.author).lines().forEach { appendLine("> $it".trimEnd()) }
    }
}

/**
 * [texte] sans adresse électronique ni nom de son [auteur] : le nom entier, puis chacun de ses mots
 * d'au moins trois lettres quand il est écrit avec une majuscule (une signature, « Merci, Marie »).
 */
internal fun sansIdentite(texte: String, auteur: AuteurMessage?): String {
    val nomRetire = translate("admin.messages.ia.nomRetire")
    val sansAdresse = ADRESSE.replace(texte) { translate("admin.messages.ia.adresseRetiree") }
    val nom = auteur?.displayName?.trim().orEmpty()
    // Un nom d'un seul mot latin est traité mot à mot plus bas : « Ana » n'est pas dans « Analyse »
    val entier = nom.length >= 2 && nom.any { !it.isLetter() || it.code > PREMIER_IDEOGRAMME }
    val sansNom = if (entier) sansAdresse.replace(nom, nomRetire, ignoreCase = true) else sansAdresse
    val mots = MOT.findAll(nom).map { it.value.lowercase() }.filterTo(mutableSetOf()) { it.length >= 3 }
    return MOT.replace(sansNom) { trouve ->
        trouve.value.let { mot -> if (mot[0].isUpperCase() && mot.lowercase() in mots) nomRetire else mot }
    }
}

/** Écritures sans majuscule ni espace entre les mots (chinois, japonais…). */
private const val PREMIER_IDEOGRAMME = 0x2E80
