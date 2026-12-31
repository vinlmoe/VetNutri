package fr.vetbrain.vetnutri_mp.ViewModel

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Progression et journal d'un import de fichier ou de partage, affichés pendant qu'il tourne. */
interface SuiviImportApi {
    val isApiImporting: StateFlow<Boolean>

    /** Avancement, de 0 à 1. */
    val apiImportProgress: StateFlow<Double>
    val apiImportLogs: StateFlow<List<String>>

    /** Ouvre le suivi d'un nouvel import : progression et journal repartent de zéro. */
    fun startApiImport()
    fun updateApiImportProgress(progress: Double)
    fun appendApiImportLog(message: String)
    fun finishApiImport()
}

/** Suivi que les ViewModels qui importent prennent par délégation (`SuiviImportApi by SuiviImportEnMemoire()`). */
internal class SuiviImportEnMemoire : SuiviImportApi {
    private val _isApiImporting = MutableStateFlow(false)
    override val isApiImporting: StateFlow<Boolean> = _isApiImporting.asStateFlow()

    private val _apiImportProgress = MutableStateFlow(0.0)
    override val apiImportProgress: StateFlow<Double> = _apiImportProgress.asStateFlow()

    private val _apiImportLogs = MutableStateFlow<List<String>>(emptyList())
    override val apiImportLogs: StateFlow<List<String>> = _apiImportLogs.asStateFlow()

    override fun startApiImport() {
        _isApiImporting.value = true
        _apiImportProgress.value = 0.0
        _apiImportLogs.value = emptyList()
    }

    override fun updateApiImportProgress(progress: Double) {
        _apiImportProgress.value = progress.coerceIn(0.0, 1.0)
    }

    override fun appendApiImportLog(message: String) = _apiImportLogs.update { (it + message).takeLast(LIGNES_JOURNAL) }

    override fun finishApiImport() {
        _isApiImporting.value = false
    }

    private companion object {
        /** Au-delà, les lignes les plus anciennes sont oubliées. */
        const val LIGNES_JOURNAL = 200
    }
}
