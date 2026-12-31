package fr.vetbrain.vetnutri_mp.Utils

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Remplace [fichier] par ce que [ecrire] met dans [provisoire], un fichier du même dossier : une coupure ne laisse pas
 * un fichier à moitié écrit, et un autre programme ne le lit jamais incomplet.
 */
internal inline fun remplacerFichier(
    fichier: File, provisoire: File = File(fichier.path + ".nouveau"), ecrire: (File) -> Unit
) {
    try {
        ecrire(provisoire)
        mettreALaPlace(provisoire, fichier)
    } finally {
        provisoire.delete()
    }
}

internal fun mettreALaPlace(provisoire: File, fichier: File) {
    val (de, vers) = provisoire.toPath() to fichier.toPath()
    try {
        Files.move(de, vers, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(de, vers, StandardCopyOption.REPLACE_EXISTING)
    }
}
