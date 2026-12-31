package fr.vetbrain.vetnutri_mp.Localization

import okio.Buffer
import okio.Source

/**
 * Ressources de la version web : seules les traductions (`strings_*.json`) sont servies avec le site ;
 * `main` les télécharge avant d'afficher l'interface et les dépose ici. Les données initiales des
 * applications installées ne sont pas embarquées (la version web lit la base partagée du serveur).
 */
object RessourcesWeb {
    private val contenus = mutableMapOf<String, String>()

    fun deposer(nom: String, contenu: String) {
        contenus[nom] = contenu
    }

    fun lire(nom: String): String? = contenus[nom]
}

internal actual fun ouvrirRessource(name: String): Source =
        RessourcesWeb.lire(name)?.let { Buffer().writeUtf8(it) }
                ?: throw IllegalStateException("Ressource absente de la version web : $name")
