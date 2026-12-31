package fr.vetbrain.vetnutri_mp.Localization

import okio.FileSystem
import okio.Path.Companion.toPath
import okio.Source
import platform.Foundation.NSBundle

/** Fichier du bundle : Xcode y met les traductions et les données initiales de `src/commonMain/resources`. */
internal actual fun ouvrirRessource(name: String): Source {
    val chemin = NSBundle.mainBundle.pathForResource(name.removeSuffix(".json"), "json")
            ?: NSBundle.mainBundle.pathForResource(name, null)
            ?: throw IllegalStateException("Resource not found: $name")
    return FileSystem.SYSTEM.source(chemin.toPath())
}
