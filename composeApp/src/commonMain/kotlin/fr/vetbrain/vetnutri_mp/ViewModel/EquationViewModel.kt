package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.EquationRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.ExpressionEvaluator
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.VariablesEquation
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Équations : liste, et éditeur d'une équation avec sa publication et les référentiels qui l'emploient. */
class EquationViewModel(
        private val equationRepository: EquationRepository,
        private val biblioRepository: BiblioRefRepository,
        private val referenceRepository: ReferenceEvRepositoryInterface
) : ViewModel(porteeViewModel()) {
    private val _equations = MutableStateFlow<List<Equation>>(emptyList())
    val equations: StateFlow<List<Equation>> = _equations.asStateFlow()

    private val _currentEquation = MutableStateFlow(Equation())
    /** Équation ouverte dans l'éditeur, saisies comprises. */
    val currentEquation: StateFlow<Equation> = _currentEquation.asStateFlow()

    private val _biblioRefs = MutableStateFlow<List<BiblioRef>>(emptyList())
    val biblioRefs: StateFlow<List<BiblioRef>> = _biblioRefs.asStateFlow()

    private val _allReferences = MutableStateFlow<List<ReferenceEv>>(emptyList())
    /** Référentiels auxquels associer l'équation, relus à chaque ouverture de l'éditeur. */
    val allReferences: StateFlow<List<ReferenceEv>> = _allReferences.asStateFlow()

    private val _pendingReferenceUuids = MutableStateFlow<Set<String>>(emptySet())
    /** Référentiels cochés pour une équation pas encore enregistrée : associés à son enregistrement. */
    val pendingReferenceUuids: StateFlow<Set<String>> = _pendingReferenceUuids.asStateFlow()

    private val _operationMessage = MutableStateFlow<String?>(null)
    /** Ce qui a empêché une opération ; une réussite se voit à l'écran et ne dit rien. */
    val operationMessage: StateFlow<String?> = _operationMessage.asStateFlow()

    private val _saveSuccessful = MutableStateFlow(false)
    val saveSuccessful: StateFlow<Boolean> = _saveSuccessful.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _unrecognizedVariables = MutableStateFlow<List<String>>(emptyList())
    /** Variables du script qu'aucun calcul ne renseigne. */
    val unrecognizedVariables: StateFlow<List<String>> = _unrecognizedVariables.asStateFlow()

    /** Libellés des variables connues citées par le script. */
    val recognizedVariables: StateFlow<List<String>> =
            currentEquation
                    .map { equation ->
                        ExpressionEvaluator.extraireVariables(equation.equationScript)
                                .mapNotNull { VariablesEquation.libelle(it) }
                    }
                    .stateIn(viewModelScope, PARTAGE_ECRAN, emptyList())

    init {
        loadEquations()
    }

    /** Relit la liste des équations. */
    fun loadEquations() = lancer("equation.vm.loadErrorFormat") { relireEquations() }

    private suspend fun relireEquations() {
        _equations.value = equationRepository.getAllEquations()
    }

    /** Relit ce que l'éditeur propose : les autres écrans ont pu modifier référentiels et publications. */
    private fun relireListesEditeur() {
        viewModelScope.launch {
            try {
                _biblioRefs.value = biblioRepository.getAllBiblioRefs().first()
                _allReferences.value = referenceRepository.getAllReferenceEv()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(TAG, "Listes de l'éditeur illisibles", e)
            }
        }
    }

    /** Enregistre une copie de [source], marquée « (copie) » sur le nom. */
    fun duplicateEquation(source: Equation) = lancer("equation.vm.duplicateErrorFormat") {
        equationRepository.saveEquation(
                source.copy(
                        uuid = genUUID(),
                        name = source.name + translate("general.copySuffix"),
                        variables = source.variables.toMutableList()
                )
        )
        relireEquations()
    }

    /** Ouvre l'éditeur sur une équation vide. */
    fun createNewEquation() {
        ouvrir(Equation())
        relireListesEditeur()
    }

    /** Ouvre l'éditeur sur l'équation [equationId]. */
    fun loadEquation(equationId: String) {
        lancer("equation.vm.loadErrorFormat") {
            val equation = equationRepository.getEquationById(equationId)
            if (equation != null) ouvrir(equation) else _operationMessage.value = translate("equation.vm.notFound")
        }
        relireListesEditeur()
    }

    private fun ouvrir(equation: Equation) {
        _currentEquation.value = equation
        _pendingReferenceUuids.value = emptySet()
        _unrecognizedVariables.value = ExpressionEvaluator.extraireVariables(equation.equationScript)
                .filterNot(VariablesEquation::estConnue)
    }

    /** Coche ou décoche un référentiel pour une équation pas encore enregistrée. */
    fun togglePendingReferenceAssociation(referenceUuid: String) =
            _pendingReferenceUuids.update { if (referenceUuid in it) it - referenceUuid else it + referenceUuid }

    fun updateName(name: String) = _currentEquation.update { it.copy(name = name) }

    fun updateDescription(description: String) = _currentEquation.update { it.copy(description = description) }

    fun updateKind(kind: EquationKind) = _currentEquation.update { it.copy(kind = kind) }

    fun updateRatio(ratio: Boolean) = _currentEquation.update { it.copy(ratio = ratio) }

    fun updateSpecie(specie: Espece?) = _currentEquation.update { it.copy(specie = specie) }

    fun updateNutrient(nutrient: Nutrient?) = _currentEquation.update { it.copy(nutrient = nutrient) }

    fun updateBibNote(note: String) = _currentEquation.update { it.copy(bib = it.bib.copy(comments = note)) }

    fun selectBiblioRef(biblioRef: BiblioRef) = _currentEquation.update { it.copy(bib = biblioRef) }

    /** Garde le script tapé et y relève les variables, connues et inconnues. */
    fun updateEquationScript(script: String) {
        val citees = ExpressionEvaluator.extraireVariables(script)
        val variablesAnimal = citees.mapNotNull(VariableKind::parNom)
        _currentEquation.update { it.copy(equationScript = script, variables = variablesAnimal.toMutableList()) }
        _unrecognizedVariables.value = citees.filterNot(VariablesEquation::estConnue)
    }

    /** Vrai si le type d'équation choisi porte sur un nutriment (seuil ou nutriment complété). */
    fun isNutrientRequired(): Boolean =
            _currentEquation.value.kind.let { it.donneUnSeuil || it == EquationKind.COMPLEMENTARY_NUTRIENT }

    /** Nutriments sur lesquels une équation peut porter, nutriments personnalisés compris. */
    fun getAllNutrients(): List<Nutrient> =
            NutrientMain.entries + NutrientLipid.entries + NutrientVitam.entries + NutrientMacro.entries +
                    NutrientMin.entries + NutrientAnalysis.entries + AAEnum.entries + CustomNutrientRegistry.all()

    fun clearOperationMessage() {
        _operationMessage.value = null
        _saveSuccessful.value = false
    }

    /** Associe [equation] à [reference], ou l'en retire si elle y est, et l'enregistre aussitôt. */
    fun toggleEquationForReference(equation: Equation, reference: ReferenceEv) {
        val associee = reference.equationsNut.any { it.uuid == equation.uuid }
        lancer("equation.vm.referencesErrorFormat") { associer(equation, reference, !associee) }
    }

    /** Écrit une copie de [reference] avec ou sans [equation] : l'original, encore affiché, reste intact. */
    private suspend fun associer(equation: Equation, reference: ReferenceEv, associee: Boolean) {
        val modifiee = reference.deepCopy()
        modifiee.equationsNut.removeAll { it.uuid == equation.uuid }
        if (associee) modifiee.equationsNut.add(equation)
        check(referenceRepository.update(modifiee)) { translate("general.unknownError") }
        _allReferences.update { references -> references.map { if (it.uuid == modifiee.uuid) modifiee else it } }
    }

    /**
     * Enregistre l'équation ouverte et ses associations en attente. Faux si la saisie est incomplète
     * ([operationMessage] dit pourquoi) ; la fin de l'enregistrement s'annonce dans [saveSuccessful].
     */
    fun saveCurrentEquation(): Boolean {
        val saisie = _currentEquation.value
        val manque = when {
            saisie.name.isBlank() -> "equation.vm.nameRequired"
            saisie.equationScript.isBlank() -> "equation.vm.scriptRequired"
            saisie.bib.completeRef.isBlank() -> "equation.vm.biblioRequired"
            else -> null
        }
        if (manque != null) {
            _operationMessage.value = translate(manque)
            return false
        }

        val equation = saisie.copy(consistent = estCoherente(saisie))
        _currentEquation.value = equation
        lancer("equation.vm.saveErrorFormat") {
            equationRepository.saveEquation(equation)
            relireEquations()
            val enAttente = _pendingReferenceUuids.value
            _allReferences.value.filter { it.uuid in enAttente }.forEach { associer(equation, it, associee = true) }
            _pendingReferenceUuids.value = emptySet()
            _saveSuccessful.value = true
        }
        return true
    }

    /**
     * Vrai si le script ne cite que des variables connues et donne un nombre. Une équation d'énergie ou de
     * poids métabolique qui se cite elle-même est refusée, avec un message.
     */
    private fun estCoherente(equation: Equation): Boolean {
        val variables = ExpressionEvaluator.extraireVariables(equation.equationScript)
        val circulaire = when (equation.kind) {
            EquationKind.ENERGYNEED ->
                "equation.vm.circulaireEnergie".takeIf { "BE" in variables || "BEE" in variables }
            EquationKind.MW -> "equation.vm.circulairePoids".takeIf { "MW" in variables }
            else -> null
        }
        if (circulaire != null) {
            UserErrors.report(translate(circulaire))
            return false
        }
        if (!variables.all(VariablesEquation::estConnue)) return false
        val valeurs = variables.associateWith { nom ->
            VariablesEquation.valeursEssai[nom] ?: if (VariablesEquation.estNutriment(nom)) 10.0 else 1.0
        }
        return ExpressionEvaluator.evaluer(equation.equationScript, valeurs)?.isFinite() == true
    }

    /** Supprime l'équation [equationId]. */
    fun deleteEquationById(equationId: String) {
        if (equationId.isEmpty()) return
        lancer("equation.vm.deleteErrorFormat") {
            equationRepository.deleteEquation(equationId)
            relireEquations()
        }
    }

    /** Lance [action] en affichant le chargement ; un échec s'affiche avec le texte [cleErreur]. */
    private fun lancer(cleErreur: String, action: suspend () -> Unit) {
        _isLoading.value = true
        _operationMessage.value = null
        viewModelScope.launch {
            try {
                action()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(TAG, cleErreur, e)
                _operationMessage.value = translate(cleErreur, e.messageLisible())
            } finally {
                _isLoading.value = false
            }
        }
    }

    private companion object {
        const val TAG = "EquationViewModel"
    }
}
