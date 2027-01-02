package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.AnalyseTroupeau
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.AnnulationRation
import fr.vetbrain.vetnutri_mp.Data.BilanEtape
import fr.vetbrain.vetnutri_mp.Data.BilanPlanEvolutif
import fr.vetbrain.vetnutri_mp.Data.CalculMetabolique
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Data.LigneApportTroupeau
import fr.vetbrain.vetnutri_mp.Data.ParametresTypeTroupeau
import fr.vetbrain.vetnutri_mp.Data.PlanEvolutif
import fr.vetbrain.vetnutri_mp.Data.PreferencesApplication
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationAggregator
import fr.vetbrain.vetnutri_mp.Data.RationAnalysisCalculations
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.VariablesEtape
import fr.vetbrain.vetnutri_mp.Data.WeightDate
import fr.vetbrain.vetnutri_mp.Data.ajouterOuCumulerAliment
import fr.vetbrain.vetnutri_mp.Data.annulerModificationRation
import fr.vetbrain.vetnutri_mp.Data.avecBesoinsCalcules
import fr.vetbrain.vetnutri_mp.Data.avecParametresType
import fr.vetbrain.vetnutri_mp.Data.consultationDeSuivi
import fr.vetbrain.vetnutri_mp.Data.derniereDatee
import fr.vetbrain.vetnutri_mp.Data.dupliquer
import fr.vetbrain.vetnutri_mp.Data.especesTroupeau
import fr.vetbrain.vetnutri_mp.Data.facteursRepartitionTroupeau
import fr.vetbrain.vetnutri_mp.Data.parametresTroupeauNouvelleConsultation
import fr.vetbrain.vetnutri_mp.Data.parametresType
import fr.vetbrain.vetnutri_mp.Data.pourTypeTroupeau
import fr.vetbrain.vetnutri_mp.Data.quantitesCouvrantLeBesoin
import fr.vetbrain.vetnutri_mp.Data.rationAjusteeTroupeau
import fr.vetbrain.vetnutri_mp.Data.rationParAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.RationAnalysisScope
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Ration as RationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.AnimalRepository
import fr.vetbrain.vetnutri_mp.Repository.ConseilRepository
import fr.vetbrain.vetnutri_mp.Repository.ConsultationRepository
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.Repository.RecipeRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.EquationEvaluator
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.aujourdhui
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.orUserError
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/** Sections de la fiche d'un animal. */
enum class AnimalDetailSection {
    IDENTIFICATION,
    CONSULTATIONS,
    RATIONS,

    /** Analyse graphique des rations. */
    GRAPHIQUE,

    /** Analyse graphique d'une sélection d'aliments. */
    GRAPHIQUE_ALIMENTS,
    EXPORT,

    /** Questions d'une épreuve, ou sa correction : seulement si l'écran les donne. */
    QUESTIONS
}

/**
 * Fiche d'un animal ou d'un troupeau : consultations, rations et plans évolutifs, besoins et analyses,
 * pesées. Toute modification est affichée aussitôt puis enregistrée ; une fiche ouverte en lecture seule
 * n'écrit rien.
 */
class AnimalDetailViewModel(
    private val consultationRepository: ConsultationRepository,
    private val animalRepository: AnimalRepository,
    private val referenceRepository: ReferenceEvRepositoryInterface,
    private val preferencesRepository: PreferencesRepository,
    private val foodRepository: FoodRepository,
    /** Équations lues par les calculs de la fiche, dans le ViewModel comme à l'écran. */
    val equations: EquationSource,
    private val recipeRepository: RecipeRepository? = null,
    private val conseilRepository: ConseilRepository? = null
) : ViewModel(porteeViewModel()) {
    private val _animal = MutableStateFlow<AnimalEv?>(null)
    val animal: StateFlow<AnimalEv?> = _animal.asStateFlow()

    /**
     * Préférences de l'application (praticien, nutriments affichés), partagées avec l'écran
     * Paramètres : une modification y est visible ici sans recharger. null avant la première lecture.
     */
    val preferences: StateFlow<PreferencesApplication?> = preferencesRepository.preferencesFlow

    private val recettes: RecipeRepository
        get() = recipeRepository ?: error("dépôt des recettes non fourni")

    /** Recettes de l'utilisateur, pour le dialogue de recettes de l'onglet Rations. */
    val recipeLibrary: RecipeLibrary = object : RecipeLibrary {
        override suspend fun loadRecipes(): List<Ration> {
            val liste = recettes.getAllRecipes()
            val aliments = alimentsCites(liste.flatMap { it.alimentMutableList })
            return liste.map { recette ->
                recette.copy(
                    alimentMutableList = recette.alimentMutableList
                        .map { it.copy(aliment = aliments[it.refAlimUnif]) }
                        .toMutableList()
                )
            }
        }

        override suspend fun cloneRecipe(recipeId: String) {
            recettes.cloneRecipe(recipeId)
        }

        override suspend fun deleteRecipe(recipeId: String) = recettes.deleteRecipe(recipeId)

        override suspend fun createRecipe(name: String) {
            recettes.createRecipe(name, null, null)
        }
    }

    private val _selectedConsultation = MutableStateFlow<ConsultationEv?>(null)
    val selectedConsultation: StateFlow<ConsultationEv?> = _selectedConsultation.asStateFlow()

    private val _selectedRation = MutableStateFlow<Ration?>(null)
    val selectedRation: StateFlow<Ration?> = _selectedRation.asStateFlow()

    private val _rationAnalysisScope = MutableStateFlow(RationAnalysisScope.RATION_UNIQUE)

    /**
     * Périmètre d'analyse : ration unique (défaut) ou agrégat de toutes les rations actuelles / proposées
     * de la consultation, en moyenne pondérée par le coefficient de chaque ration.
     */
    val rationAnalysisScope: StateFlow<RationAnalysisScope> = _rationAnalysisScope.asStateFlow()

    /** Ration individuelle à restaurer quand on quitte un périmètre groupé. */
    private var rationAvantGroupe: Ration? = null

    private val _currentSection = MutableStateFlow(AnimalDetailSection.IDENTIFICATION)
    val currentSection: StateFlow<AnimalDetailSection> = _currentSection.asStateFlow()

    var isEditingConsultation by mutableStateOf(false)
        private set

    /** Saisie d'une pesée ouverte. */
    var isAddingWeight by mutableStateOf(false)
        private set

    private val _showFullScreenEdit = MutableStateFlow(false)

    /** Éditeur de consultation affiché en plein écran. */
    val showFullScreenEdit: StateFlow<Boolean> = _showFullScreenEdit.asStateFlow()

    private val _lectureSeule = MutableStateFlow(false)

    /** Fiche ouverte en lecture seule (copie d'examen consultée depuis la notation, cas reçu pour avis). */
    val lectureSeule: StateFlow<Boolean> = _lectureSeule.asStateFlow()

    /** Catalogue d'aliments sans leurs valeurs nutritionnelles, tenu à jour par le dépôt. */
    val availableFoods: StateFlow<List<AlimentEv>> = foodRepository.observeAllFoods()
        .catch { AppLog.e(TAG, "Aliments illisibles", it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /**
     * Sérialise les enregistrements de consultation : sans cela, deux sauvegardes lancées coup sur coup
     * (ex. éditions rapides d'un plan évolutif) peuvent se terminer dans le désordre et la plus ancienne
     * écraser la plus récente.
     */
    private val consultationSaveMutex = Mutex()

    /** Modifications déjà affichées, dont l'enregistrement est lancé et pas encore fini. */
    private var enregistrementsPrevus = 0

    /** Enregistrement du formulaire plein écran en cours : un second appui ne le relance pas. */
    private var enregistrementEnCours = false

    /** Une modification affichée n'est pas encore écrite. */
    val enregistrementsEnCours: Boolean get() = enregistrementsPrevus > 0 || enregistrementEnCours

    /** Consultation sélectionnée avant la création d'un brouillon : on y revient en cas d'annulation. */
    private var consultationAvantBrouillon: String? = null

    private val _consultationSuivie = MutableStateFlow<String?>(null)

    /** Brouillon de consultation de suivi en cours de saisie (son identifiant). */
    val consultationSuivie: StateFlow<String?> = _consultationSuivie.asStateFlow()

    private val _annulationRation = MutableStateFlow<AnnulationRation?>(null)

    /** Dernière suppression ou dernier ajustement encore annulable, proposé dans un message. */
    val annulationRation: StateFlow<AnnulationRation?> = _annulationRation.asStateFlow()

    private val _typeExpressionBesoin = MutableStateFlow<TypeExpressionBesoin?>(null)

    /** Expression des besoins préférée pour l'espèce de l'animal. */
    val typeExpressionBesoin: StateFlow<TypeExpressionBesoin?> = _typeExpressionBesoin.asStateFlow()

    private val _typeExpressionBesoinOverride = MutableStateFlow<TypeExpressionBesoin?>(null)

    /** Expression des besoins choisie pour cette fiche seulement (non enregistrée), prioritaire. */
    val typeExpressionBesoinOverride: StateFlow<TypeExpressionBesoin?> = _typeExpressionBesoinOverride.asStateFlow()

    // Recherches d'aliments, gardées d'un écran à l'autre et réinitialisées au changement d'animal
    private val _addAlimentFilters = MutableStateFlow(FoodSearchFilters())
    val addAlimentFilters: StateFlow<FoodSearchFilters> = _addAlimentFilters.asStateFlow()
    private val _addAlimentSelectedFoodId = MutableStateFlow<String?>(null)
    val addAlimentSelectedFoodId: StateFlow<String?> = _addAlimentSelectedFoodId.asStateFlow()
    private val _analyseSelectionFilters = MutableStateFlow(FoodSearchFilters())
    val analyseSelectionFilters: StateFlow<FoodSearchFilters> = _analyseSelectionFilters.asStateFlow()

    private val references = ReferencesConsultation(referenceRepository, consultationRepository, viewModelScope)
    val availableReferences: StateFlow<List<ReferenceEv>> = references.availableReferences
    val availableKeywords: StateFlow<List<ConsultationKeyword>> = references.availableKeywords

    /** Résultats d'un même calcul, publiés ensemble pour ne jamais afficher un état partiel. */
    private data class ValeursMetaboliques(
        val referenceUtilisee: ReferenceEv? = null,
        /** Poids (kg) réellement utilisé : celui de l'étape pour un plan évolutif. */
        val poidsCorps: Double? = null,
        val poidsMetabolique: Double? = null,
        val besoinEnergetiqueStandard: Double? = null,
        val besoinEnergetiqueTotal: Double? = null,
        /** Variables des équations (étape comprise), pour les référentiels maladies. */
        val variables: List<SupplementalvariableP> = emptyList()
    )

    private val _valeursMetaboliques = MutableStateFlow(ValeursMetaboliques())

    private fun <T> valeur(lecture: (ValeursMetaboliques) -> T?): StateFlow<T?> =
        _valeursMetaboliques.map(lecture).stateIn(viewModelScope, PARTAGE_ECRAN, null)

    /** Référentiel de l'analyse, besoins calculés compris ([avecBesoinsCalcules]). */
    val referenceUtilisee: StateFlow<ReferenceEv?> = valeur { it.referenceUtilisee }
    val poidsMetabolique: StateFlow<Double?> = valeur { it.poidsMetabolique }
    val besoinEnergetiqueStandard: StateFlow<Double?> = valeur { it.besoinEnergetiqueStandard }
    val besoinEnergetiqueTotal: StateFlow<Double?> = valeur { it.besoinEnergetiqueTotal }

    /**
     * Poids (kg) utilisé pour les besoins de la ration sélectionnée : poids propre de l'étape pour
     * un plan évolutif, sinon poids effectif de la consultation.
     */
    val poidsEffectif: StateFlow<Double?> = valeur { it.poidsCorps }

    /** Référentiels maladies de la consultation, avec les besoins calculés pour l'animal analysé. */
    val referencesMaladiesUtilisees: StateFlow<List<ReferenceEv>> =
        combine(_selectedConsultation, references.availableReferences, _valeursMetaboliques) { c, disponibles, v ->
            disponibles.maladiesDe(c).map {
                it.avecBesoinsCalcules(v.poidsCorps, v.poidsMetabolique, v.besoinEnergetiqueStandard, v.variables)
            }
        }.stateIn(viewModelScope, PARTAGE_ECRAN, emptyList())

    private val _energieAdditionnelle = MutableStateFlow<Double?>(0.0)

    /** Énergie (kcal/j) ajoutée par les référentiels maladies ; null si une de leurs variables n'est pas saisie. */
    val energieAdditionnelle: StateFlow<Double?> = _energieAdditionnelle.asStateFlow()

    private val _bilansEtapes = MutableStateFlow<Map<String, BilanEtape>>(emptyMap())

    /** Bilans par UUID d'étape, pour la synthèse du plan évolutif. */
    val bilansEtapes: StateFlow<Map<String, BilanEtape>> = _bilansEtapes.asStateFlow()

    private var calculValeurs: Job? = null
    private var calculBilans: Job? = null
    private var calculEnergieAdditionnelle: Job? = null
    private var consultationEnergieAdditionnelle: String? = null

    // Troupeau : les rations sont saisies en quantités pour tout le groupe. Choisir un type d'animaux fait
    // analyser la ration d'un animal de ce type (quantités × Bᵢ / Σ nⱼ·Bⱼ) avec son poids, son référentiel
    // et son K : toute l'analyse de ration existante est ainsi réutilisée. Cette ration par animal est
    // virtuelle (jamais enregistrée) et en lecture seule.
    private val _typeTroupeauAnalyse = MutableStateFlow<String?>(null)

    /** Type d'animaux analysé (null = ration du groupe). */
    val typeTroupeauAnalyse: StateFlow<String?> = _typeTroupeauAnalyse.asStateFlow()

    private val troupeau = AnalyseTroupeauConsultation(
        referenceRepository, equations, { references.availableReferences.value }, viewModelScope
    )

    /** Répartition de la ration du groupe et synthèse des apports de chaque type. */
    val analyseTroupeau: StateFlow<AnalyseTroupeau?> = troupeau.analyse

    /** Apports au troupeau entier comparés aux besoins sommés (calculés une fois par analyse). */
    val apportsTroupeauEntier: StateFlow<List<LigneApportTroupeau>> = troupeau.apportsTroupeauEntier

    /**
     * Consultation utilisée par l'analyse : la consultation sélectionnée, ou pour un troupeau
     * dont un type est analysé, cette consultation vue depuis un animal du type (poids,
     * référentiel, K et variables du type).
     */
    val consultationAnalysee: StateFlow<ConsultationEv?> =
        combine(_selectedConsultation, _typeTroupeauAnalyse, _animal, ::consultationPourAnalyse)
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Dernière ration par animal publiée (pour la distinguer d'une ration réelle). */
    private var rationProjeteeTroupeau: Ration? = null

    // Analyse graphique des aliments : le groupe A est la sélection, le groupe B (facultatif) lui est comparé
    private val _alimentsSelectionnes = MutableStateFlow<List<AlimentEv>>(emptyList())
    val alimentsSelectionnes: StateFlow<List<AlimentEv>> = _alimentsSelectionnes.asStateFlow()
    private val _alimentsGroupeB = MutableStateFlow<List<AlimentEv>>(emptyList())
    val alimentsGroupeB: StateFlow<List<AlimentEv>> = _alimentsGroupeB.asStateFlow()

    private val _comparaisonActive = MutableStateFlow(false)

    /** Comparaison A/B activée par l'utilisateur (désactivée par défaut, pour alléger la vue). */
    val comparaisonActive: StateFlow<Boolean> = _comparaisonActive.asStateFlow()

    // Noms donnés aux groupes (vide = « Groupe A », « Groupe B »)
    private val _nomGroupeA = MutableStateFlow("")
    val nomGroupeA: StateFlow<String> = _nomGroupeA.asStateFlow()
    private val _nomGroupeB = MutableStateFlow("")
    val nomGroupeB: StateFlow<String> = _nomGroupeB.asStateFlow()

    private val _showAnalyseGraphique = MutableStateFlow(false)
    val showAnalyseGraphique: StateFlow<Boolean> = _showAnalyseGraphique.asStateFlow()

    init {
        viewModelScope.launch { getLoadedPreferences() }
    }

    /** Préférences courantes, lues sur le stockage si ce n'est pas encore fait. */
    suspend fun getLoadedPreferences(): PreferencesApplication = preferencesRepository.getLoadedPreferences()

    /** Conseils actifs proposés pour l'ordonnance (liste vide sans dépôt de conseils). */
    suspend fun getActiveAdvices(): Result<List<HtmlSection>> =
        conseilRepository?.getConseilsActifs() ?: Result.success(emptyList())

    /** Enregistre les aliments de [ration] comme nouvelle recette nommée [nom]. */
    suspend fun saveRationAsRecipe(ration: Ration, nom: String) {
        if (!ecritureAutorisee()) return
        val recette = recettes.createRecipe(name = nom, espece = ration.espece, description = null)
        recettes.replaceAliments(recette.uuid, ration.alimentMutableList)
    }

    /** Aliment avec ses valeurs nutritionnelles, null s'il n'est plus dans la base. */
    suspend fun getAlimentComplet(uuid: String): AlimentEv? = foodRepository.getFoodById(uuid)

    /** Éditeur d'un aliment nouveau, à ajouter ensuite à la ration. */
    fun creerAliment() = FoodEditViewModel(foodRepository)

    /** Aliments complets (valeurs nutritionnelles comprises) en quelques requêtes groupées, par UUID. */
    suspend fun getAlimentsComplets(uuids: List<String>): Map<String, AlimentEv> =
        foodRepository.getFoodsByUuids(uuids)

    /** Aliments complets cités par [lignes], par identifiant cité. */
    private suspend fun alimentsCites(lignes: List<AlimentRation>): Map<String, AlimentEv> =
        getAlimentsComplets(lignes.mapNotNull { it.refAlimUnif }.distinct())

    /** Valeurs des [nutrients] demandés pour chaque aliment, lues dans la base. */
    suspend fun loadNutrientsForFoods(
        foodUuids: List<String>,
        nutrients: List<Nutrient>
    ): Map<String, Map<Nutrient, Double>> = foodRepository.loadNutrientsForFoods(foodUuids, nutrients)

    private suspend fun lireAnimal(uuid: String): AnimalEv? =
        lireOuNull(TAG, "Fiche non relue") { animalRepository.getAnimalById(uuid) }

    /**
     * Garde de toutes les écritures en base. En lecture seule, l'écriture est ignorée sans
     * message : la fiche enregistre d'elle-même en quittant une édition, et un bandeau permanent
     * indique déjà que rien n'est enregistré.
     */
    private fun ecritureAutorisee(): Boolean {
        if (!_lectureSeule.value) return true
        AppLog.d(TAG, "Écriture ignorée : fiche en lecture seule")
        return false
    }

    /** Ouvre une copie d'examen (sur sa consultation notée) ou un cas reçu pour avis, en lecture seule. */
    fun openAnimalReadOnly(animalId: String, consultationId: String?, onPret: () -> Unit) {
        // Lecture seule tout de suite : aucune écriture possible pendant le chargement
        _lectureSeule.value = true
        viewModelScope.launch {
            val animal = animalRepository.getAnimalById(animalId)
                .orUserError(translate("lectureSeule.animalIntrouvable")) ?: return@launch
            setAnimal(animal, consultationASelectionner = consultationId, lectureSeule = true)
            onPret()
        }
    }

    /**
     * Ouvre la fiche (modifiable) de l'animal [animalId] s'il est dans cette base, sinon appelle
     * [onAbsent] : l'auteur d'un cas retrouve sa propre fiche, sauf supprimée ou gardée ailleurs.
     */
    fun openAnimalIfPresent(animalId: String, onAbsent: () -> Unit, onPret: () -> Unit) {
        viewModelScope.launch {
            ouvrirSiPresent(animalRepository.getAnimalById(animalId), lectureSeule = false, onAbsent, onPret)
        }
    }

    /**
     * Retour sur la fiche depuis un écran qui a pu changer les données (Paramètres : préférences,
     * restauration, retrait de fiches) : l'animal est relu, dans le même mode et sur la même
     * consultation ; [onAbsent] s'il n'est plus dans la base.
     */
    fun relireAnimal(onAbsent: () -> Unit, onPret: () -> Unit) {
        viewModelScope.launch {
            ouvrirSiPresent(_animal.value?.let { lireAnimal(it.uuid) }, lectureSeule = null, onAbsent, onPret)
        }
    }

    private fun ouvrirSiPresent(animal: AnimalEv?, lectureSeule: Boolean?, onAbsent: () -> Unit, onPret: () -> Unit) {
        if (animal == null) return onAbsent()
        setAnimal(animal, lectureSeule = lectureSeule)
        onPret()
    }

    /**
     * Affiche la fiche de [animal], sur [consultationASelectionner] (ex. ration issue de l'exploration
     * multiration), à défaut sur la consultation et la ration déjà choisies (même animal rechargé), sinon
     * sur la plus récente. [lectureSeule] null garde le mode courant pour le même animal.
     */
    fun setAnimal(animal: AnimalEv, consultationASelectionner: String? = null, lectureSeule: Boolean? = null) {
        val memeAnimal = _animal.value?.uuid == animal.uuid
        _lectureSeule.value = lectureSeule ?: (memeAnimal && _lectureSeule.value)
        val consultationPrecedente = _selectedConsultation.value?.uuid?.takeIf { memeAnimal }
        val rationPrecedente = _selectedRation.value?.uuid?.takeIf { memeAnimal }

        viewModelScope.launch {
            // Avant toute lecture : rien de la fiche précédente ne reste affiché
            viderSelection()
            if (!memeAnimal) _typeTroupeauAnalyse.value = null
            rationProjeteeTroupeau = null
            troupeau.effacer()
            isEditingConsultation = false
            _showFullScreenEdit.value = false
            _typeExpressionBesoinOverride.value = null
            _addAlimentFilters.value = filtresAjoutAliment(animal)
            _addAlimentSelectedFoodId.value = null
            _analyseSelectionFilters.value = FoodSearchFilters()
            _animal.value = animal.copy(consultations = animal.consultations.map { it.copy() }.toMutableList())

            _typeExpressionBesoin.value = lireOuNull(TAG, "Préférences de l'espèce illisibles") {
                preferencesRepository.getLoadedPreferences()
                    .getPreferencesEspece(animal.getEspece()).getTypeExpressionBesoinEnum()
            }
            chargerReferencesDisponibles()

            lireOuNull(TAG, "Consultations illisibles") {
                val enBase = consultationRepository.getConsultationsForAnimal(animal.uuid)
                if (enBase.isNotEmpty()) _animal.update { it?.copy(consultations = enBase.toMutableList()) }
                val consultations = enBase.ifEmpty { animal.consultations }
                val demandee = consultations.firstOrNull { it.uuid == consultationASelectionner }
                val cible = demandee
                    ?: consultations.firstOrNull { it.uuid == consultationPrecedente }
                    ?: consultationParDefaut(consultations)
                cible?.let { selectConsultation(it, rationPrecedente.takeIf { demandee == null }) }
            }
        }
    }

    /**
     * Ajout d'un aliment : les aliments de l'espèce de l'animal d'abord (retirable à l'écran). Un
     * troupeau de plusieurs espèces ne filtre rien.
     */
    private fun filtresAjoutAliment(animal: AnimalEv): FoodSearchFilters {
        val especes = if (animal.estTroupeau) animal.especesTroupeau() else listOf(animal.getEspece())
        return FoodSearchFilters(selectedEspece = especes.singleOrNull()?.takeIf { it != Espece.CH })
    }

    /**
     * Fiche ouverte relue dans la base (après une synchronisation) : un cas part avec les
     * consultations faites ailleurs depuis l'ouverture (collègue, autre poste). Si [afficher] et
     * qu'aucune édition n'est en cours, la fiche affichée suit quand ses consultations ont changé.
     */
    suspend fun ficheAJour(afficher: Boolean): AnimalEv? {
        val actuelle = _animal.value ?: return null
        val relue = lireAnimal(actuelle.uuid) ?: return actuelle
        if (afficher && animalRepository.modifieAilleurs(actuelle) &&
            _animal.value?.uuid == relue.uuid && !editionOuverte()
        ) {
            afficherRelue(actuelle, relue)
        }
        return relue
    }

    /**
     * La fiche affichée devient [relue], sur la même consultation et la même ration, sans fermer ce
     * qui est ouvert à l'écran. Rien n'est changé si l'utilisateur vient de modifier quelque chose :
     * son enregistrement réunit alors les deux versions et les affiche.
     */
    private suspend fun afficherRelue(actuelle: AnimalEv, relue: AnimalEv) {
        if (relue.specieId != actuelle.specieId || relue.estTroupeau != actuelle.estTroupeau) {
            setAnimal(relue)
            return
        }
        consultationSaveMutex.withLock {
            val selection = _selectedConsultation.value
            // Lues avec leurs rations, que la lecture de l'animal seul n'apporte pas
            val consultations = consultationRepository.getConsultationsForAnimal(relue.uuid)
            if (_animal.value?.uuid != relue.uuid || editionOuverte() || enregistrementsPrevus > 0 ||
                _selectedConsultation.value !== selection
            ) return
            _animal.value = relue.copy(consultations = consultations.toMutableList())
            afficherReunie(consultations.firstOrNull { it.uuid == selection?.uuid })
        }
    }

    private fun editionOuverte(): Boolean = isEditingConsultation || isAddingWeight

    /**
     * Des données viennent d'être reçues d'un autre poste : la fiche affichée suit si elle est
     * concernée. Une édition ouverte n'est pas touchée : elle sera fusionnée à son enregistrement.
     */
    fun actualiserApresReception() {
        if (_animal.value == null) return
        viewModelScope.launch {
            // Un enregistrement en cours se termine d'abord
            consultationSaveMutex.withLock { }
            ficheAJour(afficher = true)
        }
    }

    /** Consultation telle qu'elle vient d'être enregistrée, avec ce qui a été fait ailleurs entre-temps. */
    private fun afficherReunie(relue: ConsultationEv?) {
        if (relue == null) {
            assurerConsultationSelectionnee()
            return
        }
        val ration = _selectedRation.value?.uuid
        _selectedConsultation.value = relue
        if (_rationAnalysisScope.value.estGroupe) {
            rafraichirRationGroupee()
        } else {
            selectionnerRation(relue.rations.firstOrNull { it.uuid == ration } ?: relue.rations.firstOrNull())
        }
        recalculerAnalyses(relue)
    }

    /** Enregistre les modifications d'identité de la fiche affichée (consultations gardées). */
    fun updateAnimal(updatedAnimal: AnimalEv) {
        if (!ecritureAutorisee()) return
        enregistrementsPrevus++
        viewModelScope.lancerEcriture {
            try {
                val enregistre = enregistrerAnimal(
                    _animal.value?.let { updatedAnimal.copy(uuid = it.uuid, consultations = it.consultations) }
                        ?: updatedAnimal
                )
                // Espèce changée : les aliments proposés à l'ajout suivent la nouvelle
                val filtreEspece = filtresAjoutAliment(enregistre).selectedEspece
                if (_animal.value?.let { filtresAjoutAliment(it).selectedEspece } != filtreEspece) {
                    _addAlimentFilters.update { it.copy(selectedEspece = filtreEspece) }
                }
                _animal.value = enregistre
                // Troupeau : types modifiés (ou passage individu ↔ troupeau)
                rafraichirTroupeau()
            } finally {
                enregistrementsPrevus--
            }
        }
    }

    /** Enregistre [animal] et renvoie la fiche à afficher, relue si elle réunit des modifications faites ailleurs. */
    private suspend fun enregistrerAnimal(animal: AnimalEv): AnimalEv {
        val reuni = animalRepository.enregistrerAnimal(animal)
        val enregistre = if (reuni) animalRepository.getAnimalById(animal.uuid) else null
        return enregistre?.copy(consultations = animal.consultations) ?: animal
    }

    /** Supprime l'animal affiché ; faux si la fiche est en lecture seule ou vide (un échec en base est signalé). */
    fun deleteAnimal(): Boolean {
        if (!ecritureAutorisee()) return false
        val animalToDelete = _animal.value ?: return false
        viewModelScope.lancerEcriture {
            animalRepository.deleteAnimal(animalToDelete)
            _animal.value = null
            _selectedConsultation.value = null
            _currentSection.value = AnimalDetailSection.IDENTIFICATION
            isEditingConsultation = false
            _showFullScreenEdit.value = false
        }
        return true
    }

    fun setTypeExpressionBesoinOverride(typeExpression: TypeExpressionBesoin?) {
        _typeExpressionBesoinOverride.value = typeExpression
    }

    fun setAddAlimentFilters(filters: FoodSearchFilters) {
        _addAlimentFilters.value = filters
    }

    fun setAddAlimentSelectedFoodId(foodId: String?) {
        _addAlimentSelectedFoodId.value = foodId
    }

    fun setAnalyseSelectionFilters(filters: FoodSearchFilters) {
        _analyseSelectionFilters.value = filters
    }

    fun navigateTo(section: AnimalDetailSection) {
        _currentSection.value = section
    }

    /** Consultation sélectionnée par défaut : la plus récente datée, sinon la première. */
    private fun consultationParDefaut(consultations: List<ConsultationEv>): ConsultationEv? =
        consultations.derniereDatee() ?: consultations.firstOrNull()

    /** Plus aucune consultation ni ration affichée, périmètre d'analyse revenu à la ration unique. */
    private fun viderSelection() {
        _selectedConsultation.value = null
        _selectedRation.value = null
        _rationAnalysisScope.value = RationAnalysisScope.RATION_UNIQUE
        rationAvantGroupe = null
    }

    /**
     * Invariant : dès que l'animal a des consultations, l'une d'elles est sélectionnée. Corrige
     * une sélection vide ou pointant vers une consultation absente (brouillon annulé, suppression).
     */
    private fun assurerConsultationSelectionnee() {
        val consultations = _animal.value?.consultations.orEmpty()
        if (consultations.any { it.uuid == _selectedConsultation.value?.uuid }) return
        val precedente = consultations.firstOrNull { it.uuid == consultationAvantBrouillon }
        selectionnerConsultation(precedente ?: consultationParDefaut(consultations))
    }

    private fun selectionnerConsultation(consultation: ConsultationEv?) {
        if (consultation != null) selectConsultation(consultation) else viderSelection()
    }

    /**
     * Affiche [consultation], relue dans la base avec ses rations. La ration affichée est [rationPreferee]
     * si elle en fait partie, sinon la ration courante, sinon la première.
     */
    fun selectConsultation(consultation: ConsultationEv, rationPreferee: String? = null) {
        _annulationRation.update { if (it?.consultationId == consultation.uuid) it else null }
        viewModelScope.launch {
            // Les calculs qui suivent ont besoin des référentiels
            if (references.availableReferences.value.isEmpty()) chargerReferencesDisponibles()
            val complete = consultationRepository.getConsultationById(consultation.uuid)
            _selectedConsultation.value = complete

            if (_rationAnalysisScope.value.estGroupe) {
                rafraichirRationGroupee()
            } else {
                val rations = complete?.rations.orEmpty()
                val affichee = _selectedRation.value?.uuid
                val cible = rations.firstOrNull { it.uuid == rationPreferee }
                    ?: rations.firstOrNull { it.uuid == affichee }
                    ?: rations.firstOrNull()
                if (cible == null || cible.uuid != affichee) selectionnerRation(cible)
            }
            recalculerAnalyses(complete)
        }
    }

    /** Affiche [ration] et la fait analyser ; fait sortir d'un éventuel périmètre groupé. */
    fun selectRation(ration: Ration) {
        _rationAnalysisScope.value = RationAnalysisScope.RATION_UNIQUE
        rationAvantGroupe = null
        _selectedRation.value = copieProfonde(ration)
        // Plan évolutif : chaque étape a son propre poids et ses variables, donc ses besoins
        _selectedConsultation.value?.takeIf { it.etapesEvolutives.isNotEmpty() }?.let(::calculerValeursMetaboliques)
        analyserRationSelectionnee()
    }

    private fun selectionnerRation(ration: Ration?) {
        if (ration != null) selectRation(ration) else _selectedRation.value = null
    }

    /**
     * Change le périmètre d'analyse des rations (sans effet si le groupe demandé est vide).
     *
     * En mode groupé, la ration analysée n'est plus une ration de la consultation mais une ration
     * virtuelle : la moyenne pondérée de toutes les rations actuelles (ou de toutes les proposées),
     * chacune pesant son coefficient. Cette ration virtuelle n'est jamais persistée et sa
     * composition est en lecture seule.
     */
    fun setRationAnalysisScope(scope: RationAnalysisScope) {
        if (_rationAnalysisScope.value == scope) return
        if (!scope.estGroupe) {
            quitterPerimetreGroupe()
            return
        }
        val agregat = RationAggregator.agreger(_selectedConsultation.value, scope) ?: return
        if (!_rationAnalysisScope.value.estGroupe) rationAvantGroupe = _selectedRation.value
        _rationAnalysisScope.value = scope
        _selectedRation.value = agregat
        analyserRationSelectionnee()
    }

    /**
     * Recalcule la ration virtuelle du périmètre groupé courant. À appeler après tout changement de la
     * consultation sélectionnée ou de ses rations ; un groupe devenu vide ramène à la ration unique.
     */
    private fun rafraichirRationGroupee() {
        val scope = _rationAnalysisScope.value
        if (!scope.estGroupe) return
        val agregat = RationAggregator.agreger(_selectedConsultation.value, scope)
        if (agregat == null) {
            quitterPerimetreGroupe()
            return
        }
        _selectedRation.value = agregat
        analyserRationSelectionnee()
    }

    /** Revient à la ration individuelle affichée avant le passage en mode groupé, à défaut à la première. */
    private fun quitterPerimetreGroupe() {
        _rationAnalysisScope.value = RationAnalysisScope.RATION_UNIQUE
        val cible = rationAvantGroupe?.let { rationCourante(it.uuid) }
            ?: _selectedConsultation.value?.rations?.firstOrNull()
        rationAvantGroupe = null
        _selectedRation.value = cible?.let(::copieProfonde)
        if (cible != null) analyserRationSelectionnee()
    }

    /**
     * Indique si la ration analysée est une ration virtuelle issue d'une agrégation : dans ce cas
     * toute modification de composition doit être refusée (la ration n'existe pas en base).
     */
    private fun estAnalyseGroupee(): Boolean =
        _rationAnalysisScope.value.estGroupe ||
            _typeTroupeauAnalyse.value != null ||
            RationAggregator.estRationGroupee(_selectedRation.value?.uuid)

    private fun copieProfonde(ration: Ration): Ration = ration.copy(
        alimentMutableList = ration.alimentMutableList.map { it.copy() }.toMutableList(),
        suppVarp = ration.suppVarp.toMutableList()
    )

    /** Ration [uuid] telle qu'elle est maintenant dans la consultation affichée. */
    private fun rationCourante(uuid: String): Ration? =
        _selectedConsultation.value?.rations?.firstOrNull { it.uuid == uuid }

    /**
     * À appeler après tout changement de ration ou de consultation : en mode troupeau, remplace
     * la ration réelle par celle d'un animal du type analysé et recalcule l'analyse du troupeau.
     * (L'analyse nutritionnelle affichée est calculée par les cartes d'analyse elles-mêmes.)
     */
    private fun analyserRationSelectionnee() {
        if (_typeTroupeauAnalyse.value != null && _selectedRation.value !== rationProjeteeTroupeau) {
            projeterRationTroupeau()
        }
        recalculerAnalyseTroupeau()
    }

    internal fun startEditingConsultation() {
        isEditingConsultation = true
    }

    /**
     * Fin d'édition après enregistrement. La sélection n'est pas vidée : addConsultation /
     * updateConsultation la mettent à jour avec la consultation enregistrée.
     */
    fun stopEditingConsultation() {
        isEditingConsultation = false
    }

    /**
     * Annulation de l'édition : un brouillon jamais enregistré est abandonné et la sélection revient
     * sur une consultation existante de l'animal.
     */
    fun cancelConsultationEditing() {
        isEditingConsultation = false
        assurerConsultationSelectionnee()
    }

    internal fun openFullScreenEdit() {
        _showFullScreenEdit.value = true
    }

    /** Ferme l'éditeur plein écran sans rien enregistrer. */
    fun closeFullScreenEdit() {
        _showFullScreenEdit.value = false
    }

    /** Ouvre [consultation] dans l'éditeur plein écran. */
    fun editConsultationFullScreen(consultation: ConsultationEv) {
        if (!ecritureAutorisee()) return
        selectConsultation(consultation)
        startEditingConsultation()
        openFullScreenEdit()
    }

    /** Ouvre dans l'éditeur une consultation du jour, avec une ration actuelle vide. */
    fun createNewConsultationFullScreen() {
        if (!ecritureAutorisee()) return
        val uuid = genUUID()
        ouvrirBrouillon(
            ConsultationEv(
                uuid = uuid,
                date = aujourdhui(),
                idAnim = _animal.value?.uuid.orEmpty(),
                parametresTroupeau = parametresTroupeauInitiaux(),
                rations = mutableListOf(
                    Ration(idConsult = uuid, name = translate(RationKeys.CURRENT_NAME), actual = true)
                )
            )
        )
    }

    /** Ouvre dans l'éditeur la consultation de suivi tirée de [source]. */
    fun creerConsultationDeSuivi(source: ConsultationEv) {
        if (!ecritureAutorisee()) return
        val suivi = source.consultationDeSuivi(aujourdhui())
        _consultationSuivie.value = suivi.uuid
        ouvrirBrouillon(suivi)
    }

    /** Affiche [brouillon] dans l'éditeur plein écran ; il n'est enregistré qu'en quittant l'éditeur. */
    private fun ouvrirBrouillon(brouillon: ConsultationEv) {
        consultationAvantBrouillon = _selectedConsultation.value?.uuid
        _selectedConsultation.value = brouillon
        selectionnerRation(brouillon.rations.firstOrNull())
        startEditingConsultation()
        openFullScreenEdit()
    }

    /** Troupeau : une nouvelle consultation reprend les référentiels et K de la précédente. */
    private fun parametresTroupeauInitiaux(): MutableList<ParametresTypeTroupeau> =
        _animal.value?.parametresTroupeauNouvelleConsultation() ?: mutableListOf()

    /** Enregistre la consultation saisie dans l'éditeur plein écran, puis le ferme. */
    fun saveFromFullScreen(consultation: ConsultationEv) {
        if (!ecritureAutorisee() || enregistrementEnCours) return
        enregistrementEnCours = true
        val selectionAuLancement = _selectedConsultation.value
        viewModelScope.lancerEcriture {
            try {
                val connue = consultationRepository.getConsultationById(consultation.uuid) != null
                val enregistree =
                    if (connue) enregistrerExistante(consultation, selectionAuLancement)
                    else creerConsultation(consultation)
                // Pas enregistrée (réseau coupé, refus) : le formulaire reste ouvert avec la saisie
                if (enregistree) {
                    stopEditingConsultation()
                    closeFullScreenEdit()
                }
            } finally {
                enregistrementEnCours = false
            }
        }
    }

    /** Enregistre une nouvelle consultation de l'animal affiché. */
    fun addConsultation(consultation: ConsultationEv) {
        if (!ecritureAutorisee()) return
        viewModelScope.lancerEcriture { creerConsultation(consultation) }
    }

    /** Enregistre une copie de [consultation] datée du jour. */
    fun duplicateConsultation(consultation: ConsultationEv) = addConsultation(consultation.dupliquer(aujourdhui()))

    /**
     * Enregistre une nouvelle consultation et l'affiche ; faux si l'animal n'est plus dans la base. Un
     * animal supprimé ailleurs pendant la saisie est remis avec sa consultation.
     */
    private suspend fun creerConsultation(consultation: ConsultationEv): Boolean {
        val affiche = _animal.value ?: return false
        val connuAvant = affiche.ouverture != null || affiche.versionEnLigne != null
        if (!connuAvant && animalRepository.getAnimalById(affiche.uuid) == null) return false

        consultationRepository.saveConsultation(
            consultation.copy(
                idAnim = affiche.uuid,
                ouverture = consultation.ouverture ?: affiche.ouverture,
                parametresTroupeau = consultation.parametresTroupeau.ifEmpty { parametresTroupeauInitiaux() }
            )
        )
        val enregistree = relireConsultations(affiche.uuid).firstOrNull { it.uuid == consultation.uuid }
        if (enregistree != null) selectConsultation(enregistree) else assurerConsultationSelectionnee()
        isEditingConsultation = false
        return true
    }

    /** Relit les consultations de l'animal [animalId] et les affiche dans la fiche. */
    private suspend fun relireConsultations(animalId: String): List<ConsultationEv> {
        val consultations = consultationRepository.getConsultationsForAnimal(animalId)
        _animal.update { it?.copy(consultations = consultations.toMutableList()) }
        return consultations
    }

    /** Enregistre [consultation], déjà connue de la base. */
    fun updateConsultation(consultation: ConsultationEv) {
        if (!ecritureAutorisee()) return
        // Sélection au moment de la demande : si elle change pendant l'enregistrement (nouvelle
        // modification ou autre consultation), elle ne doit pas être écrasée par cet instantané.
        val selectionAuLancement = _selectedConsultation.value
        enregistrementsPrevus++
        viewModelScope.lancerEcriture {
            try {
                enregistrerExistante(consultation, selectionAuLancement)
            } finally {
                enregistrementsPrevus--
            }
        }
    }

    /**
     * Enregistre une consultation connue ; faux si son animal n'est plus dans la base. Un animal supprimé
     * ailleurs pendant la saisie est remis avec sa consultation.
     */
    private suspend fun enregistrerExistante(
        consultation: ConsultationEv,
        selectionAuLancement: ConsultationEv?
    ): Boolean {
        val connueAvant = consultation.ouverture != null || consultation.versionEnLigne != null
        if (!connueAvant && animalRepository.getAnimalById(consultation.idAnim) == null) return false

        val (reunie, relue) = consultationSaveMutex.withLock {
            val reunie = consultationRepository.enregistrerConsultation(consultation)
            reunie to relireConsultations(consultation.idAnim).firstOrNull { it.uuid == consultation.uuid }
        }

        // Une modification plus récente, ou une autre consultation, est déjà affichée
        val affichee = _selectedConsultation.value
        if (affichee != null && (affichee !== selectionAuLancement || affichee.uuid != consultation.uuid)) return true
        if (reunie) {
            afficherReunie(relue)
        } else {
            val dejaAffichee = _selectedConsultation.value === consultation
            _selectedConsultation.value = consultation
            // Poids, activité ou stade modifiés : besoins et seuils calculés suivent
            calculerValeursMetaboliques(consultation)
            if (!dejaAffichee) recalculerBilansEtapes()
        }
        return true
    }

    /** Affiche aussitôt [consultation] modifiée, puis l'enregistre. */
    private fun remplacerConsultation(consultation: ConsultationEv) {
        _selectedConsultation.value = consultation
        updateConsultation(consultation)
    }

    /**
     * Enregistre la consultation [consultationId] modifiée et refait ses calculs (sans effet sur un
     * brouillon). La version affichée sert de base : elle contient les changements dont l'enregistrement
     * n'est pas fini, que la liste de la fiche n'a pas encore.
     */
    private inline fun modifierConsultation(
        consultationId: String,
        modification: (ConsultationEv) -> ConsultationEv
    ) {
        val enregistree = _animal.value?.consultations?.firstOrNull { it.uuid == consultationId } ?: return
        val affichee = _selectedConsultation.value?.takeIf { it.uuid == consultationId }
        val modifiee = modification(affichee ?: enregistree)
        if (affichee == null) {
            updateConsultation(modifiee)
        } else {
            remplacerConsultation(modifiee)
            recalculerAnalyses(modifiee)
        }
    }

    /**
     * Supprime [consultation]. Modifiée ailleurs entre-temps, elle est gardée par le dépôt et sa nouvelle
     * version s'affiche.
     */
    fun deleteConsultation(consultation: ConsultationEv) {
        if (!ecritureAutorisee()) return
        viewModelScope.lancerEcriture {
            consultationRepository.deleteConsultation(consultation)
            val restantes = relireConsultations(consultation.idAnim)
            if (_selectedConsultation.value?.uuid != consultation.uuid) return@lancerEcriture
            val gardee = restantes.firstOrNull { it.uuid == consultation.uuid }
            if (gardee != null) afficherReunie(gardee) else selectionnerConsultation(consultationParDefaut(restantes))
        }
    }

    /** Reprend exclusivement une ration d'une autre consultation de l'animal courant. */
    fun copyRationFromConsultation(sourceConsultationId: String, rationId: String): Boolean {
        val currentAnimal = _animal.value ?: return false
        val destination = _selectedConsultation.value?.takeIf { it.idAnim == currentAnimal.uuid } ?: return false
        val source = currentAnimal.consultations.firstOrNull {
            it.uuid == sourceConsultationId && it.uuid != destination.uuid && it.idAnim == currentAnimal.uuid
        }
        val ration = source?.rations?.firstOrNull { it.uuid == rationId } ?: return false
        val copied = ration.copyToConsultation(
            destination.uuid,
            (destination.rations.maxOfOrNull { it.number } ?: 0) + 1
        )
        addRationToConsultation(copied)
        selectRation(copied)
        return true
    }

    /** Ajoute [ration] à la consultation affichée, sans la sélectionner. */
    fun addRationToConsultation(ration: Ration) {
        if (!ecritureAutorisee()) return
        val consultation = _selectedConsultation.value ?: return
        remplacerConsultation(consultation.copy(rations = (consultation.rations + ration).toMutableList()))
        rafraichirRationGroupee()
    }

    /**
     * Enregistre [ration] modifiée dans la consultation affichée. Une ration virtuelle (agrégat du mode
     * groupé, ration par animal d'un troupeau) n'est jamais enregistrée.
     */
    internal fun updateRationInConsultation(ration: Ration) {
        if (!ecritureAutorisee()) return
        if (RationAggregator.estRationGroupee(ration.uuid) ||
            (_typeTroupeauAnalyse.value != null && ration.uuid == rationProjeteeTroupeau?.uuid)
        ) return
        val consultation = _selectedConsultation.value ?: return
        if (consultation.rations.none { it.uuid == ration.uuid }) return

        val rations = consultation.rations.map { if (it.uuid == ration.uuid) ration else it }
        val modifiee = consultation.copy(rations = rations.toMutableList())
        remplacerConsultation(modifiee)
        // Plan évolutif : le poids, les variables ou les aliments de l'étape ont pu changer
        if (modifiee.etapesEvolutives.isNotEmpty()) {
            if (_selectedRation.value?.uuid == ration.uuid) calculerValeursMetaboliques(modifiee)
            recalculerBilansEtapes()
        }
    }

    /** Affiche [ration] modifiée à la place de la ration sélectionnée, l'enregistre et relance l'analyse. */
    private fun remplacerRationSelectionnee(ration: Ration) {
        _selectedRation.value = ration
        updateRationInConsultation(ration)
        analyserRationSelectionnee()
    }

    /** Enregistre [ration] modifiée ; si c'est la ration sélectionnée, elle suit et l'analyse est relancée. */
    private fun remplacerRation(ration: Ration) {
        if (_selectedRation.value?.uuid == ration.uuid) remplacerRationSelectionnee(copieProfonde(ration))
        else updateRationInConsultation(ration)
    }

    /** Supprime [ration] et le plan évolutif rangé dessous. */
    fun removeRationFromConsultation(ration: Ration) {
        if (!ecritureAutorisee()) return
        val consultation = _selectedConsultation.value ?: return
        val restantes = consultation.rations.filterNot { it.uuid == ration.uuid || it.refRationParente == ration.uuid }
        remplacerConsultation(consultation.copy(rations = restantes.toMutableList()))
        recalculerBilansEtapes()

        if (_rationAnalysisScope.value.estGroupe) {
            rafraichirRationGroupee()
        } else if (_selectedRation.value?.uuid == ration.uuid) {
            selectionnerRation(restantes.firstOrNull())
        }
    }

    /** Affiche et enregistre [ration] modifiée (nom, coefficient, aliments…). */
    fun updateRation(ration: Ration) {
        if (!ecritureAutorisee()) return
        if (RationAggregator.estRationGroupee(ration.uuid) || _typeTroupeauAnalyse.value != null) return
        remplacerRationSelectionnee(ration)
    }

    /** Ajoute à la consultation une copie de [ration], la sélectionne et l'enregistre. */
    fun duplicateRation(ration: Ration) {
        if (!ecritureAutorisee()) return
        val consultation = _selectedConsultation.value ?: return
        val uuid = genUUID()
        val copie = ration.copy(
            uuid = uuid,
            // Étape de plan : nom fixe déduit de ses variables
            name = if (ration.refRationParente != null) {
                PlanEvolutif.nomAutomatique(ration.poids, ration.suppVarp, ration.nomLibre)
            } else {
                translate(RationKeys.DUPLICATED_NAME_FORMAT, ration.name)
            },
            alimentMutableList = ration.alimentMutableList
                .map { it.copy(uuid = genUUID(), refRation = uuid) }
                .toMutableList(),
            suppVarp = ration.suppVarp.toMutableList()
        )
        _selectedRation.value = copie
        remplacerConsultation(consultation.copy(rations = (consultation.rations + copie).toMutableList()))
    }

    /**
     * Remplace les aliments de [ration] et l'affiche. Le geste est proposé à l'annulation si [annulable] ;
     * [recetteAjoutee] nomme alors la recette dont ils viennent.
     */
    fun updateRationAliments(
        ration: Ration,
        aliments: List<AlimentRation>,
        annulable: Boolean = true,
        recetteAjoutee: String? = null
    ) {
        if (!ecritureAutorisee()) return
        if (RationAggregator.estRationGroupee(ration.uuid) || estAnalyseGroupee()) return
        // Nouvelles lignes : l'écran voit le changement même si une ligne a été modifiée sur place
        val modifiee = ration.copy(alimentMutableList = aliments.map { it.copy() }.toMutableList())
        remplacerRationSelectionnee(modifiee)
        if (annulable) proposerAnnulation(ration, modifiee, recetteAjoutee = recetteAjoutee)
    }

    /**
     * Donne la quantité [newQuantity] (g) à la ligne [alimentUuid]. [rationUuid] est la ration où elle a été
     * tapée : la saisie validée en quittant cette ration va à elle, pas à la ration sélectionnée depuis.
     */
    fun updateAlimentQuantity(alimentUuid: String, newQuantity: Double, rationUuid: String? = null) {
        if (!ecritureAutorisee()) return
        if (rationUuid != null && rationUuid != _selectedRation.value?.uuid) {
            val ration = rationCourante(rationUuid) ?: return
            updateRationInConsultation(ration.avecQuantite(alimentUuid, newQuantity))
            rafraichirRationGroupee()
            rafraichirTroupeau()
            return
        }
        if (estAnalyseGroupee()) return
        val ration = _selectedRation.value ?: return
        remplacerRationSelectionnee(ration.avecQuantite(alimentUuid, newQuantity))
    }

    private fun Ration.avecQuantite(alimentUuid: String, quantite: Double): Ration = copy(
        alimentMutableList = alimentMutableList
            .map { if (it.uuid == alimentUuid) it.copy(quantite = quantite) else it }
            .toMutableList()
    )

    /** Retire la ligne [alimentUuid] de la ration sélectionnée (annulable). */
    fun removeAlimentFromRation(alimentUuid: String) {
        if (!ecritureAutorisee() || estAnalyseGroupee()) return
        val ration = _selectedRation.value ?: return
        val retire = ration.alimentMutableList.firstOrNull { it.uuid == alimentUuid } ?: return
        val restants = ration.alimentMutableList.filter { it.uuid != alimentUuid }
        val modifiee = ration.copy(alimentMutableList = restants.toMutableList())
        remplacerRationSelectionnee(modifiee)
        proposerAnnulation(ration, modifiee, retire.aliment?.nom ?: translate("commun.alimentSansNom"))
    }

    /**
     * Ajoute à la ration sélectionnée les aliments d'une recette. Un aliment déjà présent voit sa quantité
     * cumulée, comme lors d'un ajout à la main ; le geste s'annule.
     */
    fun applyRecipeToRation(recipe: Ration) {
        if (!ecritureAutorisee() || estAnalyseGroupee()) return
        val rationId = _selectedRation.value?.uuid ?: return
        viewModelScope.lancerEcriture {
            val complets = alimentsCites(recipe.alimentMutableList)
            val courante = rationApresLecture(rationId) ?: return@lancerEcriture
            val aliments = recipe.alimentMutableList.fold(courante.alimentMutableList.toList()) { lignes, ligne ->
                val complet = complets[ligne.refAlimUnif] ?: return@fold lignes
                ajouterOuCumulerAliment(lignes, ligne.copy(uuid = genUUID(), refRation = rationId, aliment = complet))
            }
            if (aliments != courante.alimentMutableList) {
                updateRationAliments(courante, aliments, recetteAjoutee = recipe.name)
            }
            val absents = recipe.alimentMutableList.count { it.refAlimUnif !in complets }
            if (absents > 0) UserErrors.report(translate("recipe.alimentsAbsents", absents.toString()))
        }
    }

    /**
     * Remplace dans la ration sélectionnée des aliments par leur nouvelle version (catalogue
     * synchronisé : [remplacements] = identifiant cité → nouvelle version). Les quantités sont
     * gardées ; si la nouvelle version est déjà dans la ration, les quantités sont cumulées (une
     * seule ligne par aliment).
     */
    fun remplacerAlimentsParNouvelleVersion(remplacements: Map<String, String>) {
        if (remplacements.isEmpty() || estAnalyseGroupee() || !ecritureAutorisee()) return
        val rationId = _selectedRation.value?.uuid ?: return
        viewModelScope.lancerEcriture {
            val nouveaux = getAlimentsComplets(remplacements.values.distinct())
            val courante = rationApresLecture(rationId) ?: return@lancerEcriture
            val aliments = courante.alimentMutableList.fold(emptyList<AlimentRation>()) { lignes, ligne ->
                val nouvel = nouveaux[remplacements[ligne.refAlimUnif]]
                ajouterOuCumulerAliment(
                    lignes,
                    if (nouvel == null) ligne else ligne.copy(refAlimUnif = nouvel.uuid, aliment = nouvel)
                )
            }
            updateRationAliments(courante, aliments, annulable = false)
        }
    }

    /** Ration [uuid] du moment : elle a pu être modifiée, ou quittée, pendant la lecture des aliments. */
    private fun rationApresLecture(uuid: String): Ration? =
        rationCourante(uuid) ?: _selectedRation.value?.takeIf { it.uuid == uuid }

    /**
     * Multiplie les quantités de la ration sélectionnée pour qu'elle couvre [besoin] kcal par jour
     * (proportions gardées). L'énergie est relue sur la ration du moment : une quantité vient peut-être
     * d'être saisie.
     */
    fun ajusterEnergie(besoin: Double?) {
        if (!ecritureAutorisee() || estAnalyseGroupee()) return
        viewModelScope.lancerEcriture {
            val ration = _selectedRation.value ?: return@lancerEcriture
            val reference = _valeursMetaboliques.value.referenceUtilisee
            val densite = ration.getDensiteEnergetiqueMoyenne(reference, equations)
            val aliments = quantitesCouvrantLeBesoin(ration, densite * ration.getQuantiteTotale(), besoin)
            // Modifiée ou quittée pendant le calcul : ne rien écraser
            if (aliments != null && _selectedRation.value === ration) updateRationAliments(ration, aliments)
        }
    }

    private fun proposerAnnulation(
        avant: Ration,
        apres: Ration,
        alimentRetire: String? = null,
        recetteAjoutee: String? = null
    ) {
        val consultation = _selectedConsultation.value ?: return
        _annulationRation.value = AnnulationRation(
            consultation.uuid, avant.uuid,
            avant.alimentMutableList.toList(), apres.alimentMutableList.toList(),
            alimentRetire, recetteAjoutee
        )
    }

    /** Le message a disparu, ou la modification ne peut plus être annulée. */
    fun oublierAnnulation(annulation: AnnulationRation) {
        _annulationRation.update { if (it?.id == annulation.id) null else it }
    }

    /** Annule [annulation] dans la ration telle qu'elle est maintenant (les changements faits depuis sont gardés). */
    fun annulerModification(annulation: AnnulationRation) {
        oublierAnnulation(annulation)
        if (!ecritureAutorisee() || _selectedConsultation.value?.uuid != annulation.consultationId) return
        val ration = rationCourante(annulation.rationId) ?: return
        val aliments = annulerModificationRation(annulation.avant, annulation.apres, ration.alimentMutableList)
        remplacerRation(ration.copy(alimentMutableList = aliments.toMutableList()))
        rafraichirRationGroupee()
        rafraichirTroupeau()
    }

    /** Charge les référentiels proposés dans les consultations. */
    fun chargerReferencesDisponibles() = references.chargerReferencesDisponibles()

    /** Charge les mots-clés proposés dans les consultations. */
    fun chargerMotsClesConsultation() = references.chargerMotsClesConsultation()

    /** Ajoute [keyword] à la liste proposée, sauf s'il y est déjà. */
    fun ajouterMotCleConsultation(keyword: ConsultationKeyword) = references.ajouterMotCleConsultation(keyword)

    /**
     * Ajoute une étape au plan évolutif rangé sous [parent] (le plan est créé à la première
     * étape) : copie des aliments de la ration parente, [poids] (null = poids réel de la consultation) et
     * variables propres, nom fixe précédé de [libelle] s'il est donné (ex. « Croissance »).
     */
    fun ajouterEtape(
        parent: Ration,
        poids: Double?,
        suppVarp: List<SupplementalvariableP>,
        libelle: String? = null
    ) {
        if (!ecritureAutorisee()) return
        val consultation = _selectedConsultation.value ?: return
        val racine = PlanEvolutif.parentDe(consultation, parent)
        val etape = PlanEvolutif.nouvelleEtape(racine, poids, suppVarp, libelle)
        remplacerConsultation(consultation.copy(rations = (consultation.rations + etape).toMutableList()))
        selectRation(etape)
        recalculerBilansEtapes()
    }

    /**
     * Modifie le poids, les variables propres et le nom libre d'une étape, puis recalcule ses besoins.
     * [poidsReel] : nouveau poids réel de la consultation, enregistré dans la même opération.
     */
    fun mettreAJourEtape(
        etape: Ration,
        poids: Double?,
        suppVarp: List<SupplementalvariableP>,
        poidsReel: Double? = null,
        libelle: String? = etape.nomLibre
    ) {
        if (!ecritureAutorisee()) return
        _selectedConsultation.update { if (poidsReel != null) it?.copy(weight = poidsReel) else it }
        remplacerRation(
            (rationCourante(etape.uuid) ?: etape).copy(
                poids = poids,
                suppVarp = suppVarp.toMutableList(),
                nomLibre = PlanEvolutif.libelleNormalise(libelle),
                name = PlanEvolutif.nomAutomatique(poids, suppVarp, libelle)
            )
        )
    }

    /** Modifie la masse (g) d'un ingrédient dans une étape (tableau de synthèse). */
    fun mettreAJourQuantiteEtape(etape: Ration, refAlimUnif: String, quantite: Double) {
        if (!ecritureAutorisee()) return
        remplacerRation(PlanEvolutif.avecQuantite(rationCourante(etape.uuid) ?: etape, refAlimUnif, quantite))
    }

    /** Ajoute aux autres étapes (à 0 g) les aliments de [source] qui leur manquent ; renvoie leur nombre. */
    fun propagerAlimentsEtape(source: Ration): Int {
        if (!ecritureAutorisee()) return 0
        val consultation = _selectedConsultation.value ?: return 0
        val (rations, ajouts) = PlanEvolutif.propagerAliments(consultation, rationCourante(source.uuid) ?: source)
        if (ajouts > 0) {
            remplacerConsultation(consultation.copy(rations = rations.toMutableList()))
            recalculerBilansEtapes()
        }
        return ajouts
    }

    /** Refait besoins, bilans du plan évolutif et analyse du troupeau pour la [consultation] affichée. */
    private fun recalculerAnalyses(consultation: ConsultationEv?) {
        consultation?.let(::calculerValeursMetaboliques)
        recalculerBilansEtapes()
        rafraichirTroupeau()
    }

    /** Recalcule le bilan énergétique de chaque étape du plan de la consultation sélectionnée. */
    private fun recalculerBilansEtapes() {
        calculBilans?.cancel()
        val consultation = _selectedConsultation.value
        if (consultation == null || consultation.etapesEvolutives.isEmpty()) {
            _bilansEtapes.value = emptyMap()
            return
        }
        val maladies = references.availableReferences.value.maladiesDe(consultation)
        calculBilans = viewModelScope.launch {
            lireOuNull(TAG, "Bilans des étapes non calculés") {
                val reference = referenceActive(consultation)
                // Analyse de tous les nutriments de chaque étape : hors du fil de l'écran
                withContext(AppDispatchers.Default) {
                    BilanPlanEvolutif.calculer(consultation, reference, maladies, equations)
                }
            }?.let { _bilansEtapes.value = it }
        }
    }

    /** Référentiels maladies de [consultation] parmi ceux de la liste. */
    private fun List<ReferenceEv>.maladiesDe(consultation: ConsultationEv?): List<ReferenceEv> =
        consultation?.referencesMaladies.orEmpty().mapNotNull { id -> firstOrNull { it.uuid == id } }

    /**
     * Calcule l'énergie additionnelle issue des références maladies.
     * Doit être appelée depuis la View quand les dépendances changent, y compris quand il n'y a plus
     * de consultation ou de ration : celle d'un autre animal s'ajouterait sinon au besoin affiché.
     * N'écrit rien dans la base : calculée aussi pour une fiche en lecture seule.
     */
    fun updateEnergieAdditionnelle(
        referencesMaladies: List<ReferenceEv>,
        consultation: ConsultationEv?,
        ration: Ration?,
        referenceEv: ReferenceEv? = null
    ) {
        calculEnergieAdditionnelle?.cancel()
        val calculable = consultation != null && ration != null && referencesMaladies.isNotEmpty()
        // Même consultation : la valeur précédente reste affichée jusqu'à la nouvelle
        if (!calculable || consultation.uuid != consultationEnergieAdditionnelle) _energieAdditionnelle.value = 0.0
        consultationEnergieAdditionnelle = if (calculable) consultation.uuid else null
        if (!calculable) return
        calculEnergieAdditionnelle = viewModelScope.launch(AppDispatchers.IO) {
            val valeurs = _valeursMetaboliques.value
            val bee = valeurs.besoinEnergetiqueStandard ?: return@launch
            val besoinApresK = valeurs.besoinEnergetiqueTotal ?: return@launch
            // Plan évolutif : poids et variables de l'étape
            val vue = VariablesEtape.consultationPourEtape(consultation, ration)
            val energie = EquationEvaluator.calculerEnergieAdditionnelle(
                referencesMaladies = referencesMaladies,
                poidsCorps = vue.effectiveWeight ?: 0.0,
                besoinEnergetiqueApresK = besoinApresK,
                besoinEnergetiqueStandard = bee,
                poidsMetabolique = valeurs.poidsMetabolique,
                variablesSupp = vue.suppVarp,
                ration = ration,
                referenceEv = referenceEv,
                equations = equations
            )
            ensureActive()
            _energieAdditionnelle.value = energie
        }
    }

    /**
     * Calcule le poids métabolique et les besoins énergétiques de [consultation]. Si la ration
     * sélectionnée est une étape de plan évolutif, le poids et les variables propres à cette étape sont
     * utilisés (voir [VariablesEtape]) ; pour un type de troupeau analysé, ceux du type.
     */
    fun calculerValeursMetaboliques(consultation: ConsultationEv) {
        // Étape relue dans la consultation, pour disposer de son poids et de ses variables à jour
        val ration = consultation.rations.firstOrNull { it.uuid == _selectedRation.value?.uuid }
        val vue = VariablesEtape.consultationPourEtape(consultation, ration).let {
            consultationPourAnalyse(it, _typeTroupeauAnalyse.value, _animal.value) ?: it
        }
        // Troupeau : la synthèse dépend aussi des K1…K5 et des paramètres de la consultation
        recalculerAnalyseTroupeau(consultation)

        calculValeurs?.cancel()
        calculValeurs = viewModelScope.launch {
            _valeursMetaboliques.value =
                lireOuNull(TAG, "Besoins énergétiques non calculés") { valeursMetaboliques(vue) }
                    ?: ValeursMetaboliques()
        }
    }

    /** Valeurs métaboliques de [vue] ; null sans référentiel. */
    private suspend fun valeursMetaboliques(vue: ConsultationEv): ValeursMetaboliques? {
        val reference = referenceActive(vue) ?: return null
        val poids = vue.effectiveWeight
        val poidsMetabolique = poids?.let { CalculMetabolique.poidsMetabolique(it, reference, vue.suppVarp) }
        val bee = poids?.let { CalculMetabolique.besoinEnergetiqueStandard(it, reference, vue.suppVarp) }
        return ValeursMetaboliques(
            referenceUtilisee =
                reference.avecBesoinsCalcules(poids, poidsMetabolique, bee, vue.suppVarp, entretien = true),
            poidsCorps = poids,
            poidsMetabolique = poidsMetabolique,
            besoinEnergetiqueStandard = bee,
            besoinEnergetiqueTotal = bee?.let { it * RationAnalysisCalculations.calculerCoefficientGlobal(vue) },
            variables = vue.suppVarp.toList()
        )
    }

    /** Référentiel général de [consultation], à défaut celui de sa première maladie. */
    private suspend fun referenceActive(consultation: ConsultationEv): ReferenceEv? =
        listOfNotNull(consultation.referenceGeneraleId, consultation.referencesMaladies.firstOrNull())
            .firstNotNullOfOrNull { referenceRepository.getReferenceEvById(it) }

    /** Change le coefficient d'ajustement ; pour un type de troupeau analysé, c'est son K qui est affiché. */
    fun updateCoefficientAjustement(consultationId: String, nouveauCoefficient: Double) {
        if (!ecritureAutorisee()) return
        val type = parametresTypeAnalyse()
        if (type != null) updateParametresTroupeau(type.copy(k = nouveauCoefficient))
        else modifierConsultation(consultationId) { it.copy(coefficientAjustement = nouveauCoefficient) }
    }

    /** Change le poids actuel et le poids idéal (kg) ; pour un type de troupeau analysé, son poids moyen. */
    fun updateConsultationWeights(consultationId: String, currentWeight: Double, idealWeight: Double) {
        if (!ecritureAutorisee()) return
        val type = parametresTypeAnalyse()
        if (type != null) updateParametresTroupeau(type.copy(poids = currentWeight))
        else modifierConsultation(consultationId) { it.copy(weight = currentWeight, idealWeight = idealWeight) }
    }

    /** Change le coefficient [coefficientType] (« k1 » à « k5 ») et la description du choix fait. */
    fun updateCoefficient(
        consultationId: String,
        coefficientType: String,
        nouveauCoefficient: Double,
        description: String?
    ) {
        if (!ecritureAutorisee()) return
        modifierConsultation(consultationId) {
            when (coefficientType) {
                "k1" -> it.copy(k1Value = nouveauCoefficient, k1Id = description)
                "k2" -> it.copy(k2Value = nouveauCoefficient, k2Id = description)
                "k3" -> it.copy(k3Value = nouveauCoefficient, k3Id = description)
                "k4" -> it.copy(k4Value = nouveauCoefficient, k4Id = description)
                "k5" -> it.copy(k5Value = nouveauCoefficient, k5Id = description)
                else -> return
            }
        }
    }

    /** Ouvre la saisie d'une pesée. */
    fun startAddingWeight() {
        isAddingWeight = true
    }

    /** Ferme la saisie d'une pesée. */
    fun stopAddingWeight() {
        isAddingWeight = false
    }

    /** Enregistre une pesée de [weight] kg, puis ferme sa saisie. */
    fun addWeight(date: LocalDate, weight: Double) = modifierHistoriquePoids(fermerSaisie = true) { animal ->
        animal.weightHistory + WeightDate(refAnimal = animal.uuid, date = date, value = weight)
    }

    /** Supprime la pesée [weightUuid]. */
    fun deleteWeight(weightUuid: String) = modifierHistoriquePoids(fermerSaisie = false) { animal ->
        animal.weightHistory.filterNot { it.uuid == weightUuid }
    }

    private fun modifierHistoriquePoids(fermerSaisie: Boolean, transformation: (AnimalEv) -> List<WeightDate>) {
        if (!ecritureAutorisee()) return
        viewModelScope.lancerEcriture {
            val affiche = _animal.value ?: return@lancerEcriture
            _animal.value = enregistrerAnimal(affiche.copy(weightHistory = transformation(affiche).toMutableList()))
            if (fermerSaisie) isAddingWeight = false
        }
    }

    fun setAlimentsSelectionnes(aliments: List<AlimentEv>) {
        _alimentsSelectionnes.value = aliments
    }

    fun setAlimentsGroupeB(aliments: List<AlimentEv>) {
        _alimentsGroupeB.value = aliments
    }

    fun setComparaisonActive(active: Boolean) {
        _comparaisonActive.value = active
    }

    /** Nomme le groupe A, ou B si [groupeA] est faux. */
    fun setNomGroupe(groupeA: Boolean, nom: String) {
        if (groupeA) _nomGroupeA.value = nom else _nomGroupeB.value = nom
    }

    /** Affiche l'analyse graphique de [aliments]. */
    fun lancerAnalyseGraphique(aliments: List<AlimentEv>) {
        setAlimentsSelectionnes(aliments)
        _showAnalyseGraphique.value = true
    }

    /** Revient de l'analyse graphique à la sélection des aliments. */
    fun hideAnalyseGraphique() {
        _showAnalyseGraphique.value = false
    }

    /** [consultation] vue depuis un animal du type [typeId] ; inchangée hors mode type. */
    private fun consultationPourAnalyse(
        consultation: ConsultationEv?,
        typeId: String?,
        animal: AnimalEv?
    ): ConsultationEv? {
        if (consultation == null || typeId == null) return consultation
        val type = animal?.typesTroupeau?.firstOrNull { it.id == typeId } ?: return consultation
        return consultation.pourTypeTroupeau(consultation.parametresType(type))
    }

    /** Type analysé dans la définition du troupeau, null hors mode type ou s'il en a été retiré. */
    private fun typeAnalyse(): TypeAnimalTroupeau? =
        _animal.value?.typesTroupeau?.firstOrNull { it.id == _typeTroupeauAnalyse.value }

    /** Paramètres du type analysé dans la consultation sélectionnée, null hors mode type. */
    private fun parametresTypeAnalyse(): ParametresTypeTroupeau? =
        typeAnalyse()?.let { _selectedConsultation.value?.parametresType(it) }

    /** Ration réelle du groupe correspondant à la ration affichée (ou agrégat du mode groupé). */
    private fun rationGroupeTroupeau(): Ration? {
        val scope = _rationAnalysisScope.value
        if (scope.estGroupe) return RationAggregator.agreger(_selectedConsultation.value, scope)
        val courante = _selectedRation.value ?: return null
        return if (courante !== rationProjeteeTroupeau) courante else rationCourante(courante.uuid)
    }

    /**
     * Remplace la ration affichée par la ration d'un animal du type analysé. Si la répartition
     * n'est pas calculable (référentiel ou poids manquant), revient à la ration du groupe.
     */
    private fun projeterRationTroupeau() {
        if (_typeTroupeauAnalyse.value == null) return
        val source = rationGroupeTroupeau() ?: return
        val type = typeAnalyse()
        val facteur = type?.let { facteursRepartition()?.get(it.id) }
        if (type == null || facteur == null) {
            quitterTypeTroupeau(source)
            return
        }
        val nomType = type.nom.ifBlank { translate("troupeau.groupeSansNom") }
        val projetee = rationParAnimalTroupeau(source, facteur, nomType)
        rationProjeteeTroupeau = projetee
        _selectedRation.value = projetee
    }

    /** Part de la ration du groupe revenant à un animal de chaque type ; null si elle n'est pas calculable. */
    private fun facteursRepartition(): Map<String, Double>? {
        val types = _animal.value?.typesTroupeau ?: return null
        val consultation = _selectedConsultation.value ?: return null
        val parId = troupeau.referencesParId()
        val maladies = consultation.referencesMaladies.distinct().mapNotNull { parId[it] }
        return facteursRepartitionTroupeau(types, consultation, parId, maladies)
    }

    private fun quitterTypeTroupeau(source: Ration?) {
        _typeTroupeauAnalyse.value = null
        rationProjeteeTroupeau = null
        _selectedRation.value =
            if (source == null || _rationAnalysisScope.value.estGroupe) source else copieProfonde(source)
    }

    /**
     * Choisit le type d'animaux analysé (null = ration du groupe). L'analyse de ration, les
     * besoins et les graphiques sont alors ceux d'un animal de ce type.
     */
    fun selectTypeTroupeau(typeId: String?) {
        if (_typeTroupeauAnalyse.value == typeId) return
        val types = _animal.value?.typesTroupeau ?: return
        if (typeId != null && types.none { it.id == typeId }) return
        val source = rationGroupeTroupeau()
        if (typeId == null) {
            quitterTypeTroupeau(source)
        } else {
            _typeTroupeauAnalyse.value = typeId
            rationProjeteeTroupeau = null
            // La ration du groupe est projetée par analyserRationSelectionnee
            _selectedRation.value = source
        }
        reanalyserTroupeau()
    }

    /** Après un changement de consultation ou de paramètres : reprojeter et réanalyser. */
    private fun rafraichirTroupeau() {
        val enModeType = _typeTroupeauAnalyse.value != null
        if (_animal.value?.estTroupeau != true) {
            if (enModeType) quitterTypeTroupeau(rationGroupeTroupeau())
            troupeau.effacer()
            return
        }
        if (enModeType) {
            if (typeAnalyse() == null) {
                selectTypeTroupeau(null)
                return
            }
            projeterRationTroupeau()
        }
        reanalyserTroupeau()
    }

    private fun reanalyserTroupeau() {
        _selectedConsultation.value?.let(::calculerValeursMetaboliques)
        if (_selectedRation.value != null) analyserRationSelectionnee() else recalculerAnalyseTroupeau()
    }

    /** Recalcule la répartition et la synthèse par type de la ration du groupe affichée. */
    private fun recalculerAnalyseTroupeau(consultation: ConsultationEv? = _selectedConsultation.value) =
        troupeau.recalculer(_animal.value?.typesTroupeau, consultation, rationGroupeTroupeau())

    /** Modifie l'effectif, le poids, le référentiel, K ou les variables d'un type pour la consultation. */
    internal fun updateParametresTroupeau(parametres: ParametresTypeTroupeau) {
        if (!ecritureAutorisee()) return
        val consultation = _selectedConsultation.value ?: return
        remplacerConsultation(consultation.avecParametresType(parametres))
        rafraichirTroupeau()
    }

    /**
     * Multiplie toutes les quantités de la ration du groupe pour couvrir exactement le besoin
     * énergétique du groupe (proportions entre aliments conservées) ; faux si l'analyse n'est pas prête.
     */
    fun ajusterRationTroupeauEnergie(): Boolean {
        if (_typeTroupeauAnalyse.value != null || _rationAnalysisScope.value.estGroupe) return false
        val analyse = troupeau.analyse.value ?: return false
        val ration = _selectedRation.value ?: return false
        // Analyse encore en cours pour une autre ration : son facteur ne s'applique pas à celle-ci
        if (analyse.rationId != ration.uuid) return false
        val facteur = analyse.facteurAjustementEnergie?.takeIf { it.isFinite() && it > 0.0 } ?: return false
        val ajustee = rationAjusteeTroupeau(ration, facteur)
        updateRation(ajustee)
        proposerAnnulation(ration, ajustee)
        return true
    }

    private companion object {
        const val TAG = "AnimalDetailViewModel"
    }
}
