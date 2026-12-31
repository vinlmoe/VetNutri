package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.detectLegacyV2DbFolder
import fr.vetbrain.vetnutri_mp.previewLegacyV2Migration
import fr.vetbrain.vetnutri_mp.runLegacyV2Migration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Reprise des données de l'ancienne version (VetNutri 2, bureau seulement) : détection du dossier,
 * aperçu de ce qui sera repris, puis migration avec son journal.
 */
class LegacyMigrationViewModel(
    private val scope: CoroutineScope
) {
    /** Nombre d'éléments de chaque sorte, à reprendre ou repris. */
    data class MigrationCounts(
        val animals: Int = 0,
        val consultations: Int = 0,
        val rations: Int = 0,
        val weights: Int = 0,
        val foods: Int = 0,
        val biblioRefs: Int = 0,
        val equations: Int = 0,
        val references: Int = 0
    )

    /** Bilan : éléments repris, éléments écartés et erreurs rencontrées. */
    data class MigrationResult(
        val imported: MigrationCounts,
        val skipped: MigrationCounts,
        val errors: List<String>
    )

    /** Étape affichée ; `path` est le dossier de l'ancienne base. */
    sealed class Step {
        data object Idle : Step()
        data object Detecting : Step()
        data class Detected(val path: String) : Step()
        data object NotDetected : Step()
        data object Previewing : Step()
        data class Preview(val path: String, val counts: MigrationCounts) : Step()
        data object Migrating : Step()
        data class Done(val result: MigrationResult) : Step()
        data class Error(val message: String) : Step()
    }

    private val _step = MutableStateFlow<Step>(Step.Idle)
    val step: StateFlow<Step> = _step.asStateFlow()

    private val _log = MutableStateFlow<List<String>>(emptyList())
    val log: StateFlow<List<String>> = _log.asStateFlow()

    /** Cherche l'ancienne base à ses emplacements habituels. */
    fun detect() {
        _step.value = Step.Detecting
        scope.launch {
            val path = detectLegacyV2DbFolder()
            _step.value = if (path != null) Step.Detected(path) else Step.NotDetected
        }
    }

    /** Retient le dossier choisi à la main. */
    fun useCustomPath(path: String) {
        _step.value = Step.Detected(path)
    }

    /** Compte ce que la migration reprendrait, sans rien écrire. */
    fun loadPreview(dbFolderPath: String) {
        lancerEtape(Step.Previewing, "legacy.erreurLecture") {
            Step.Preview(dbFolderPath, previewLegacyV2Migration(dbFolderPath))
        }
    }

    /** Lance la reprise des données de [dbFolderPath]. */
    fun startMigration(dbFolderPath: String) {
        _log.value = emptyList()
        lancerEtape(Step.Migrating, "legacy.erreurMigration") {
            Step.Done(runLegacyV2Migration(dbFolderPath) { message -> _log.update { it + message } })
        }
    }

    /** Revient au départ, avant toute détection. */
    fun reset() {
        _step.value = Step.Idle
        _log.value = emptyList()
    }

    /** Affiche [enCours] puis l'étape rendue par [travail], ou l'erreur traduite par [cleErreur]. */
    private fun lancerEtape(enCours: Step, cleErreur: String, travail: suspend () -> Step) {
        _step.value = enCours
        scope.launch {
            _step.value = try {
                travail()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("LegacyMigrationViewModel", "Reprise de l'ancienne version", e)
                Step.Error(translate(cleErreur, e.messageLisible()))
            }
        }
    }
}
