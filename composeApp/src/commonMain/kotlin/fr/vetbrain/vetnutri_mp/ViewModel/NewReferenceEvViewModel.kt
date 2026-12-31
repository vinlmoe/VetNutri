package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.CoefP
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.SaisieConversion
import fr.vetbrain.vetnutri_mp.Data.apercuConversion
import fr.vetbrain.vetnutri_mp.Data.appliquerConversion
import fr.vetbrain.vetnutri_mp.Data.texteConversion
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.EquationRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.Utils.signalerEchecEnregistrement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Éditeur d'un référentiel nutritionnel : identité, seuils, équations associées et coefficients k1 à k5.
 * Seuils, équations et coefficients se modifient sur place dans [currentReference].
 */
class NewReferenceEvViewModel(
        private val repository: ReferenceEvRepositoryInterface,
        private val equationRepository: EquationRepository? = null,
        private val biblioRefRepository: BiblioRefRepository? = null
) : ViewModel(porteeViewModel()) {

    private val _currentReference = MutableStateFlow(ReferenceEv())
    val currentReference: StateFlow<ReferenceEv> = _currentReference.asStateFlow()

    private val _forceUpdate = MutableStateFlow(0L)
    /** Compteur des modifications faites sur place, que [currentReference] (même instance) n'annonce pas. */
    val forceUpdate: StateFlow<Long> = _forceUpdate.asStateFlow()

    private val _availableEquations = MutableStateFlow<List<Equation>>(emptyList())
    val availableEquations: StateFlow<List<Equation>> = _availableEquations.asStateFlow()

    private val _availableBiblioRefs = MutableStateFlow<List<BiblioRef>>(emptyList())
    val availableBiblioRefs: StateFlow<List<BiblioRef>> = _availableBiblioRefs.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _operationSuccess = MutableStateFlow(false)
    /** Vrai après un enregistrement demandé par le bouton : l'écran se ferme. */
    val operationSuccess: StateFlow<Boolean> = _operationSuccess.asStateFlow()

    private val _isEditMode = MutableStateFlow(false)
    /** Vrai pour un référentiel déjà en base, faux pour une création. */
    val isEditMode: StateFlow<Boolean> = _isEditMode.asStateFlow()

    /** Coefficients de k1 à k5, recopiés du référentiel après chaque modification. */
    private val coefficients = List(5) { MutableStateFlow<List<CoefP>>(emptyList()) }

    private val _groupNames = MutableStateFlow(List(5) { "" })
    /** Noms des groupes k1 à k5. */
    val groupNames: StateFlow<List<String>> = _groupNames.asStateFlow()

    private var lectureSeule = false

    /** Fixée par l'écran d'après le statut de synchronisation de la fiche. */
    fun setLectureSeule(valeur: Boolean) {
        lectureSeule = valeur
    }

    /**
     * Faux en lecture seule (fiche de la base partagée ou d'un groupe) : modifications et
     * enregistrements sont alors ignorés, car la synchronisation les écarterait.
     */
    private fun ecritureAutorisee(): Boolean {
        if (lectureSeule) AppLog.d(TAG, "Écriture ignorée : fiche en lecture seule")
        return !lectureSeule
    }

    /** Ouvre l'éditeur sur un référentiel vierge. */
    fun initForNew() {
        _errorMessage.value = null
        _operationSuccess.value = false
        ouvrir(ReferenceEv(), enregistre = false)
        loadEquations()
        loadBiblioRefs()
    }

    /** Ouvre l'éditeur sur le référentiel [referenceId] ; identifiant vide : un référentiel vierge. */
    fun initForEdit(referenceId: String) {
        if (referenceId.isEmpty()) {
            initForNew()
            return
        }
        viewModelScope.launch {
            val reference = repository.getReferenceEvById(referenceId)
            if (reference != null) {
                relireEquations(reference)
                ouvrir(reference, enregistre = true)
            } else {
                _errorMessage.value = translate(LocalizationKeys.Reference.VM_REFERENCE_NOT_FOUND)
                ouvrir(ReferenceEv(), enregistre = false)
            }
            loadEquations()
            loadBiblioRefs()
        }
    }

    private fun ouvrir(reference: ReferenceEv, enregistre: Boolean) {
        reference.deduplicateCoefficients()
        // `equals` ignore les seuils : le flux garderait un référentiel déjà ouvert, modifié sans être enregistré
        _currentReference.value = ReferenceEv()
        _currentReference.value = reference
        _isEditMode.value = enregistre
        coefficients.indices.forEach { publierCoefficients(it) }
        _groupNames.value = with(reference) { listOf(nomk1, nomk2, nomk3, nomk4, nomk5) }
    }

    /** Relit les équations proposées. */
    fun loadEquations() {
        viewModelScope.launch(AppDispatchers.IO) {
            _availableEquations.value =
                    lireOuNull(TAG, "Équations illisibles") { equationRepository?.getAllEquations() }.orEmpty()
        }
    }

    /** Relit les références bibliographiques proposées. */
    fun loadBiblioRefs() {
        viewModelScope.launch(AppDispatchers.IO) {
            _availableBiblioRefs.value =
                    lireOuNull(TAG, "Bibliographie illisible") { biblioRefRepository?.getAllBiblioRefs()?.first() }
                            .orEmpty()
        }
    }

    /** Applique [changement] à une copie du référentiel (nom, espèce, stade…), qui remplace celui affiché. */
    fun updateReference(changement: ReferenceEv.() -> Unit) {
        if (!ecritureAutorisee()) return
        _currentReference.value = _currentReference.value.deepCopy().apply(changement)
    }

    /** Fixe le seuil [level] d'un nutriment ; une [value] négative le supprime. [unitEnum] : unité de masse saisie. */
    fun updateNutrientValue(
            nutrient: Nutrient,
            value: Double,
            level: Reflevel,
            unit: UnitReqEnum,
            biblioRef: BiblioRef,
            unitEnum: UnitEnum? = null
    ) {
        if (value < 0) {
            removeNutrientValue(nutrient, level)
            return
        }
        if (!ecritureAutorisee()) return
        _currentReference.value
                .definirNutriment(value, nutrient, level, unit, biblioRef, unitEnum ?: nutrient.ue)
        annoncerModification()
    }

    /** Supprime le seuil [level] d'un nutriment. */
    fun removeNutrientValue(nutrient: Nutrient, level: Reflevel) {
        if (!ecritureAutorisee()) return
        _currentReference.value.supprimerNutriment(nutrient, level)
        annoncerModification()
    }

    /**
     * Réécrit les seuils choisis dans une autre unité ([apercuConversion]) et note dans la description ce que la
     * conversion a supposé. Rien n'est enregistré avant « Enregistrer ». Faux si rien n'a changé.
     */
    fun convertirSeuils(saisie: SaisieConversion): Boolean {
        if (!ecritureAutorisee()) return false
        val reference = _currentReference.value.deepCopy()
        val apercu = reference.apercuConversion(saisie)
        if (apercu.probleme != null || apercu.lignes.isEmpty()) return false
        val trace = texteConversion(saisie, apercu)
        reference.appliquerConversion(apercu, saisie.vers)
        reference.description = listOf(reference.description, trace).filter { it.isNotBlank() }.joinToString("\n")
        _currentReference.value = reference
        annoncerModification()
        return true
    }

    private fun annoncerModification() = _forceUpdate.update { it + 1 }

    private suspend fun enregistrer(reference: ReferenceEv): Boolean =
            if (_isEditMode.value) repository.update(reference) else repository.create(reference)

    /** Enregistre à la demande de l'utilisateur ; l'issue est dans [operationSuccess] ou [errorMessage]. */
    fun saveReference() {
        if (!ecritureAutorisee()) return
        val reference = _currentReference.value
        if (reference.nom.isBlank()) {
            _errorMessage.value = translate(LocalizationKeys.Reference.VM_NAME_REQUIRED)
            return
        }
        viewModelScope.launch {
            val erreur = try {
                if (enregistrer(reference)) null else translate(LocalizationKeys.Reference.VM_SAVE_ERROR)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(TAG, "Référentiel non enregistré", e)
                translate("commun.erreurEnregistrementDetail", e.messageLisible())
            }
            _errorMessage.value = erreur
            _operationSuccess.value = erreur == null
        }
    }

    private var enregistrementEnCours = false

    /**
     * Enregistre en quittant l'éditeur, sans toucher à [operationSuccess]. [onSaved] seulement si c'est fait :
     * après un échec, dit à l'utilisateur, la saisie reste à l'écran. Un référentiel sans nom ne s'enregistre pas.
     */
    fun saveReferenceSilently(onSaved: () -> Unit = {}) {
        if (!ecritureAutorisee() || enregistrementEnCours) return
        val reference = _currentReference.value
        if (reference.nom.isBlank()) return

        enregistrementEnCours = true
        viewModelScope.launch {
            try {
                if (enregistrer(reference)) onSaved()
                else UserErrors.report(translate(LocalizationKeys.Reference.VM_SAVE_ERROR))
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                signalerEchecEnregistrement(e)
            } finally {
                enregistrementEnCours = false
            }
        }
    }

    /** Vrai si une saisie serait perdue en quittant : un des textes du référentiel est rempli. */
    fun hasUnsavedChanges(): Boolean =
            with(_currentReference.value) { listOf(nom, description, nomEnergie, nomMaladie).any { it.isNotBlank() } }

    // Équations associées : enregistrées aussitôt, sans [operationSuccess] qui fermerait l'éditeur

    /** Équation du poids corporel (null : aucune). */
    fun setEquationBWSilently(equation: Equation?) = associerEquation { equationBW = equation }

    /** Équation du besoin énergétique basal (null : aucune). */
    fun setEquationBEESilently(equation: Equation?) = associerEquation { equationBEE = equation }

    /** Équation d'énergie digestible des aliments composés (null : aucune). */
    fun setEquationDEcomSilently(equation: Equation?) = associerEquation { equationDEcom = equation }

    /** Équation d'énergie digestible des aliments bruts (null : aucune). */
    fun setEquationDErawSilently(equation: Equation?) = associerEquation { equationDEraw = equation }

    private fun associerEquation(changement: ReferenceEv.() -> Unit) {
        if (!ecritureAutorisee()) return
        lancerAssociation { repository.update(_currentReference.value.apply(changement)) }
    }

    private fun lancerAssociation(association: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                association()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(TAG, "Équations du référentiel non enregistrées", e)
                _errorMessage.value =
                        translate("commun.erreurDetail", e.messageLisible())
            }
        }
    }

    /** Équations de l'espèce du référentiel, et celles valables pour toutes ([Espece.CH], ou sans espèce). */
    private fun equationsProposees(retenir: (EquationKind) -> Boolean): List<Equation> {
        val especes = setOf(_currentReference.value.espece, Espece.CH, null)
        return _availableEquations.value.filter { retenir(it.kind) && it.specie in especes }
    }

    /** Équations d'énergie d'un besoin complémentaire (maladie), proposées pour ce référentiel. */
    fun getEnergyComplementsForCurrent(): List<Equation> = equationsProposees { it == EquationKind.ENERCOMP }

    /** Équations complétant un nutriment absent des aliments, proposées pour ce référentiel. */
    fun getComplementaryEquationsForCurrent(): List<Equation> =
            equationsProposees { it == EquationKind.COMPLEMENTARY_NUTRIENT }

    /** Équations de besoin et de maximum proposées (même règle d'espèce), avec celles déjà associées au référentiel. */
    fun getNeedEquationsForCurrent(): List<Equation> {
        val associees = _currentReference.value.equationsNut.filter { it.kind.donneUnSeuil }
        return (equationsProposees { it.donneUnSeuil } + associees).distinctBy { it.uuid }
    }

    /** Ajoute ou retire une équation complémentaire ou de besoin, et enregistre. */
    fun toggleComplementaryEquation(equation: Equation) = modifierEquationsNut { actuelles ->
        val autres = actuelles.filter { it.uuid != equation.uuid }
        if (autres.size == actuelles.size) autres + equation else autres
    }

    /** Remplace l'équation d'énergie du besoin complémentaire (null : aucune), et enregistre. */
    fun setEnergyComplement(equation: Equation?) = modifierEquationsNut { actuelles ->
        actuelles.filter { it.kind != EquationKind.ENERCOMP } + listOfNotNull(equation)
    }

    private fun modifierEquationsNut(changement: (List<Equation>) -> List<Equation>) {
        if (!ecritureAutorisee()) return
        lancerAssociation {
            val reference = _currentReference.value
            reference.equationsNut = changement(reference.equationsNut).toMutableList()
            if (repository.update(reference)) {
                repository.getReferenceEvById(reference.uuid)?.let { _currentReference.value = it }
                annoncerModification()
            } else {
                _errorMessage.value = translate(LocalizationKeys.Reference.VM_UPDATE_COMPLEMENTARY_ERROR)
            }
        }
    }

    /** À appeler une fois l'écran fermé après [operationSuccess]. */
    fun resetOperationSuccess() {
        _operationSuccess.value = false
    }

    /** Remplace les équations citées par [reference] par leur version en base ; celle citée sinon. */
    private suspend fun relireEquations(reference: ReferenceEv) {
        val depot = equationRepository ?: return
        suspend fun relue(citee: Equation?) = citee?.let { depot.getEquationById(it.uuid) ?: it }
        try {
            reference.equationBW = relue(reference.equationBW)
            reference.equationBEE = relue(reference.equationBEE)
            reference.equationDEcom = relue(reference.equationDEcom)
            reference.equationDEraw = relue(reference.equationDEraw)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w(TAG, "Équations du référentiel non relues", e)
        }
    }

    /** Coefficients du groupe [groupIndex] (0 à 4 pour k1 à k5). */
    private fun ReferenceEv.coefficients(groupIndex: Int): MutableList<CoefP> =
            when (groupIndex) {
                0 -> modk1
                1 -> modk2
                2 -> modk3
                3 -> modk4
                else -> modk5
            }

    private fun publierCoefficients(groupIndex: Int) {
        coefficients[groupIndex].value = _currentReference.value.coefficients(groupIndex).toList()
    }

    /** Renomme le groupe [groupIndex] (0 à 4 pour k1 à k5). */
    fun updateCoefficientGroupName(groupIndex: Int, name: String) {
        if (!ecritureAutorisee()) return
        with(_currentReference.value) {
            when (groupIndex) {
                0 -> nomk1 = name
                1 -> nomk2 = name
                2 -> nomk3 = name
                3 -> nomk4 = name
                4 -> nomk5 = name
            }
        }
        _groupNames.update { noms -> noms.mapIndexed { index, nom -> if (index == groupIndex) name else nom } }
    }

    /** Coefficients affichés du groupe [groupIndex] (0 à 4). */
    fun getCoefficientGroup(groupIndex: Int): List<CoefP> = coefficients[groupIndex].value

    /** Flux des coefficients du groupe [groupIndex] (0 à 4) ; toujours la même instance. */
    fun getCoefficientGroupStateFlow(groupIndex: Int): StateFlow<List<CoefP>> = coefficients[groupIndex]

    /** Ajoute un coefficient au groupe [groupIndex] (0 à 4). */
    fun addCoefficient(groupIndex: Int, description: String, coef: Double) =
            modifierCoefficients(groupIndex) {
                add(CoefP(description = description, coef = coef, groupUUID = groupIndex))
            }

    /** Retire le coefficient [coefficientIndex] du groupe [groupIndex] (0 à 4). */
    fun removeCoefficient(groupIndex: Int, coefficientIndex: Int) =
            modifierCoefficients(groupIndex) {
                if (coefficientIndex in indices) removeAt(coefficientIndex)
            }

    /** Remplace la description et la valeur du coefficient [coefficientIndex] du groupe [groupIndex] (0 à 4). */
    fun updateCoefficient(groupIndex: Int, coefficientIndex: Int, description: String, coef: Double) =
            modifierCoefficients(groupIndex) {
                // Copie : modifier l'objet partagé avec la liste affichée masquerait le changement
                getOrNull(coefficientIndex)?.let {
                    this[coefficientIndex] = it.copy(description = description, coef = coef)
                }
            }

    private fun modifierCoefficients(groupIndex: Int, changement: MutableList<CoefP>.() -> Unit) {
        if (!ecritureAutorisee()) return
        _currentReference.value.coefficients(groupIndex).changement()
        publierCoefficients(groupIndex)
    }

    private companion object {
        const val TAG = "NewReferenceEvViewModel"
    }
}
