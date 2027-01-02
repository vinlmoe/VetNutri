package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentEvJson
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.PREFIXE_COPIE_EN_LIGNE
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.PreferencesApplication
import fr.vetbrain.vetnutri_mp.Data.Recette
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Localization.ResourceReader
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.AnimalRepository
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.ConseilRepository
import fr.vetbrain.vetnutri_mp.Repository.ConsultationRepository
import fr.vetbrain.vetnutri_mp.Repository.EquationRepository
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Repository.PreferencesRepository
import fr.vetbrain.vetnutri_mp.Repository.RecipeRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Service.ExcelFoodService
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Theme.EchelleInterface
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.DatabaseVersionManager
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.exportApiEnvelopeToFile
import fr.vetbrain.vetnutri_mp.importApiFromFile
import fr.vetbrain.vetnutri_mp.importFoodsFromFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Paramètres de l'application : échelle de l'interface, préférences, imports et exports, remise à
 * zéro de la base et mise à jour depuis les données intégrées.
 */
class SettingsViewModel(
        internal val animalRepository: AnimalRepository,
        internal val foodRepository: FoodRepository,
        internal val recipeRepository: RecipeRepository? = null,
        internal val referenceEvRepository: ReferenceEvRepositoryInterface? = null,
        internal val equationRepository: EquationRepository? = null,
        internal val biblioRefRepository: BiblioRefRepository? = null,
        internal val consultationRepository: ConsultationRepository? = null,
        internal val conseilRepository: ConseilRepository? = null,
        // Instance partagée : une préférence enregistrée ici est vue par la fiche animal
        private val preferencesRepository: PreferencesRepository? = null,
        private val synchronisation: SynchronisationService? = null
) : ViewModel(), SuiviImportApi by SuiviImportEnMemoire() {

    /**
     * Appareil associé à un espace : la base partagée est en lecture seule. Les suppressions en masse
     * et les imports dans la base standard sont alors refusés : réécrire une fiche partagée la
     * convertirait en fiche personnelle, et toute suppression partirait vers l'espace.
     */
    suspend fun catalogueGereParLeServeur(): Boolean = synchronisation.gereLeCatalogue()

    /** Nom de l'espace associé (null : aucun). */
    val espaceAssocie: String? get() = synchronisation?.etat?.value?.espace?.name

    private suspend fun refuserSiCatalogueDuServeur() {
        if (catalogueGereParLeServeur()) throw IllegalStateException(translate("catalogue.verrouille"))
    }

    // Listes proposées par la sélection d'export (Paramètres > Import/Export)

    suspend fun getAllAnimals(): List<AnimalEv> = animalRepository.getAllAnimals()

    suspend fun getAllFoods(): List<AlimentEv> = foodRepository.getAllFoods()

    suspend fun getAllRecipes(): List<Recette> = recipeRepository?.getAllRecipesAsRecette().orEmpty()

    suspend fun getAllEquations(): List<Equation> = equationRepository?.getAllEquations().orEmpty()

    suspend fun getAllReferences(): List<ReferenceEv> = referenceEvRepository?.getAllReferenceEv().orEmpty()

    suspend fun getActiveAdvices(): List<HtmlSection> = conseilRepository?.getConseilsActifs()?.getOrThrow().orEmpty()

    /** Préférences courantes ; défaut si le dépôt n'est pas fourni (aperçus, tests). */
    suspend fun getLoadedPreferences(): PreferencesApplication =
            preferencesRepository?.getLoadedPreferences() ?: PreferencesApplication()

    suspend fun savePreferences(preferences: PreferencesApplication) {
        preferencesRepository?.savePreferences(preferences)
    }

    /** Import d'aliments : compléter les nutriments déjà enregistrés au lieu de les remplacer. */
    var importMergeNutrients: Boolean = false

    /** Import d'aliments : ne réécrire un aliment connu que si celui du fichier est plus récent. */
    var importOnlyIfNewer: Boolean = false

    private val _importResult = MutableStateFlow<ImportResult?>(null)
    val importResult: StateFlow<ImportResult?> = _importResult.asStateFlow()

    /** Bilan d'un import. */
    sealed class ImportResult {
        /** [count] éléments au total. */
        data class Success(
                val count: Int,
                val importedCount: Int = count,
                val updatedCount: Int = 0,
                val errorCount: Int = 0,
                val conseils: Int = 0
        ) : ImportResult()

        data class Error(val message: String) : ImportResult()
    }

    /** Applique l'échelle de l'interface et la garde pour les prochaines ouvertures. */
    private fun setUiScale(scale: Float) {
        EchelleInterface.regler(scale)
        viewModelScope.lancerEcriture { EchelleInterface.enregistrer() }
    }

    /** Agrandit l'interface d'un pas. */
    fun incrementUiScale() = setUiScale(EchelleInterface.valeur + EchelleInterface.PAS)

    /** Réduit l'interface d'un pas. */
    fun decrementUiScale() = setUiScale(EchelleInterface.valeur - EchelleInterface.PAS)

    /** Revient à la taille normale. */
    fun resetUiScale() = setUiScale(1f)

    fun resetImportResult() {
        _importResult.value = null
    }

    fun setImportResult(result: ImportResult) {
        _importResult.value = result
    }

    /** Ouvre le sélecteur de la plateforme, puis importe les aliments du fichier choisi. */
    fun importFoodsFromFileUI() = importFoodsFromFile(this)

    /** Ouvre le sélecteur de la plateforme, puis importe l'export de l'application choisi. */
    fun importApiFromFileUI() = importApiFromFile(this)

    /** Supprime les aliments inutilisés et rend leur nombre, puis celui des aliments gardés. */
    suspend fun clearAllFoods(): Pair<Int, Int> {
        refuserSiCatalogueDuServeur()
        return foodRepository.clearAllFoods() to foodRepository.getFoodsCount()
    }

    /** Supprime tous les animaux et rend leur nombre. */
    suspend fun clearAllAnimals(): Int = animalRepository.clearAllAnimals()

    /** Importe [foodsList] selon [importMergeNutrients] et [importOnlyIfNewer] ; le bilan s'affiche. */
    suspend fun importFoodsFromList(foodsList: List<AlimentEvJson>) {
        refuserSiCatalogueDuServeur()
        val bilan =
                foodRepository.importFoods(
                        foodsList,
                        mergeNutrients = importMergeNutrients,
                        importOnlyIfNewer = importOnlyIfNewer
                )
        _importResult.value =
                ImportResult.Success(
                        count = bilan.totalCount,
                        importedCount = bilan.importedCount,
                        updatedCount = bilan.updatedCount,
                        errorCount = bilan.errorCount
                )
    }

    /** Valeurs importées dont le nutriment est inconnu, tant que l'utilisateur n'a pas répondu. */
    val valeursInconnues get() = foodRepository.valeursInconnues

    /** Crée les nutriments inconnus [choisis] (par étiquette), avec leurs valeurs ; celles des autres sont oubliées. */
    fun creerNutrimentsInconnus(choisis: Set<String>) {
        viewModelScope.lancerEcriture {
            val gardees = valeursInconnues.value.filter { it.nutriment.label in choisis }
            if (gardees.isNotEmpty()) foodRepository.creerNutriments(gardees)
            foodRepository.oublierValeursInconnues()
        }
    }

    /** Supprime tous les référentiels et rend leur nombre. */
    suspend fun clearAllReferences(): Int {
        refuserSiCatalogueDuServeur()
        return referenceEvRepository?.clearAllReferences() ?: 0
    }

    /** Supprime toutes les équations et rend leur nombre. */
    suspend fun clearAllEquations(): Int {
        refuserSiCatalogueDuServeur()
        return equationRepository?.clearAllEquations() ?: 0
    }

    /** Supprime toutes les références bibliographiques et rend leur nombre. */
    suspend fun clearAllBiblioRefs(): Int {
        refuserSiCatalogueDuServeur()
        return biblioRefRepository?.clearAllBiblioRefs() ?: 0
    }

    /**
     * Met la base à jour depuis les données intégrées à l'application (aliments, référentiels,
     * équations). Sans [forceImport], rien n'est fait si leur version est déjà importée, sauf si la
     * base n'a aucun aliment.
     */
    suspend fun relaunchAutomaticImport(forceImport: Boolean = false): ImportResult {
        if (catalogueGereParLeServeur()) return ImportResult.Error(translate("catalogue.verrouille"))
        // Journal de l'import, écrit seulement en cas d'échec : il dit quels éléments ont été refusés
        val journal = mutableListOf<String>()
        return try {
            val versions = DatabaseVersionManager()
            val lecteur = ResourceReader()
            // Version lue seule d'abord : le fichier entier peut saturer la mémoire d'un téléphone
            val versionIntegree = lireVersionIntegree(lecteur)
            val nombreAliments = foodRepository.getFoodsCount()
            if (!forceImport && nombreAliments > 0 && !versions.isJsonUpdateNeededByVersion(versionIntegree)) {
                val nombreReferentiels = referenceEvRepository?.getReferencesCount() ?: 0
                return ImportResult.Success(count = nombreAliments + nombreReferentiels, importedCount = 0)
            }

            val donnees = lireDonneesIntegrees(lecteur)
            if (donnees.foods.isEmpty() && donnees.references.isEmpty() && donnees.animals.isEmpty()) {
                throw IllegalStateException(translate("settings.importFileEmpty"))
            }
            val nombres = exportImport().importAll(
                    envelope = donnees,
                    listener = ExportImportRepository.ImportProgressListener(onProgress = {}, onLog = { journal += it })
            ).requireComplete()

            versions.updateJsonVersionAfterImport(versionIntegree ?: donnees.version)
            versions.getStoredJsonVersion()?.let { versions.updateDatabaseVersion(it) }
            ImportResult.Success(
                    count = nombres.animals + nombres.foods + nombres.equations + nombres.references,
                    conseils = nombres.conseils
            )
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            journal.forEach { AppLog.d(TAG, it) }
            AppLog.e(TAG, "Mise à jour depuis les données intégrées", e)
            ImportResult.Error(translate("settings.autoImportErrorFormat", e.messageLisible()))
        }
    }

    // Les ressources sont à la racine sur iOS, sous « data/ » sur les autres plateformes

    /** Version des données intégrées ; null si elle est illisible (la mise à jour est alors tentée). */
    private fun lireVersionIntegree(lecteur: ResourceReader): String? =
            lecteur.readJsonVersion(DONNEES_INTEGREES) ?: lecteur.readJsonVersion("data/$DONNEES_INTEGREES")

    private fun lireDonneesIntegrees(lecteur: ResourceReader): ApiEnvelope =
            try {
                try {
                    lecteur.readApiEnvelopeOptimized(DONNEES_INTEGREES)
                } catch (e: Exception) {
                    e.rethrowIfCancellation()
                    lecteur.readApiEnvelopeOptimized("data/$DONNEES_INTEGREES")
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                throw IllegalStateException(translate("settings.importFileNotFound", e.messageLisible()), e)
            }

    /** Lance [relaunchAutomaticImport] pour la durée du ViewModel : quitter l'écran ne l'interrompt pas. */
    fun launchAutomaticImport(forceImport: Boolean = false, onResult: (ImportResult) -> Unit) {
        viewModelScope.launch {
            onResult(withContext(AppDispatchers.IO) { relaunchAutomaticImport(forceImport) })
        }
    }

    /**
     * Enregistre dans un fichier les éléments choisis ([ExportImportRepository.ExportSelectionOptions.animalIds]…), et
     * les fiches que les animaux choisis utilisent ; toute la base si rien n'est choisi.
     */
    fun exporterVersFichier(choix: ExportImportRepository.ExportSelectionOptions) {
        val tout = with(choix) {
            listOf(animalIds, foodIds, recipeIds, referenceIds, equationIds, conseilIds).all { it.isEmpty() }
        }
        val options = choix.copy(
            includeAnimals = tout || choix.animalIds.isNotEmpty(),
            includeFoods = tout || choix.foodIds.isNotEmpty(),
            includeRations = tout,
            includeRecipes = tout || choix.recipeIds.isNotEmpty(),
            includeEquations = tout || choix.equationIds.isNotEmpty(),
            includeConseils = tout || choix.conseilIds.isNotEmpty(),
            includeLinkedFromAnimals = true
        )
        viewModelScope.launch {
            try {
                withContext(AppDispatchers.IO) {
                    exportApiEnvelopeToFile(exportImport().exportWithSelectionEnvelope(options), "vetnutri_export.json")
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                UserErrors.report(translate("exportApi.impossible", e.messageLisible()), e)
            }
        }
    }

    /** Import et export des aliments en CSV ; null sans dépôt de références bibliographiques. */
    fun serviceCsvAliments(): ExcelFoodService? = biblioRefRepository?.let { ExcelFoodService(foodRepository, it) }

    /** Éditeur des recettes ; seulement pour un ViewModel qui a reçu leur dépôt. */
    fun editeurDeRecettes(): RecipeEditViewModel =
        RecipeEditViewModel(checkNotNull(recipeRepository) { "Dépôt des recettes absent" }, foodRepository)

    /** Import et export sur les dépôts de ce ViewModel. */
    internal fun exportImport() = ExportImportRepository(
            animalRepository = animalRepository,
            foodRepository = foodRepository,
            equationRepository = equationRepository,
            referenceRepository = referenceEvRepository,
            biblioRepository = biblioRefRepository,
            consultationRepository = consultationRepository,
            recipeRepository = recipeRepository,
            conseilRepository = conseilRepository
    )

    /**
     * Sélection d'export d'un animal : l'animal, les aliments de ses rations, les référentiels
     * de ses consultations et les équations de ces référentiels (les références
     * bibliographiques liées suivent automatiquement).
     */
    private suspend fun animalExportSelection(animal: AnimalEv): ExportImportRepository.ExportSelectionOptions =
            withContext(AppDispatchers.IO) {
                val foodIds = animal.consultations.asSequence()
                        .flatMap { it.rations }
                        .flatMap { it.alimentMutableList }
                        .flatMap { listOfNotNull(it.refAlimUnif, it.aliment?.uuid) }
                        .filterTo(mutableSetOf<String>()) { it.isNotBlank() }
                // Référentiels des groupes d'un troupeau compris : sans eux, sa ration ne s'analyse pas
                val referenceIds = animal.consultations.flatMapTo(mutableSetOf<String>()) { consultation ->
                    listOfNotNull(consultation.referenceGeneraleId) + consultation.referencesMaladies +
                            consultation.parametresTroupeau.mapNotNull { it.referenceId }
                }
                val equationIds = referenceIds.flatMapTo(mutableSetOf<String>()) { id ->
                    referenceEvRepository?.getReferenceEvById(id)?.obtenirToutesEquations().orEmpty().map { it.uuid }
                }
                ExportImportRepository.ExportSelectionOptions(
                        includeAnimals = true,
                        includeFoods = true,
                        includeRations = true,
                        includeRecipes = false,
                        includeEquations = true,
                        includeConseils = false,
                        animalIds = setOf(animal.uuid),
                        foodIds = foodIds,
                        referenceIds = referenceIds,
                        equationIds = equationIds
                )
            }

    /** Enveloppe d'export complète d'un animal (export fichier). */
    suspend fun exportAnimalEnvelope(animal: AnimalEv): ApiEnvelope =
            exportImport().exportWithSelectionEnvelope(animalExportSelection(animal))

    /** JSON d'export complet d'un animal (partage en ligne). */
    suspend fun exportAnimalJson(animal: AnimalEv): String =
            exportImport().exportWithSelection(animalExportSelection(animal))

    /** Animaux de la base, sans ceux importés d'une copie d'examen. */
    suspend fun animaux(): List<AnimalEv> = withContext(AppDispatchers.IO) {
        animalRepository.getAllAnimals().filterNot { it.uuid.startsWith(PREFIXE_COPIE_EN_LIGNE) }
    }

    /** Relit un animal en base (ex. pour obtenir un jsonbinId à jour). */
    suspend fun reloadAnimal(uuid: String): AnimalEv? =
            withContext(AppDispatchers.IO) { animalRepository.getAnimalById(uuid) }

    private companion object {
        const val TAG = "SettingsViewModel"
        const val DONNEES_INTEGREES = "vetnutri_export_init.json"
    }
}
