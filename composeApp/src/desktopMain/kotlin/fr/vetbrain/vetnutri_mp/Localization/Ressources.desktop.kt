package fr.vetbrain.vetnutri_mp.Localization

import java.io.File
import okio.Source
import okio.source

private const val DOSSIER_SOURCES = "src/commonMain/resources"

/** Ressource du jar ; à défaut, fichier du dépôt (application lancée depuis l'éditeur, outils). */
internal actual fun ouvrirRessource(name: String): Source =
        ResourceReader::class.java.classLoader.getResourceAsStream(name)?.source()
                ?: listOf("composeApp/$DOSSIER_SOURCES", "../composeApp/$DOSSIER_SOURCES", DOSSIER_SOURCES)
                        .map { File(it, name) }
                        .firstOrNull { it.exists() }
                        ?.source()
                ?: throw IllegalStateException("Resource not found: $name")
