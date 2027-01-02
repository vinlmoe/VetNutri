package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.CalculMetabolique
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.TendanceCentrale
import fr.vetbrain.vetnutri_mp.Data.VariablesEtape
import fr.vetbrain.vetnutri_mp.Data.matiereSecheKg
import fr.vetbrain.vetnutri_mp.Data.partDeFourrage
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.CrossConsultationAnalysis
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Repository.AnimalRepository
import fr.vetbrain.vetnutri_mp.Repository.ConsultationRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Utils.EquationEvaluator
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlin.math.pow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Rang d'une consultation sans date : avant toutes les autres. */
private val SANS_DATE = LocalDate(1900, 1, 1)

/** La consultation la plus récente de chaque animal : c'est elle qui représente la copie d'un étudiant. */
internal fun List<CrossConsultationAnalysisViewModel.ConsultationItem>.derniereParAnimal() =
    groupBy { it.animalId }.values.mapNotNull { items -> items.maxByOrNull { it.rawDate ?: SANS_DATE } }

/**
 * Énergie totale (kcal) d'une ration : `Ration.getDensiteEnergetiqueMoyenne()` donne déjà des kcal par
 * gramme de ration, et non pour 100 g. Fonction pure, testée sans le ViewModel.
 */
internal fun energyTotalKcalFromDensity(densiteKcalParGramme: Double, quantiteTotaleGrammes: Double): Double =
    densiteKcalParGramme * quantiteTotaleGrammes

/**
 * Statistiques descriptives d'une série (écart-type de population). Les valeurs nulles ou négatives
 * sont des nutriments non renseignés : elles sont écartées. Null si aucune valeur ne reste.
 */
internal fun statistiquesDescriptives(
    nom: String,
    valeurs: List<Double>
): CrossConsultationAnalysisViewModel.NutrientStat? {
    val retenues = valeurs.filter { it > 0.0 && it.isFinite() }
    if (retenues.isEmpty()) return null
    val tendance = TendanceCentrale(retenues)
    return CrossConsultationAnalysisViewModel.NutrientStat(
        name = nom, mean = tendance.moyenne, stdDev = tendance.ecartType, median = tendance.mediane,
        min = tendance.triees.first(), max = tendance.triees.last(), count = retenues.size
    )
}

/**
 * Compare, nutriment par nutriment, les rations actuelles aux rations proposées : statistiques de
 * chaque groupe et écart relatif des moyennes. Les nutriments absents des deux groupes sont omis.
 */
internal fun comparerStatistiques(
    actuelles: List<CrossConsultationAnalysisViewModel.RationSummary>,
    proposees: List<CrossConsultationAnalysisViewModel.RationSummary>
): List<CrossConsultationAnalysisViewModel.NutrientComparison> {
    val cles = (actuelles + proposees).flatMap { it.nutrientValues.keys }.distinct().sorted()
    return cles.mapNotNull { cle ->
        val a = statistiquesDescriptives(cle, actuelles.mapNotNull { it.nutrientValues[cle] })
        val b = statistiquesDescriptives(cle, proposees.mapNotNull { it.nutrientValues[cle] })
        if (a == null && b == null) null else CrossConsultationAnalysisViewModel.NutrientComparison(cle, a, b)
    }
}

/**
 * Analyse croisée : consultations de tous les animaux (celles qui ont un référentiel), filtrées puis
 * sélectionnées ; les rations de la sélection sont comparées, ou notées comme des copies d'examen.
 */
class CrossConsultationAnalysisViewModel(
    private val animalRepository: AnimalRepository,
    private val consultationRepository: ConsultationRepository,
    private val referenceEvRepository: ReferenceEvRepositoryInterface,
    private val equations: EquationSource
) : ViewModel() {

    /** Une consultation d'un animal et ses rations, prêtes à comparer ; [examId] vide hors examen. */
    data class ConsultationItem(
        val consultationId: String,
        val animalId: String,
        val animalName: String,
        val objective: String,
        val dateLabel: String,
        val referenceLabel: String?,
        val referenceId: String?,
        val speciesLabel: String,
        val rationCount: Int,
        val totalRationQuantity: Double,
        val rations: List<RationSummary>,
        val espece: Espece,
        val rawDate: LocalDate?,
        val keywordIds: List<String>,
        val examId: String? = null,
        val studentIdentifier: String? = null,
        val examExerciseId: String? = null,
        val adviceText: String = ""
    )

    /**
     * Une ration : quantités en grammes, énergies en kcal, densité en kcal/g, apports absolus par nutriment ; null :
     * mesure inconnue.
     */
    data class RationSummary(
        val rationId: String,
        val name: String,
        val actual: Boolean,
        val quantity: Double,
        val energyTotalKcal: Double?,
        val energyDensity: Double?,
        val beeKcal: Double?,
        val animalWeightKg: Double?,
        val animalMetabolicWeightKg: Double?,
        val proteins: Double?,
        val nutrientValues: Map<String, Double?>,
        val ratioValues: Map<String, Double>,
        val ingredients: List<IngredientSummary>,
        val animalName: String,
        val consultationDate: String,
        val referenceLabel: String?,
        val speciesLabel: String
    )

    data class IngredientSummary(val name: String, val quantity: Double)

    /** Contenu de la sélection à analyser. */
    data class SelectionSummary(
        val selectedCount: Int = 0,
        val distinctAnimals: Int = 0,
        val distinctReferences: Int = 0,
        val totalRations: Int = 0
    )

    /** Statistiques d'un nutriment sur un groupe de rations ([statistiquesDescriptives]). */
    data class NutrientStat(
        val name: String,
        val mean: Double,
        val stdDev: Double,
        val median: Double,
        val min: Double,
        val max: Double,
        /** Nombre de rations où le nutriment est renseigné. */
        val count: Int = 0
    )

    /** Un nutriment : rations actuelles et proposées côte à côte. */
    data class NutrientComparison(
        val label: String,
        val actual: NutrientStat?,
        val proposed: NutrientStat?
    ) {
        /** Écart relatif (%) de la moyenne proposée à la moyenne actuelle. */
        val ecartPourcent: Double?
            get() {
                val a = actual?.mean ?: return null
                val b = proposed?.mean ?: return null
                return if (a > 0.0) 100.0 * (b - a) / a else null
            }
    }

    /** Filtres de la liste ; un champ vide ne filtre pas. */
    private data class Filtres(
        val mots: List<String>,
        val espece: Espece?,
        val motsCles: Set<String>,
        val examId: String,
        val exerciseId: String
    ) {
        fun retient(item: ConsultationItem, texteIndexe: String): Boolean =
            Recherche.correspond(mots, texteIndexe) &&
                (espece == null || item.espece == espece) &&
                (motsCles.isEmpty() || item.keywordIds.any { it in motsCles }) &&
                memeCode(item.examId, examId) && memeCode(item.examExerciseId, exerciseId)

        private fun memeCode(code: String?, cherche: String) =
            cherche.isEmpty() || code.equals(cherche, ignoreCase = true)
    }

    private val _items = MutableStateFlow<List<ConsultationItem>>(emptyList())
    private val _searchQuery = MutableStateFlow("")
    private val _speciesFilter = MutableStateFlow<Espece?>(null)
    private val _keywordFilter = MutableStateFlow<Set<String>>(emptySet())
    private val _examIdFilter = MutableStateFlow("")
    private val _examExerciseIdFilter = MutableStateFlow("")
    private val _selectedIds = MutableStateFlow<Set<String>>(emptySet())
    private val _isLoading = MutableStateFlow(false)
    private val _availableKeywords = MutableStateFlow<List<ConsultationKeyword>>(emptyList())

    val isLoading: StateFlow<Boolean> = _isLoading
    val searchQuery: StateFlow<String> = _searchQuery
    val speciesFilter: StateFlow<Espece?> = _speciesFilter
    val keywordFilter: StateFlow<Set<String>> = _keywordFilter
    val examIdFilter: StateFlow<String> = _examIdFilter
    val examExerciseIdFilter: StateFlow<String> = _examExerciseIdFilter
    val selectedIds: StateFlow<Set<String>> = _selectedIds
    val availableKeywords: StateFlow<List<ConsultationKeyword>> = _availableKeywords
    val allItems: StateFlow<List<ConsultationItem>> = _items

    private val filtres = combine(
        _searchQuery, _speciesFilter, _keywordFilter, _examIdFilter, _examExerciseIdFilter
    ) { requete, espece, motsCles, examId, exerciseId ->
        Filtres(Recherche.mots(requete), espece, motsCles, examId.trim(), exerciseId.trim())
    }

    /** Consultations et leur texte cherché, calculé une fois par chargement. */
    private val itemsIndexes = _items.map { items ->
        items.map {
            it to Recherche.indexer(
                it.animalName, it.dateLabel, it.objective, it.referenceLabel,
                it.examId, it.studentIdentifier, it.examExerciseId
            )
        }
    }

    /** Consultations que laissent voir les filtres, de la plus ancienne à la plus récente. */
    val consultations: StateFlow<List<ConsultationItem>> =
        combine(itemsIndexes, filtres) { items, f ->
            items.filter { (item, texte) -> f.retient(item, texte) }.map { it.first }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val summary: StateFlow<SelectionSummary> =
        combine(_selectedIds, _items) { ids, items ->
            // Toutes les consultations sélectionnées, même masquées par un filtre :
            // ce sont elles que l'analyse utilise.
            val selected = items.filter { it.consultationId in ids }
            SelectionSummary(
                selectedCount = selected.size,
                distinctAnimals = selected.distinctBy { it.animalId }.size,
                distinctReferences = selected.mapNotNull { it.referenceLabel }.distinct().size,
                totalRations = selected.sumOf { it.rationCount }
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SelectionSummary())

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setExamIdFilter(value: String) {
        _examIdFilter.value = value
    }

    fun setExamExerciseIdFilter(value: String) {
        _examExerciseIdFilter.value = value
    }

    fun setSpeciesFilter(espece: Espece?) {
        _speciesFilter.value = espece
    }

    private fun Set<String>.basculer(id: String): Set<String> = if (id in this) this - id else this + id

    fun toggleKeywordFilter(keywordId: String) {
        _keywordFilter.value = _keywordFilter.value.basculer(keywordId)
    }

    fun clearKeywordFilter() {
        _keywordFilter.value = emptySet()
    }

    fun toggleSelection(id: String) {
        _selectedIds.value = _selectedIds.value.basculer(id)
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    fun selectAllVisible(ids: List<String>) {
        _selectedIds.value += ids
    }

    fun deselectAllVisible(ids: List<String>) {
        _selectedIds.value -= ids.toSet()
    }

    /** Rations de la sélection : actuelles, proposées, ou toutes si [actualOnly] est null. */
    fun getSelectedRations(actualOnly: Boolean?): List<RationSummary> {
        val ids = _selectedIds.value
        return _items.value
            .filter { it.consultationId in ids }
            .flatMap { it.rations }
            .filter { actualOnly == null || it.actual == actualOnly }
    }

    /** Rations actuelles et proposées de la sélection, comparées nutriment par nutriment. */
    fun compareNutrientStats(): List<NutrientComparison> =
        comparerStatistiques(getSelectedRations(actualOnly = true), getSelectedRations(actualOnly = false))

    /** Statistiques d'une série de valeurs déjà exprimées (graphique en cours). */
    fun describe(values: List<Double>): NutrientStat? = statistiquesDescriptives("", values)

    /** Relit les consultations de tous les animaux ; seules celles qui ont un référentiel sont comparables. */
    fun loadConsultations() {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                _availableKeywords.value = consultationRepository.getAllKeywords()
                val references = mutableMapOf<String, ReferenceEv?>()
                val animaux = animalRepository.getAllAnimals()
                val consultations = consultationRepository.getConsultationsForAnimals(animaux.map { it.uuid })
                val items = animaux.flatMap { animal ->
                    consultations[animal.uuid].orEmpty().mapNotNull { consultation ->
                        val referenceId = consultation.referenceGeneraleId
                        // Une copie d'examen se note même si l'étudiant n'a pas choisi de référentiel
                        if (referenceId == null && animal.examExerciseId.isNullOrBlank()) return@mapNotNull null
                        // Un même référentiel sert à beaucoup de consultations : lu une fois
                        if (referenceId != null && referenceId !in references) {
                            references[referenceId] = referenceEvRepository.getReferenceEvById(referenceId)
                        }
                        mapConsultation(animal, consultation, referenceId?.let { references[it] })
                    }
                }
                _items.value = items.sortedBy { it.rawDate ?: SANS_DATE }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                UserErrors.report(translate("commun.erreurDetail", e.messageLisible()), e)
            } finally {
                _isLoading.value = false
            }
        }
    }

    private suspend fun mapConsultation(
        animal: AnimalEv,
        consultation: ConsultationEv,
        reference: ReferenceEv?
    ): ConsultationItem {
        val animalName = animal.nom.ifBlank { translate(CrossConsultationAnalysis.ANIMAL_NO_NAME) }
        val dateLabel = consultation.date?.toString() ?: translate("commun.dateInconnue")
        val espece = animal.getEspece()
        val speciesLabel = espece.translateEnum()
        val beeConsultation = computeBeeKcal(consultation, reference)
        val rations = consultation.rations.map { ration ->
            // Plan évolutif : poids, variables et BEE propres à l'étape
            val etape = VariablesEtape.consultationPourEtape(consultation, ration)
            val poids = etape.poidsKg()?.takeIf { it > 0.0 }
            val quantite = ration.getQuantiteTotale()
            val densite = ration.densiteEnergetiqueConnue(reference, equations)
            val nutriments = buildNutrientValues(ration, reference)
            RationSummary(
                rationId = ration.uuid,
                name = ration.name.ifBlank { translate(CrossConsultationAnalysis.RATION_FALLBACK) },
                actual = ration.actual,
                quantity = quantite,
                energyTotalKcal = densite?.let { energyTotalKcalFromDensity(it, quantite) },
                energyDensity = densite,
                beeKcal = if (etape === consultation) beeConsultation else computeBeeKcal(etape, reference),
                animalWeightKg = poids,
                animalMetabolicWeightKg = poids?.pow(0.75),
                proteins = nutriments[NutrientMain.PROTEINE.label],
                nutrientValues = nutriments,
                ratioValues = buildRatioValues(nutriments, ration.matiereSecheKg()),
                ingredients = ration.alimentMutableList.map {
                    IngredientSummary(
                        name = it.aliment?.nom ?: translate(CrossConsultationAnalysis.INGREDIENT_NO_NAME),
                        quantity = it.quantite
                    )
                },
                animalName = animalName,
                consultationDate = dateLabel,
                referenceLabel = reference?.nom,
                speciesLabel = speciesLabel
            )
        }
        return ConsultationItem(
            consultationId = consultation.uuid,
            animalId = animal.uuid,
            animalName = animalName,
            objective = consultation.objectConsult.ifBlank { translate(CrossConsultationAnalysis.OBJECTIVE_NONE) },
            dateLabel = dateLabel,
            referenceLabel = reference?.nom,
            referenceId = consultation.referenceGeneraleId,
            speciesLabel = speciesLabel,
            rationCount = rations.size,
            totalRationQuantity = rations.sumOf { it.quantity },
            rations = rations,
            espece = espece,
            rawDate = consultation.date,
            keywordIds = consultation.keywordIds.toList(),
            examId = animal.examStudentNumber,
            studentIdentifier = animal.examStudentId,
            examExerciseId = animal.examExerciseId,
            adviceText = listOf(
                consultation.prescriptionAdditionalText, consultation.cRendu, consultation.observation
            ).joinToString(" ")
        )
    }

    private fun ConsultationEv.poidsKg(): Double? = effectiveWeight ?: weight

    /** Besoin énergétique d'entretien (kcal/j) ; null si le poids ou une variable de l'équation manque. */
    private fun computeBeeKcal(consultation: ConsultationEv, reference: ReferenceEv?): Double? {
        val poids = consultation.poidsKg() ?: return null
        // Sans équation : besoin d'entretien d'un chien
        if (reference?.equationBEE?.equationScript.isNullOrBlank()) {
            return EquationEvaluator.calculerBesoinEnergetiqueBase(poids)
        }
        return CalculMetabolique.besoinEnergetiqueStandard(poids, reference, consultation.suppVarp)
            ?.takeIf { it > 0.0 }
    }

    /** Apport absolu de la ration en chaque nutriment, par code ; null s'il n'est renseigné dans aucun aliment. */
    private fun buildNutrientValues(ration: Ration, reference: ReferenceEv?): Map<String, Double?> =
        (NUTRIMENTS + NutrientAnalysis.MSFourrage).associate { it.label to ration.getNutrient(it, reference) }

    private fun buildRatioValues(
        nutriments: Map<String, Double?>,
        matiereSecheKg: Double?
    ): Map<String, Double> {
        fun rapport(numerateur: Nutrient, denominateur: Nutrient): Double {
            val diviseur = nutriments[denominateur.label] ?: 0.0
            return if (diviseur > 0.0) (nutriments[numerateur.label] ?: 0.0) / diviseur else 0.0
        }
        return NutrientAnalysis.entries.associate { ratio ->
            ratio.label to when (ratio) {
                NutrientAnalysis.NaK -> rapport(NutrientMacro.K, NutrientMacro.NA)
                NutrientAnalysis.PCa -> rapport(NutrientMacro.CAL, NutrientMacro.PHOS)
                NutrientAnalysis.o6o3 -> rapport(NutrientLipid.O6, NutrientLipid.O3)
                NutrientAnalysis.ZnCu -> rapport(NutrientMin.ZN, NutrientMin.CU)
                NutrientAnalysis.PhosphProt -> rapport(NutrientMain.PROTEINE, NutrientMacro.PHOS)
                // Inconnue si l'humidité d'un aliment l'est
                NutrientAnalysis.PartFourrage ->
                    partDeFourrage(nutriments[NutrientAnalysis.MSFourrage.label] ?: 0.0, matiereSecheKg) ?: 0.0
                else -> nutriments[ratio.label] ?: 0.0
            }
        }
    }

    private companion object {
        val NUTRIMENTS: List<Nutrient> = NutrientMain.entries + NutrientMacro.entries + NutrientMin.entries +
            NutrientVitam.entries + NutrientLipid.entries
    }
}
