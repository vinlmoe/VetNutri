package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.CatalogueRaces
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Data.ExamSession
import fr.vetbrain.vetnutri_mp.Data.estExportDeLApplication
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.AnimalRepository
import fr.vetbrain.vetnutri_mp.Repository.BiblioRefRepository
import fr.vetbrain.vetnutri_mp.Repository.ConseilRepository
import fr.vetbrain.vetnutri_mp.Repository.ConsultationRepository
import fr.vetbrain.vetnutri_mp.Repository.EquationRepository
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Repository.RecipeRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Repository.ResumeConsultations
import fr.vetbrain.vetnutri_mp.Service.ShareLink
import fr.vetbrain.vetnutri_mp.Service.ShareOptions
import fr.vetbrain.vetnutri_mp.Service.createJsonShareService
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.ImportUtils
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.createPreferencesStorage
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Liste des animaux : recherche, filtres (espèce, mots-clés, examen), tri, suppression et imports.
 * Les dépôts facultatifs ne servent qu'aux exports et imports complets.
 */
class AnimalListViewModel(
    private val animalRepository: AnimalRepository,
    private val foodRepository: FoodRepository? = null,
    private val recipeRepository: RecipeRepository? = null,
    private val referenceEvRepository: ReferenceEvRepositoryInterface? = null,
    private val equationRepository: EquationRepository? = null,
    private val biblioRefRepository: BiblioRefRepository? = null,
    private val consultationRepository: ConsultationRepository? = null,
    private val conseilRepository: ConseilRepository? = null
) : ViewModel(), SuiviImportApi by SuiviImportEnMemoire() {
    /** Ordre d'affichage : dernière consultation d'abord, nom, ou animaux les plus âgés d'abord. */
    enum class AnimalSortOrder {
        LAST_CONSULTATION,
        NAME_ASC,
        AGE
    }

    /** Animal de la liste et ses textes de recherche et de tri, normalisés une fois à la lecture de la base. */
    private class FicheAnimal(val animal: AnimalEv) {
        val nomTri: String = animal.nom.lowercase()
        private val texte: String
        private val texteExamen: String

        init {
            // Race reconnue au catalogue : trouvée par son nom dans chaque langue
            val race = CatalogueRaces.trouver(animal.race, animal.getEspece())
            val champs = arrayOf(animal.id, animal.nom, animal.ownerName, animal.race, race?.fr, race?.en, race?.zh)
            texte = Recherche.indexer(*champs)
            texteExamen =
                if (animal.examStudentId == null) texte else Recherche.indexer(*champs, animal.examStudentId)
        }

        /** L'identifiant de l'étudiant ne se cherche que dans les [dossiersExamen]. */
        fun correspond(mots: List<String>, dossiersExamen: Boolean): Boolean =
            Recherche.correspond(mots, if (dossiersExamen) texteExamen else texte)
    }

    private val preferencesStorage = createPreferencesStorage()

    /** Animaux de la base, par ordre alphabétique : les autres tris, stables, le gardent à égalité. */
    private val fiches = MutableStateFlow<List<FicheAnimal>>(emptyList())

    private val _listeChargee = MutableStateFlow(false)
    /** Vrai une fois la base lue : une liste vide est alors une base (ou une recherche) sans animal. */
    val listeChargee: StateFlow<Boolean> = _listeChargee.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedEspece = MutableStateFlow<Espece?>(null)
    val selectedEspece: StateFlow<Espece?> = _selectedEspece.asStateFlow()

    private val _sortOrder = MutableStateFlow(AnimalSortOrder.NAME_ASC)
    val sortOrder: StateFlow<AnimalSortOrder> = _sortOrder.asStateFlow()

    private val _keywordIncludeIds = MutableStateFlow<Set<String>>(emptySet())
    val keywordIncludeIds: StateFlow<Set<String>> = _keywordIncludeIds.asStateFlow()

    private val _keywordExcludeIds = MutableStateFlow<Set<String>>(emptySet())
    val keywordExcludeIds: StateFlow<Set<String>> = _keywordExcludeIds.asStateFlow()

    private val _availableKeywords = MutableStateFlow<List<ConsultationKeyword>>(emptyList())
    val availableKeywords: StateFlow<List<ConsultationKeyword>> = _availableKeywords.asStateFlow()

    /** Mots-clés et dernière date de consultation de chaque animal. */
    private val resumes = MutableStateFlow<Map<String, ResumeConsultations>>(emptyMap())

    private val examSession = MutableStateFlow<ExamSession?>(null)

    private val _showExamDossiers = MutableStateFlow(false)
    val showExamDossiers: StateFlow<Boolean> = _showExamDossiers.asStateFlow()

    /** Espèces proposées au filtre ; null : toutes. */
    val availableEspeces: List<Espece?> = listOf(null) + Espece.connues

    /** Animaux retenus par la recherche et les filtres, dans l'ordre choisi. */
    val animals: StateFlow<List<AnimalEv>> =
        combine(
            listOf(
                fiches, _searchQuery, _selectedEspece, _sortOrder, _keywordIncludeIds, _keywordExcludeIds,
                resumes, examSession, _showExamDossiers
            )
        ) { animauxAffiches() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _importResult = MutableStateFlow<ImportResult?>(null)
    val importResult: StateFlow<ImportResult?> = _importResult.asStateFlow()

    init {
        loadSavedSortOrder()
    }

    /** Relit les animaux, puis leurs mots-clés et dates de consultation. */
    fun loadAnimals() {
        viewModelScope.launch {
            fiches.value = animalRepository.getAllAnimals().map(::FicheAnimal).sortedBy { it.nomTri }
            refreshKeywordData()
            // Après les mots-clés : la liste filtrée a eu le temps de suivre
            _listeChargee.value = true
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSelectedEspece(espece: Espece?) {
        _selectedEspece.value = espece
    }

    /** Change le tri et le garde pour les prochaines ouvertures. */
    fun setSortOrder(sortOrder: AnimalSortOrder) {
        _sortOrder.value = sortOrder
        viewModelScope.launch {
            try {
                preferencesStorage.saveString(KEY_ANIMAL_SORT_ORDER, sortOrder.name)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.w(TAG, "Ordre de tri non enregistré", e)
            }
        }
    }

    /** Session d'examen en cours : la liste se limite aux dossiers de cet étudiant ; null hors examen. */
    fun setExamSession(session: ExamSession?) {
        examSession.value = session
    }

    /** Hors session d'examen, montre les dossiers d'examen à la place des animaux ordinaires. */
    fun setShowExamDossiers(show: Boolean) {
        _showExamDossiers.value = show
    }

    /** Animaux ayant tous les mots-clés [includeIds] et aucun des mots-clés [excludeIds]. */
    fun setKeywordFilters(includeIds: Set<String>, excludeIds: Set<String>) {
        _keywordIncludeIds.value = includeIds
        _keywordExcludeIds.value = excludeIds
    }

    /** Retire le filtre par mots-clés. */
    fun clearKeywordFilters() = setKeywordFilters(emptySet(), emptySet())

    private fun animauxAffiches(): List<AnimalEv> {
        val mots = Recherche.mots(_searchQuery.value)
        val espece = _selectedEspece.value
        val inclus = _keywordIncludeIds.value
        val exclus = _keywordExcludeIds.value
        val resumes = resumes.value
        val session = examSession.value
        val dossiersExamen = _showExamDossiers.value

        val retenues = fiches.value.filter { fiche ->
            val animal = fiche.animal
            val motsCles = resumes[animal.uuid]?.keywordIds.orEmpty()
            (if (session != null) animal.estDeLaSession(session) else animal.estDossierExamen() == dossiersExamen) &&
                (espece == null || animal.getEspece() == espece) &&
                motsCles.containsAll(inclus) &&
                exclus.none { it in motsCles } &&
                fiche.correspond(mots, dossiersExamen)
        }
        val triees = when (_sortOrder.value) {
            AnimalSortOrder.NAME_ASC -> retenues
            AnimalSortOrder.AGE -> retenues.sortedWith(compareBy(nullsLast<Int>()) { it.animal.birthdate?.year })
            AnimalSortOrder.LAST_CONSULTATION -> retenues.sortedByDescending { fiche ->
                resumes[fiche.animal.uuid]?.derniereDate
                    ?: fiche.animal.consultations.mapNotNull { it.date }.maxOrNull()
            }
        }
        return triees.map { it.animal }
    }

    private fun AnimalEv.estDossierExamen(): Boolean = !examExerciseId.isNullOrBlank()

    /** Un champ laissé vide dans la [session] n'est pas un critère. */
    private fun AnimalEv.estDeLaSession(session: ExamSession): Boolean =
        estDossierExamen() &&
            (session.studentId.isBlank() || examStudentId == session.studentId) &&
            (session.studentNumber.isBlank() || examStudentNumber == session.studentNumber)

    /** Met en ligne les dossiers de la [session] (avec aliments et référentiels liés) et rend leur lien. */
    suspend fun exportExamAnimalsToJsonBin(session: ExamSession): Result<ShareLink> =
        withContext(AppDispatchers.IO) {
            try {
                val dossiers = animalRepository.getAllAnimals().filter { it.estDeLaSession(session) }
                if (dossiers.isEmpty()) {
                    return@withContext Result.failure(
                        Exception(translate(LocalizationKeys.AnimalList.EXPORT_EXAM_NO_ANIMALS))
                    )
                }
                if (consultationRepository == null) {
                    return@withContext Result.failure(
                        Exception(translate(LocalizationKeys.AnimalList.EXPORT_EXAM_MISSING_REFS))
                    )
                }
                val contenu = exportImport().exportWithSelection(
                    ExportImportRepository.ExportSelectionOptions(
                        includeAnimals = true,
                        includeFoods = false,
                        includeRations = true,
                        includeRecipes = false,
                        includeEquations = false,
                        includeConseils = false,
                        includeLinkedFromAnimals = true,
                        animalIds = dossiers.map { it.uuid }.toSet()
                    )
                )
                createJsonShareService().uploadJson(
                    contenu,
                    ShareOptions(binName = "exam_${session.studentId}", encryptJson = false, isPrivate = false)
                )
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                Result.failure(
                    Exception(translate(LocalizationKeys.AnimalList.EXPORT_EXAM_ERROR_DETAIL, e.messageLisible()), e)
                )
            }
        }

    /**
     * Mots-clés proposés et résumés des consultations : une seule lecture pour tous les animaux, sans
     * leurs rations (charger chaque consultation entière prenait plusieurs secondes).
     */
    private suspend fun refreshKeywordData() {
        val repository = consultationRepository ?: return
        _availableKeywords.value = lireOuNull(TAG, "Mots-clés illisibles") { repository.getAllKeywords() }.orEmpty()
        resumes.value =
            lireOuNull(TAG, "Résumés des consultations illisibles") { repository.getConsultationSummaries() }
                .orEmpty()
    }

    /** Supprime [animal] ; la liste est relue même en cas d'échec, pour montrer l'état réel. */
    fun deleteAnimal(animal: AnimalEv) {
        viewModelScope.lancerEcriture {
            try {
                animalRepository.deleteAnimal(animal)
            } finally {
                loadAnimals()
            }
        }
    }

    private fun loadSavedSortOrder() {
        viewModelScope.launch {
            val nom = lireOuNull(TAG, "Ordre de tri illisible") {
                preferencesStorage.getString(KEY_ANIMAL_SORT_ORDER, AnimalSortOrder.NAME_ASC.name)
            }
            _sortOrder.value = AnimalSortOrder.entries.find { it.name == nom } ?: AnimalSortOrder.NAME_ASC
        }
    }

    fun setImportResult(result: ImportResult) {
        _importResult.value = result
    }

    fun setImportError(message: String) = setImportResult(ImportResult.Error(message))

    fun resetImportResult() {
        _importResult.value = null
    }

    /**
     * Importe un partage jsonbin.io, désigné par son identifiant, son adresse ou le contenu de son QR code.
     * [accepterRemplacement] reçoit les noms des animaux de la base qu'il remplacerait ; null s'il refuse : rien
     * n'est alors importé.
     */
    suspend fun importFromJsonBin(
        binIdOrUrl: String,
        accepterRemplacement: suspend (List<String>) -> Boolean
    ): ImportResult? {
        startApiImport()
        return try {
            telechargerEtImporter(binIdOrUrl, accepterRemplacement)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            appendApiImportLog(translate(LocalizationKeys.AnimalList.IMPORT_LOG_ERROR, e.messageLisible()))
            ImportResult.Error(translate(LocalizationKeys.AnimalList.IMPORT_JSONBIN_ERROR, e.messageLisible()))
        } finally {
            finishApiImport()
        }
    }

    private suspend fun telechargerEtImporter(
        binIdOrUrl: String,
        accepterRemplacement: suspend (List<String>) -> Boolean
    ): ImportResult? {
        appendApiImportLog(translate(LocalizationKeys.AnimalList.IMPORT_LOG_START))
        val shareService = createJsonShareService()

        // QR code d'un partage chiffré : identifiant, clé et vecteur d'initialisation
        val qrPayload = shareService.parseQrPayload(binIdOrUrl)
        val binId = when {
            qrPayload != null -> qrPayload.binId
            "jsonbin.io" in binIdOrUrl ->
                shareService.extractBinIdFromUrl(binIdOrUrl) ?: return ImportResult.Error(
                    translate(LocalizationKeys.AnimalList.IMPORT_BIN_ID_EXTRACT_ERROR, binIdOrUrl)
                )
            else -> binIdOrUrl
        }
        if (qrPayload != null) appendApiImportLog(translate(LocalizationKeys.AnimalList.IMPORT_LOG_QR_DETECTED, binId))

        appendApiImportLog(translate(LocalizationKeys.AnimalList.IMPORT_LOG_DOWNLOADING, binId))
        updateApiImportProgress(0.1)
        val contenu = shareService.downloadJson(binId, qrPayload?.key, qrPayload?.iv).getOrElse { erreur ->
            return ImportResult.Error(
                translate(LocalizationKeys.AnimalList.IMPORT_DOWNLOAD_ERROR, erreur.message ?: "")
            )
        }
        appendApiImportLog(translate(LocalizationKeys.AnimalList.IMPORT_LOG_JSON_DOWNLOADED, "${contenu.length}"))
        updateApiImportProgress(0.3)
        return importerPartage(contenu, accepterRemplacement)
    }

    /** Importe le [contenu] d'un partage ; voir [importFromJsonBin]. */
    internal suspend fun importerPartage(
        contenu: String,
        accepterRemplacement: suspend (List<String>) -> Boolean
    ): ImportResult? {
        if (foodRepository == null || recipeRepository == null || referenceEvRepository == null ||
            equationRepository == null || biblioRefRepository == null || consultationRepository == null ||
            conseilRepository == null
        ) {
            return ImportResult.Error(translate(LocalizationKeys.AnimalList.IMPORT_MISSING_REPOSITORIES))
        }
        appendApiImportLog(translate(LocalizationKeys.AnimalList.IMPORT_LOG_PARSING))
        updateApiImportProgress(0.4)
        val animaux = identifiantsAnimaux(contenu)
        val connus = withContext(AppDispatchers.IO) { animalRepository.getAllAnimals() }.filter { it.uuid in animaux }
        if (connus.isNotEmpty() && !accepterRemplacement(connus.map { it.nom })) return null
        // Contenu d'un tiers : il ne remplace aucun aliment, référentiel ni équation de la base
        val nombres = exportImport().importerFichier(
            contenu,
            sansReecrire = true,
            listener = ExportImportRepository.ImportProgressListener(
                // L'import occupe la barre de 40 à 90 %
                onProgress = { updateApiImportProgress(0.4 + it * 0.5) },
                onLog = ::appendApiImportLog
            )
        ).requireComplete()
        updateApiImportProgress(1.0)

        val total = with(nombres) {
            animals + foods + equations + references + biblios + rations + recipes + conseils
        }
        appendApiImportLog(translate(LocalizationKeys.AnimalList.IMPORT_LOG_SUCCESS))
        appendApiImportLog(translate(LocalizationKeys.AnimalList.IMPORT_LOG_RESULT_COUNT, "$total"))
        loadAnimals()
        return ImportResult.Success(
            count = nombres.animals,
            conseils = nombres.conseils,
            animalIds = animaux
        )
    }

    /** Identifiants des animaux d'un export de l'application. */
    private fun identifiantsAnimaux(contenu: String): List<String> =
        Json.parseToJsonElement(contenu).jsonObject["animals"]?.jsonArray.orEmpty()
            .mapNotNull { (it as? JsonObject)?.get("uuid")?.jsonPrimitive?.content }

    /** Relit un animal en entier. */
    suspend fun getAnimalById(uuid: String): AnimalEv? =
        withContext(AppDispatchers.IO) { animalRepository.getAnimalById(uuid) }

    private fun exportImport() = ExportImportRepository(
        animalRepository = animalRepository,
        foodRepository = foodRepository,
        equationRepository = equationRepository,
        referenceRepository = referenceEvRepository,
        biblioRepository = biblioRefRepository,
        consultationRepository = consultationRepository,
        recipeRepository = recipeRepository,
        conseilRepository = conseilRepository
    )

    /** Importe les animaux d'un fichier : export de l'application ou fichier de l'ancienne version. */
    fun importAnimalsFromJson(jsonContent: String) {
        viewModelScope.launch {
            _importResult.value = try {
                if (estExportDeLApplication(jsonContent)) importerExport(jsonContent)
                else importerAncienFichier(jsonContent)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(TAG, "Import d'animaux", e)
                ImportResult.Error(e.message ?: translate(LocalizationKeys.General.UNKNOWN_ERROR))
            }
        }
    }

    /**
     * Export de l'application, souvent reçu d'un confrère : ses aliments et référentiels déjà connus
     * sont cités, jamais réécrits.
     */
    private suspend fun importerExport(jsonContent: String): ImportResult {
        val nombres = exportImport().importerFichier(jsonContent, sansReecrire = true)
        loadAnimals()
        return when {
            nombres.errorCount > 0 ->
                ImportResult.Error(translate(LocalizationKeys.AnimalList.IMPORT_ANIMALS_FAILED))
            nombres.animals == 0 ->
                ImportResult.Error(translate(LocalizationKeys.AnimalList.IMPORT_NO_ANIMAL_FOUND))
            else -> ImportResult.Success(nombres.animals)
        }
    }

    private suspend fun importerAncienFichier(jsonContent: String): ImportResult {
        val contenu = ImportUtils.importAnimalsFromJson(jsonContent)
        if (contenu.animals.isEmpty()) {
            return ImportResult.Error(translate(LocalizationKeys.AnimalList.IMPORT_NO_ANIMAL_FOUND))
        }
        if (contenu.foods.isNotEmpty()) {
            try {
                animalRepository.getFoodRepository()?.importFoods(contenu.foods)
            } catch (e: Exception) {
                // Les animaux restent à reprendre, même sans les aliments de leurs rations
                e.rethrowIfCancellation()
                AppLog.e(TAG, "Aliments des rations non importés", e)
            }
        }
        return try {
            val bilan = animalRepository.importAnimals(contenu.animals)
            val repris = bilan.importedCount + bilan.updatedCount
            if (repris == 0) return ImportResult.Error(translate(LocalizationKeys.AnimalList.IMPORT_ANIMALS_FAILED))
            loadAnimals()
            ImportResult.Success(repris)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e(TAG, "Animaux non importés", e)
            ImportResult.Error(translate(LocalizationKeys.AnimalList.IMPORT_ANIMALS_ERROR, e.messageLisible()))
        }
    }

    /** Bilan d'un import d'animaux. */
    sealed class ImportResult {
        /** [count] animaux repris ; [animalIds] n'est connu que pour un partage en ligne. */
        data class Success(
            val count: Int,
            val conseils: Int = 0,
            val animalIds: List<String> = emptyList()
        ) : ImportResult()

        data class Error(val message: String) : ImportResult()
    }

    private companion object {
        const val TAG = "AnimalListViewModel"
        const val KEY_ANIMAL_SORT_ORDER = "animal_list.sort_order"
    }
}
