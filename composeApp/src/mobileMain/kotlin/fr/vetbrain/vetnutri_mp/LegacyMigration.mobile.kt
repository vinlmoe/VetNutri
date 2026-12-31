package fr.vetbrain.vetnutri_mp

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.MigrationCounts
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.MigrationResult

// La base de VetNutri 2 est sur un ordinateur : sa reprise ne se fait que dans l'application de bureau.

actual suspend fun detectLegacyV2DbFolder(): String? = null

actual suspend fun browseLegacyV2DbFolder(): String? = null

actual suspend fun previewLegacyV2Migration(dbFolderPath: String): MigrationCounts = MigrationCounts()

actual suspend fun runLegacyV2Migration(dbFolderPath: String, onLog: suspend (String) -> Unit): MigrationResult =
        MigrationResult(MigrationCounts(), MigrationCounts(), errors = listOf(translate("legacy.indisponible")))
