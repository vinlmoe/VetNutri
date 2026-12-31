package fr.vetbrain.vetnutri_mp

import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.MigrationCounts
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.MigrationResult

// Reprise des données de VetNutri 2, seulement sur ordinateur : ailleurs, aucune base à reprendre.

/** Dossier de la base de VetNutri 2 trouvé sur ce poste, ou null. */
expect suspend fun detectLegacyV2DbFolder(): String?

/** Fait choisir ce dossier ; null si l'utilisateur annule. */
expect suspend fun browseLegacyV2DbFolder(): String?

/** Compte ce que [dbFolderPath] contient, sans rien reprendre. */
expect suspend fun previewLegacyV2Migration(dbFolderPath: String): MigrationCounts

/** Reprend les données de [dbFolderPath] ; chaque étape est annoncée à [onLog]. */
expect suspend fun runLegacyV2Migration(dbFolderPath: String, onLog: suspend (String) -> Unit): MigrationResult
