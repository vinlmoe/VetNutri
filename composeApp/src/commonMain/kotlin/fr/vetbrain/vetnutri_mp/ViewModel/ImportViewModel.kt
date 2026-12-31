package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.EquationRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.ImportUtils
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.importAnimalsFromFile
import fr.vetbrain.vetnutri_mp.importNutritionalRequirementsFromFile
import fr.vetbrain.vetnutri_mp.launchJsonFileImport
import fr.vetbrain.vetnutri_mp.openJsonFileContent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Imports de fichiers proposés par les paramètres : animaux (confiés à [AnimalListViewModel]) et
 * référentiels nutritionnels.
 */
class ImportViewModel(
        private val animalListViewModel: AnimalListViewModel,
        private val referenceRepository: ReferenceEvRepositoryInterface? = null,
        private val equationRepository: EquationRepository? = null,
        private val biblioRefRepository: BiblioRefRepository? = null
) : ViewModel(porteeViewModel()) {
    private val _nutritionalRequirementImportResultMessage = MutableStateFlow<String?>(null)
    /** Compte rendu de l'import de référentiels, en cours ou terminé ; null : rien à montrer. */
    val nutritionalRequirementImportResultMessage: StateFlow<String?> =
            _nutritionalRequirementImportResultMessage.asStateFlow()

    /** Choix du fichier (`.vbnr.json`) puis import, pour les plateformes à sélecteur natif. */
    internal fun pickNutritionalRequirementsFile(choisir: suspend () -> String? = { openJsonFileContent() }) =
        launchJsonFileImport(viewModelScope, ::setNutritionalRequirementImportError, choisir) { content ->
            importNutritionalRequirementsFromJson(content)
        }

    /** Lit les référentiels de [jsonContent] et les enregistre avec leurs équations et publications. */
    fun importNutritionalRequirementsFromJson(jsonContent: String) {
        _nutritionalRequirementImportResultMessage.value = translate("settings.importRunning")
        viewModelScope.launch {
            _nutritionalRequirementImportResultMessage.value = try {
                ImportUtils.clearResolutionsProblematiques()
                val references =
                        ImportUtils.importNutritionalRequirementsFromJson(
                                jsonContent = jsonContent,
                                referenceRepository = referenceRepository,
                                equationRepository = equationRepository,
                                biblioRefRepository = biblioRefRepository
                        )
                if (references.isEmpty()) translate("importReferentiels.vide") else compteRendu(references)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("ImportViewModel", "Import de référentiels", e)
                translate("importReferentiels.erreur", e.messageLisible())
            }
        }
    }

    /** Une ligne et un détail par référentiel, puis les nutriments du fichier qui n'ont pas été reconnus. */
    private fun compteRendu(references: List<ReferenceEv>): String = buildList {
        add(translate("importReferentiels.succes", "${references.size}"))
        add("")
        references.forEachIndexed { index, ref ->
            val stade = if (ref.maladie) ref.nomMaladie else ref.stadePhysio.translateEnum()
            add(translate("importReferentiels.ligne", "${index + 1}", ref.nom, ref.espece.translateEnum(), stade))
            add(translate("importReferentiels.detail", "${nombreEquations(ref)}", "${ref.getAllBiblioRefs().size}"))
        }
        add("")
        val nonReconnus = ImportUtils.nutrimentsNonReconnus()
        add(
                if (nonReconnus.isEmpty()) translate("importReferentiels.nutrimentsOk")
                else translate("importReferentiels.nutrimentsProblemes", nonReconnus.joinToString(", "))
        )
    }.joinToString("\n")

    private fun nombreEquations(ref: ReferenceEv): Int =
            listOfNotNull(ref.equationBEE, ref.equationBW, ref.equationDEcom, ref.equationDEraw).size +
                    ref.equationsNut.size

    /** Efface les comptes rendus des deux imports. */
    fun resetImportResult() {
        _nutritionalRequirementImportResultMessage.value = null
        animalListViewModel.resetImportResult()
    }

    /** Signale un fichier de référentiels qui n'a pas pu être lu. */
    fun setNutritionalRequirementImportError(message: String) {
        _nutritionalRequirementImportResultMessage.value = "❌ $message"
    }

    /** Ouvre le sélecteur de la plateforme, puis importe les animaux du fichier choisi. */
    fun importAnimalsFromFileUI() = importAnimalsFromFile(animalListViewModel)

    /** Ouvre le sélecteur de la plateforme, puis importe les référentiels du fichier choisi. */
    fun importNutritionalRequirementsFromFileUI() = importNutritionalRequirementsFromFile(this)
}
