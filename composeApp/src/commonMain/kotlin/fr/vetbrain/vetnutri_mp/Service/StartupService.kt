package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull

/** Travaux lancés avec l'application : sauvegarde automatique et nettoyage des mots-clés en double. */
class StartupService(
    private val exportImportRepository: ExportImportRepository,
    fileService: FileService
) {
    val backupService = BackupService(exportImportRepository, fileService)

    /** Un échec est journalisé sans empêcher l'application de démarrer. */
    suspend fun initialize() {
        lireOuNull("StartupService", "Démarrage incomplet") {
            backupService.startAutomaticBackup()
            // Mots-clés de consultation livrés en double jusqu'aux données 3.3.18
            exportImportRepository.mergeDuplicateKeywords()
        }
    }
}
