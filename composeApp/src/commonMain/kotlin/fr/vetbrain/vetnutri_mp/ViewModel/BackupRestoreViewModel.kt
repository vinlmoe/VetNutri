package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ImportCounts
import fr.vetbrain.vetnutri_mp.Service.BackupService
import fr.vetbrain.vetnutri_mp.Service.BackupService.BackupMetadata
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Sauvegardes de la base : liste, création, suppression, et restauration avec son bilan. */
class BackupRestoreViewModel(
    private val backupService: BackupService
) : ViewModel(porteeViewModel(AppDispatchers.IO)) {
    private val _backups = MutableStateFlow<List<BackupMetadata>>(emptyList())
    val backups: StateFlow<List<BackupMetadata>> = _backups.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _isRestoring = MutableStateFlow(false)
    val isRestoring: StateFlow<Boolean> = _isRestoring.asStateFlow()

    private val _restoreProgress = MutableStateFlow(0.0)
    /** Avancement de la restauration, de 0 à 1 (indicatif : l'import n'annonce pas le sien). */
    val restoreProgress: StateFlow<Double> = _restoreProgress.asStateFlow()

    private val _restoreLog = MutableStateFlow("")
    val restoreLog: StateFlow<String> = _restoreLog.asStateFlow()

    private val _showRestoreResultDialog = MutableStateFlow<ImportCounts?>(null)
    /** Bilan de la dernière restauration réussie, à montrer ; null : rien à montrer. */
    val showRestoreResultDialog: StateFlow<ImportCounts?> = _showRestoreResultDialog.asStateFlow()

    init {
        loadBackups()
    }

    private fun loadBackups() = lancer("sauvegarde.erreurListe", _isLoading) {
        _backups.value = backupService.getAvailableBackups()
    }

    /** Sauvegarde la base à la demande de l'utilisateur. */
    fun createManualBackup() {
        lancer("sauvegarde.erreurCreation", _isLoading) {
            backupService.createBackup().onFailure { throw it }
            loadBackups()
        }
    }

    /** Remplace le contenu de la base par celui de la sauvegarde [metadata]. */
    fun restoreBackup(metadata: BackupMetadata) {
        lancer("sauvegarde.erreurRestauration", _isRestoring) {
            _restoreProgress.value = 0.3
            _restoreLog.value = translate("sauvegarde.etape.lecture")
            _showRestoreResultDialog.value = backupService.restoreBackup(metadata).getOrThrow()
            _restoreProgress.value = 1.0
            _restoreLog.value = translate("sauvegarde.etape.fin")
        }
    }

    /** Ferme le bilan de restauration. */
    fun dismissRestoreResultDialog() {
        _showRestoreResultDialog.value = null
    }

    /** Supprime la sauvegarde [metadata]. */
    fun deleteBackup(metadata: BackupMetadata) {
        lancer("sauvegarde.erreurSuppression") {
            backupService.deleteBackup(metadata).getOrThrow()
            loadBackups()
        }
    }

    /** Efface l'erreur affichée. */
    fun clearError() {
        _error.value = null
    }

    /** Lance [action] ; [enCours] reste vrai jusqu'à sa fin, et un échec s'affiche avec le texte [cleErreur]. */
    private fun lancer(
        cleErreur: String,
        enCours: MutableStateFlow<Boolean>? = null,
        action: suspend () -> Unit
    ) {
        viewModelScope.launch {
            enCours?.value = true
            _error.value = null
            try {
                action()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("BackupRestoreViewModel", cleErreur, e)
                _error.value = translate(cleErreur, e.messageLisible())
            } finally {
                enCours?.value = false
            }
        }
    }

    /** Taille d'un fichier dans l'unité la plus grande qui donne au moins 1. */
    fun formatFileSize(bytes: Long): String {
        val (diviseur, unite) = when {
            bytes < 1L shl 10 -> 1L to "unite.octet"
            bytes < 1L shl 20 -> (1L shl 10) to "unite.kilooctet"
            bytes < 1L shl 30 -> (1L shl 20) to "unite.megaoctet"
            else -> (1L shl 30) to "unite.gigaoctet"
        }
        return "${bytes / diviseur} ${translate(unite)}"
    }
}
