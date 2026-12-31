package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientEnergy
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientOther
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.aujourdhui
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Édition d'un aliment : fiche [alimentUuid], ou nouvelle fiche si null. Sans [biblioRefRepository],
 * aucune publication n'est proposée.
 */
class FoodEditViewModel(
        private val foodRepository: FoodRepository,
        alimentUuid: String? = null,
        private val biblioRefRepository: BiblioRefRepository? = null
) : ViewModel(porteeViewModel()) {
    private val _alimentState = MutableStateFlow(AlimentEv(uuid = genUUID(), rationUUID = null))
    val alimentState: StateFlow<AlimentEv> = _alimentState.asStateFlow()

    private val _selectedBiblioRefs = MutableStateFlow<List<BiblioRef>>(emptyList())
    /** Publications de l'aliment, enregistrées avec lui. */
    val selectedBiblioRefs: StateFlow<List<BiblioRef>> = _selectedBiblioRefs.asStateFlow()

    private val _availableBiblioRefs = MutableStateFlow<List<BiblioRef>>(emptyList())
    val availableBiblioRefs: StateFlow<List<BiblioRef>> = _availableBiblioRefs.asStateFlow()

    /** Nutriments saisissables, dans l'ordre d'affichage, puis les nutriments personnalisés. */
    private val _allNutrients = mutableStateListOf<Nutrient>().apply {
        addAll(NutrientMain.entries)
        addAll(NutrientLipid.entries)
        addAll(NutrientMacro.entries)
        addAll(NutrientMin.entries)
        addAll(NutrientVitam.entries)
        addAll(AAEnum.entries)
        addAll(NutrientEnergy.entries)
        addAll(NutrientAnalysis.entries)
        addAll(NutrientOther.entries)
    }

    init {
        lancerLecture { recenserNutrimentsPersonnalises() }
        lancerLecture { _availableBiblioRefs.value = biblioRefRepository?.getAllBiblioRefs()?.first().orEmpty() }
        if (!alimentUuid.isNullOrBlank()) lancerLecture { ouvrir(alimentUuid) }
    }

    private fun lancerLecture(lecture: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                lecture()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e("FoodEditViewModel", "Lecture impossible", e)
            }
        }
    }

    private suspend fun ouvrir(uuid: String) {
        val aliment = foodRepository.getFood(uuid) ?: return
        _alimentState.value = aliment
        _selectedBiblioRefs.value = aliment.biblioRefs
        aliment.valMap.keys.filterIsInstance<CustomNutrient>().forEach(CustomNutrientRegistry::register)
        ajouterManquants(aliment.valMap.keys)
    }

    /** Un nutriment de la base que l'application ne connaît pas a été créé par l'utilisateur. */
    private suspend fun recenserNutrimentsPersonnalises() {
        foodRepository.getDistinctNutrientLabels().forEach(NutrientResolver::resolveStoredLabel)
        ajouterManquants(CustomNutrientRegistry.all())
    }

    /** Ajoute à la liste les [nutrients] dont le label n'y est pas encore. */
    private fun ajouterManquants(nutrients: Collection<Nutrient>) {
        val labels = _allNutrients.mapTo(HashSet()) { it.label }
        val manquants = nutrients.filter { labels.add(it.label) }
        if (manquants.isNotEmpty()) _allNutrients.addAll(manquants)
    }

    /** Nutriments saisissables, avec ceux que d'autres écrans ont créés depuis l'ouverture. */
    fun getAllNutrients(): List<Nutrient> {
        ajouterManquants(CustomNutrientRegistry.all())
        return _allNutrients
    }

    /** Attache [ref] à l'aliment, une seule fois. */
    fun addBiblioRef(ref: BiblioRef) =
            _selectedBiblioRefs.update { refs -> if (refs.any { it.uuid == ref.uuid }) refs else refs + ref }

    fun removeBiblioRef(ref: BiblioRef) =
            _selectedBiblioRefs.update { refs -> refs.filter { it.uuid != ref.uuid } }

    /** Crée un nutriment personnalisé ; null si le nom ou l'unité ne convient pas ([estValide]). */
    fun addCustomNutrient(name: String, unit: String): Nutrient? {
        if (!estValide(name, unit)) return null
        return CustomNutrientRegistry.registerFromRaw(name.trim(), unit).also { ajouterManquants(listOf(it)) }
    }

    /**
     * Renomme un nutriment personnalisé ou change son unité ; null si la saisie ne convient pas
     * ([estValide]). Son label ne change pas : la base s'en sert d'identifiant.
     */
    fun updateCustomNutrient(original: CustomNutrient, newName: String, newUnit: String): CustomNutrient? {
        if (!estValide(newName, newUnit, sauf = original)) return null
        val modifie = CustomNutrient(
                displayName = newName.trim(),
                label = original.label,
                unite = newUnit,
                ue = UnitEnum.fromDisplayName(newUnit),
                category = original.getMNE()
        )
        deleteCustomNutrient(original)
        CustomNutrientRegistry.register(modifie)
        _allNutrients.add(modifie)
        return modifie
    }

    /** Vrai si l'unité est connue et si le nom, une fois normalisé, n'est pas déjà pris (hors [sauf]). */
    private fun estValide(nom: String, unite: String, sauf: CustomNutrient? = null): Boolean {
        if (nom.isBlank() || unite.isBlank() || UnitEnum.fromDisplayName(unite) == UnitEnum.NO) return false
        val label = NutrientResolver.normalizeLabel(nom.trim())
        return getAllNutrients().none { it.label != sauf?.label && NutrientResolver.normalizeLabel(it.label) == label }
    }

    /** Retire un nutriment personnalisé des listes ; les valeurs déjà enregistrées restent en base. */
    fun deleteCustomNutrient(nutrient: CustomNutrient) {
        CustomNutrientRegistry.removeByLabel(nutrient.label)
        _allNutrients.removeAll { it.label == nutrient.label }
    }

    /** Enregistre [aliment], nouveau ou modifié, avec les publications choisies ; un échec remonte à la vue. */
    suspend fun saveAliment(aliment: AlimentEv) {
        val aEnregistrer = aliment.copy(
                lastUpdateDate = aujourdhui().toString(),
                biblioRefs = _selectedBiblioRefs.value
        )
        if (foodRepository.getFoodById(aEnregistrer.uuid) != null) {
            foodRepository.updateFood(aEnregistrer)
        } else {
            foodRepository.insertFood(aEnregistrer)
        }
        _alimentState.value = aEnregistrer
    }
}
