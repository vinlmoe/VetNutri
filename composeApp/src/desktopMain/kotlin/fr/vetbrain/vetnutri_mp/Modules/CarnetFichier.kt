package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Utils.remplacerFichier
import java.io.File

/** Texte gardé dans [fichier], à côté de la base. */
internal class CarnetFichier(private val fichier: File) : Carnet {
    override val nom: String get() = fichier.path

    @Synchronized
    override fun lire(): String? = if (fichier.isFile) fichier.readText() else null

    override fun date(): Long = fichier.lastModified()

    @Synchronized
    override fun ecrire(texte: String) {
        fichier.absoluteFile.parentFile.mkdirs()
        remplacerFichier(fichier) { it.writeText(texte) }
    }
}
