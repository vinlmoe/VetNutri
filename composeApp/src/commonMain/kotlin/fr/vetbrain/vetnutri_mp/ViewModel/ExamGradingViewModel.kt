package fr.vetbrain.vetnutri_mp.ViewModel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.CritereBareme
import fr.vetbrain.vetnutri_mp.Data.DossierNotation
import fr.vetbrain.vetnutri_mp.Data.ExamCopyImportEntry
import fr.vetbrain.vetnutri_mp.Data.ExamCopyImportSession
import fr.vetbrain.vetnutri_mp.Data.ExamGrade
import fr.vetbrain.vetnutri_mp.Data.ExamGradeDetail
import fr.vetbrain.vetnutri_mp.Data.ExamGradingRuleSet
import fr.vetbrain.vetnutri_mp.Data.FichierJson
import fr.vetbrain.vetnutri_mp.Data.FlexibleCriterionRule
import fr.vetbrain.vetnutri_mp.Data.FlexibleMetricKind
import fr.vetbrain.vetnutri_mp.Data.RationScope
import fr.vetbrain.vetnutri_mp.Data.RuleSnapshotEntry
import fr.vetbrain.vetnutri_mp.Data.StatistiquesNotes
import fr.vetbrain.vetnutri_mp.Data.corrigerLesReponses
import fr.vetbrain.vetnutri_mp.Data.decoderDossierNotation
import fr.vetbrain.vetnutri_mp.Data.encoderDossierNotation
import fr.vetbrain.vetnutri_mp.Data.estUnCasDe
import fr.vetbrain.vetnutri_mp.Data.exerciceDuCas
import fr.vetbrain.vetnutri_mp.Data.extraireEnregistrementJsonBin
import fr.vetbrain.vetnutri_mp.Data.identifiantEtudiant
import fr.vetbrain.vetnutri_mp.Data.identifiantsCopies
import fr.vetbrain.vetnutri_mp.Data.lireCsvMoodle
import fr.vetbrain.vetnutri_mp.Data.noteAutomatique
import fr.vetbrain.vetnutri_mp.Data.notesAPublier
import fr.vetbrain.vetnutri_mp.Data.pointsBareme
import fr.vetbrain.vetnutri_mp.Data.preparerCopieJson
import fr.vetbrain.vetnutri_mp.Data.preparerCopieRemise
import fr.vetbrain.vetnutri_mp.Data.remiseDeLAnimal
import fr.vetbrain.vetnutri_mp.Data.statistiquesNotes
import fr.vetbrain.vetnutri_mp.Data.tentativeDeLAnimal
import fr.vetbrain.vetnutri_mp.Examens.ExamenEnLigne
import fr.vetbrain.vetnutri_mp.Examens.ReponsesRendues
import fr.vetbrain.vetnutri_mp.Examens.ServiceExamens
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.AnimalRepository
import fr.vetbrain.vetnutri_mp.Repository.CacheNotation
import fr.vetbrain.vetnutri_mp.Repository.ExamGradingRepository
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository
import fr.vetbrain.vetnutri_mp.Repository.FichesRecues
import fr.vetbrain.vetnutri_mp.Repository.FoodRepository
import fr.vetbrain.vetnutri_mp.Repository.ReferenceEvRepositoryInterface
import fr.vetbrain.vetnutri_mp.Service.FileService
import fr.vetbrain.vetnutri_mp.Service.createJsonShareService
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.dateHeureLisible
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.orUserError
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.Utils.signalerEchecEnregistrement
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Notation d'un examen (quatre étapes : copies, analyse, barème, notes) : import des copies (CSV Moodle, fichiers JSON,
 * remises en ligne), barème et notes, publication en ligne, sauvegarde. Importe aussi les cas reçus pour avis, qui
 * suivent le même chemin que les copies.
 */
class ExamGradingViewModel(
    private val repository: ExamGradingRepository,
    private val exportImportRepository: ExportImportRepository,
    fileService: FileService,
    /** Copies remises en ligne : fiches déjà connues (citées, pas réécrites) et anciennes remises retirées. */
    foodRepository: FoodRepository? = null,
    referenceRepository: ReferenceEvRepositoryInterface? = null,
    private val animalRepository: AnimalRepository? = null
) : ViewModel() {
    private val cache = CacheNotation(fileService)
    private val fichesRecues =
        FichesRecues(exportImportRepository, foodRepository, referenceRepository, animalRepository)

    private val _rule = MutableStateFlow<ExamGradingRuleSet?>(null)
    val rule: StateFlow<ExamGradingRuleSet?> = _rule.asStateFlow()

    private val _grades = MutableStateFlow<List<ExamGrade>>(emptyList())
    val grades: StateFlow<List<ExamGrade>> = _grades.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _isImportingBins = MutableStateFlow(false)
    val isImportingBins: StateFlow<Boolean> = _isImportingBins.asStateFlow()

    private val _importProgress = MutableStateFlow(0.0)
    val importProgress: StateFlow<Double> = _importProgress.asStateFlow()

    private val _importLogs = MutableStateFlow<List<String>>(emptyList())
    val importLogs: StateFlow<List<String>> = _importLogs.asStateFlow()

    private val _lastImportSession = MutableStateFlow<ExamCopyImportSession?>(null)
    val lastImportSession: StateFlow<ExamCopyImportSession?> = _lastImportSession.asStateFlow()

    private val _importSessionHistory = MutableStateFlow<List<ExamCopyImportSession>>(emptyList())
    val importSessionHistory: StateFlow<List<ExamCopyImportSession>> = _importSessionHistory.asStateFlow()

    private val _ruleSnapshotHistory = MutableStateFlow<List<RuleSnapshotEntry>>(emptyList())
    val ruleSnapshotHistory: StateFlow<List<RuleSnapshotEntry>> = _ruleSnapshotHistory.asStateFlow()

    private val _metricDistributions = MutableStateFlow<List<MetricDistribution>>(emptyList())
    val metricDistributions: StateFlow<List<MetricDistribution>> = _metricDistributions.asStateFlow()

    /** Copies que les distributions ne comptent pas, faute de ration proposée. */
    private val _copiesSansProposition = MutableStateFlow(0)
    val copiesSansProposition: StateFlow<Int> = _copiesSansProposition.asStateFlow()

    private val _statistiques = MutableStateFlow<StatistiquesNotes?>(null)
    /** Statistiques des notes et réussite par critère (null sans note). */
    val statistiques: StateFlow<StatistiquesNotes?> = _statistiques.asStateFlow()

    private val _pointsBareme = MutableStateFlow(0.0)
    /** Total des points que le barème peut attribuer (critères actifs et configurés). */
    val pointsDisponibles: StateFlow<Double> = _pointsBareme.asStateFlow()

    // État de l'écran, gardé quand on ouvre une copie puis qu'on revient
    private val _examIdCourant = MutableStateFlow("")
    val examIdCourant: StateFlow<String> = _examIdCourant.asStateFlow()

    private val _exerciseIdCourant = MutableStateFlow("")
    val exerciseIdCourant: StateFlow<String> = _exerciseIdCourant.asStateFlow()

    private val _etape = MutableStateFlow(0)
    /** Étape affichée (0 = copies … 3 = notes). */
    val etape: StateFlow<Int> = _etape.asStateFlow()

    private val _copieOuverte = MutableStateFlow<String?>(null)
    /** Copie dont le détail est déplié à l'étape Notes. */
    val copieOuverte: StateFlow<String?> = _copieOuverte.asStateFlow()

    private val _sauvegardeEnCours = MutableStateFlow(false)
    val sauvegardeEnCours: StateFlow<Boolean> = _sauvegardeEnCours.asStateFlow()

    private val _examenEnLigne = MutableStateFlow<ExamenEnLigneTrouve?>(null)
    val examenEnLigne: StateFlow<ExamenEnLigneTrouve?> = _examenEnLigne.asStateFlow()

    private val _operationEnLigne = MutableStateFlow(false)
    /** Recherche de l'examen en ligne ou envoi des notes en cours. */
    val operationEnLigne: StateFlow<Boolean> = _operationEnLigne.asStateFlow()

    /** Examen dont le barème et les notes sont en mémoire : le recharger effacerait les modifications. */
    private var examCharge: Pair<String, String>? = null

    /** Questions et réponses des copies de l'examen chargé, par animal. */
    private var reponses: Map<String, ReponsesRendues> = emptyMap()

    private fun publierReponses(lues: Map<String, ReponsesRendues>) {
        reponses = lues
        compterLesPoints()
    }

    /** Points que peut rapporter une copie : ceux du barème et de ses questions. */
    private fun compterLesPoints() {
        val deCopies = reponses.values.map { r -> r.questions.sumOf { it.points } }
        val deNotes = _grades.value.map { g -> g.detail.questionResults.sumOf { it.maxPoints } }
        val questions = (deCopies + deNotes).maxOrNull() ?: 0.0
        _pointsBareme.value = (_rule.value?.let(::pointsBareme) ?: 0.0) + questions
    }

    private fun noter(detail: ExamGradeDetail, bareme: ExamGradingRuleSet): Double =
        noteAutomatique(pointsObtenus(detail), bareme, detail.questionResults.sumOf { it.maxPoints })

    private fun publierRegle(rule: ExamGradingRuleSet) {
        _rule.value = rule
        compterLesPoints()
        _statistiques.value = statistiquesNotes(_grades.value, rule)
    }

    private fun publierNotes(grades: List<ExamGrade>) {
        _grades.value = grades
        compterLesPoints()
        _statistiques.value = statistiquesNotes(grades, _rule.value)
    }

    /** Exécute [bloc] tant que [temoin] est levé ; une erreur s'affiche sous la clé [cleErreur] et rend null. */
    private suspend fun <T> suivre(
        temoin: MutableStateFlow<Boolean>,
        cleErreur: String,
        bloc: suspend () -> T
    ): T? {
        temoin.value = true
        return try {
            bloc()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            val message = translate(cleErreur, e.messageLisible())
            AppLog.w(ORIGINE, message)
            _message.value = message
            null
        } finally {
            temoin.value = false
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    fun choisirExamen(examId: String, exerciseId: String) {
        _examIdCourant.value = examId
        _exerciseIdCourant.value = exerciseId
    }

    fun choisirEtape(etape: Int) {
        _etape.value = etape
    }

    fun basculerCopie(studentId: String) {
        _copieOuverte.value = if (_copieOuverte.value == studentId) null else studentId
    }

    /** Vrai si l'examen et l'exercice sont nommés ; sinon l'utilisateur en est averti. */
    private fun idsRenseignes(examId: String, exerciseId: String): Boolean {
        val renseignes = examId.isNotBlank() && exerciseId.isNotBlank()
        if (!renseignes) _message.value = translate("notation.message.idsManquants")
        return renseignes
    }

    /** Charge le barème et les notes de l'examen, sauf s'il est déjà chargé (retour d'une copie). */
    fun chargerExamenSiNouveau(examId: String, exerciseId: String) {
        val cle = examId.trim() to exerciseId.trim()
        if (cle.first.isEmpty() || cle.second.isEmpty() || cle == examCharge) return
        examCharge = cle
        _copieOuverte.value = null
        _metricDistributions.value = emptyList()
        _copiesSansProposition.value = 0
        loadRule(cle.first, cle.second)
        loadGrades(cle.first, cle.second)
    }

    /**
     * Fichier de notation de l'examen courant : barème et ses versions, notes, dernier import et
     * copies (animaux, consultations, aliments et référentiels liés). null en cas d'échec.
     */
    suspend fun dossierNotationJson(animalIds: Set<String>): String? {
        val examId = _examIdCourant.value.trim()
        val exerciseId = _exerciseIdCourant.value.trim()
        if (!idsRenseignes(examId, exerciseId)) return null
        return suivre(_sauvegardeEnCours, "commun.enregistrementImpossible") {
            val copiesJson = if (animalIds.isEmpty()) null else exportImportRepository.exportWithSelection(
                ExportImportRepository.ExportSelectionOptions(
                    includeAnimals = true, includeFoods = false, includeRations = false, includeRecipes = false,
                    includeEquations = false, includeConseils = false, includeLinkedFromAnimals = true,
                    animalIds = animalIds
                )
            )
            encoderDossierNotation(
                DossierNotation(
                    enregistreLeEpochMs = maintenantMs(),
                    examId = examId, exerciseId = exerciseId,
                    bareme = _rule.value, baremesPrecedents = _ruleSnapshotHistory.value,
                    notes = _grades.value, sessionImport = _lastImportSession.value, copiesJson = copiesJson,
                    reponses = reponses
                )
            )
        }
    }

    fun signalerSauvegarde(ok: Boolean) {
        _message.value = translate(if (ok) "notation.message.sauvegardeFaite" else "notation.message.sauvegardeAnnulee")
    }

    /**
     * Reprend une notation sauvegardée : copies importées dans la base, barème et notes
     * enregistrés, versions du barème et dernier import restaurés, examen sélectionné.
     */
    fun restaurerDossier(texte: String, onCopiesImportees: () -> Unit) {
        val dossier = decoderDossierNotation(texte)
        if (dossier == null) {
            _message.value = translate("notation.message.dossierInvalide")
            return
        }
        viewModelScope.launch {
            suivre(_sauvegardeEnCours, "notation.message.restaurationImpossible") {
                dossier.copiesJson?.let { importerCopies(it) }
                dossier.bareme?.let { repository.saveRule(it) }
                if (dossier.notes.isNotEmpty()) repository.saveGrades(dossier.notes)
                dossier.baremesPrecedents.forEach { cache.ecrireVersion(it) }
                dossier.sessionImport?.let { cache.ecrireSession(it) }
                if (dossier.reponses.isNotEmpty())
                    cache.ecrireReponses(dossier.examId, dossier.exerciseId, dossier.reponses)
                // L'examen restauré devient l'examen courant, rechargé depuis la base
                examCharge = null
                choisirExamen(dossier.examId, dossier.exerciseId)
                chargerExamenSiNouveau(dossier.examId, dossier.exerciseId)
                _message.value = translate(
                    "notation.message.dossierRestaure", dossier.examId, dossier.exerciseId,
                    dossier.notes.size.toString(), dateHeureLisible(dossier.enregistreLeEpochMs)
                )
                onCopiesImportees()
            }
        }
    }

    private suspend fun importerCopies(json: String) {
        exportImportRepository.importerSansReecrireLesFiches(json).requireComplete()
    }

    private fun loadRule(examId: String, exerciseId: String) {
        viewModelScope.launch {
            publierRegle(repository.getRule(examId, exerciseId) ?: baremeParDefaut(examId, exerciseId))
            _lastImportSession.value = cache.derniereSession(examId, exerciseId)
            _importSessionHistory.value = cache.sessions(examId, exerciseId)
            _ruleSnapshotHistory.value = cache.versions(examId, exerciseId)
        }
    }

    private fun baremeParDefaut(examId: String, exerciseId: String) =
        ExamGradingRuleSet(examId, exerciseId, label = exerciseId)

    fun updateRule(rule: ExamGradingRuleSet) {
        publierRegle(rule)
    }

    /** Enregistre le barème, et sa version dans l'historique. */
    fun saveRule() {
        val current = _rule.value ?: return
        viewModelScope.launch {
            try {
                repository.saveRule(current)
                val instant = maintenantMs()
                cache.ecrireVersion(RuleSnapshotEntry(instant.toString(), instant, current))
                _ruleSnapshotHistory.value = cache.versions(current.examId, current.exerciseId)
                _message.value = translate("notation.message.regleEnregistree")
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                signalerEchecEnregistrement(e)
            }
        }
    }

    fun selectImportSession(sessionId: String) {
        val session = _importSessionHistory.value.firstOrNull { it.sessionId == sessionId } ?: return
        _lastImportSession.value = session
        _message.value = translate(
            "notation.message.sessionChargee", session.successCount.toString(), session.total.toString()
        )
    }

    fun selectRuleSnapshot(snapshotId: String) {
        val version = _ruleSnapshotHistory.value.firstOrNull { it.snapshotId == snapshotId } ?: return
        publierRegle(version.rule)
        _message.value = translate("notation.message.grilleChargee")
    }

    /** Note la dernière consultation de chaque animal ; les notes manuelles déjà saisies sont conservées. */
    fun computeGrades(
        items: List<CrossConsultationAnalysisViewModel.ConsultationItem>,
        examId: String,
        exerciseId: String
    ) {
        val bareme = _rule.value ?: baremeParDefaut(examId, exerciseId)
        publierRegle(bareme)
        val copies = items.derniereParAnimal()
        // Clé d'enregistrement unique par copie, même sans numéro d'étudiant ou en doublon
        val identifiants = identifiantsCopies(copies.map { it.animalId to it.studentIdentifier })
        val precedentes = _grades.value.associateBy { it.animalId }
        val grades = copies.map { copie ->
            val precedente = precedentes[copie.animalId]
            val dejaCorrigees = precedente?.detail?.questionResults.orEmpty()
            val detail = evaluerCopie(bareme, copie).copy(
                questionResults = reponses[copie.animalId]?.let { corrigerLesReponses(it, dejaCorrigees) } ?: dejaCorrigees
            )
            val autoScore = noter(detail, bareme)
            val manuelle = precedente?.manualScore
            ExamGrade(
                examId = examId,
                exerciseId = exerciseId,
                studentId = identifiants[copie.animalId] ?: copie.animalId,
                animalId = copie.animalId,
                animalName = copie.animalName,
                consultationId = copie.consultationId,
                autoScore = autoScore,
                manualScore = manuelle,
                finalScore = manuelle ?: autoScore,
                detail = detail
            )
        }.sortedBy { it.animalName.lowercase() }
        publierNotes(grades)
        _message.value = translate("notation.message.notesCalculees", grades.size.toString())
    }

    /** Distributions des mesures des copies, pour fixer les seuils du barème. */
    fun runRmdLikeAnalysis(items: List<CrossConsultationAnalysisViewModel.ConsultationItem>) {
        val copies = items.derniereParAnimal()
        _metricDistributions.value = distributions(copies)
        _copiesSansProposition.value = copies.count { it.premiereProposee == null }
        _message.value =
            if (copies.isEmpty()) translate("notation.message.aucuneCopie")
            else translate("notation.message.analyseTerminee", copies.size.toString())
    }

    /** Ajoute [critere] au barème, ou remplace celui de même identifiant ; [nom] : le critère dans le message. */
    private fun appliquerCritere(critere: FlexibleCriterionRule, nom: String) {
        val bareme = _rule.value ?: return
        val autres = bareme.customCriteria.filterNot { it.id == critere.id }
        publierRegle(bareme.copy(customCriteria = autres + critere))
        _message.value = translate("notation.message.critereApplique", nom)
    }

    /** Critère du barème sur une mesure analysée, pour la première ration proposée. */
    fun applyAnalysisMetricAsCriterion(
        metricId: ExamAnalysisMetricId,
        min: Double?,
        max: Double?,
        points: Double = POINTS_CRITERE
    ) = appliquerCritere(
        FlexibleCriterionRule(
            id = "analysis_${metricId.name}", label = metricId.libelle, enabled = true, metric = metricId.critere,
            rationScope = RationScope.FIRST_PROPOSED, min = min, max = max, points = points
        ),
        metricId.libelle
    )

    /** Critère du barème sur l'apport d'un nutriment, par la première ration proposée. */
    fun applyNutrientCriterion(nutrientLabel: String, min: Double?, max: Double?, points: Double = POINTS_CRITERE) {
        val nutriment = nutrientLabel.trim()
        if (nutriment.isEmpty()) return
        val critere = FlexibleCriterionRule(
            id = "analysis_nutrient_${nutriment.lowercase().replace(HORS_IDENTIFIANT, "_")}",
            label = translate("auto.viewmodel.examgradingviewmodel.nutrient_label", nutriment),
            enabled = true,
            metric = FlexibleMetricKind.NUTRIENT_TOTAL,
            rationScope = RationScope.FIRST_PROPOSED,
            nutrientLabel = nutriment,
            min = min,
            max = max,
            points = points
        )
        appliquerCritere(critere, nutriment)
    }

    /** [studentId] est unique par copie (voir [identifiantsCopies]) ; [manualScore] null : note calculée. */
    fun updateManualScore(studentId: String, manualScore: Double?) {
        publierNotes(
            _grades.value.map {
                if (it.studentId != studentId) it
                else it.copy(manualScore = manualScore, finalScore = manualScore ?: it.autoScore)
            }
        )
    }

    /** Points donnés par l'enseignant à une réponse ; null : ceux du calcul. La note de la copie suit. */
    fun noterLaReponse(studentId: String, questionId: String, points: Double?) {
        val bareme = _rule.value ?: return
        publierNotes(
            _grades.value.map { note ->
                if (note.studentId != studentId) return@map note
                val detail = note.detail.copy(questionResults = note.detail.questionResults.map {
                    if (it.id != questionId) it else it.copy(manualPoints = points?.coerceIn(0.0, it.maxPoints))
                })
                val auto = noter(detail, bareme)
                note.copy(detail = detail, autoScore = auto, finalScore = note.manualScore ?: auto)
            }
        )
    }

    fun saveGrades() {
        viewModelScope.launch {
            try {
                repository.saveGrades(_grades.value)
                _message.value = translate("notation.message.notesEnregistrees", _grades.value.size.toString())
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.e(ORIGINE, "Notes non enregistrées : ${e.message}")
                _message.value = translate("commun.enregistrementImpossible", e.messageLisible())
            }
        }
    }

    fun loadGrades(examId: String, exerciseId: String) {
        viewModelScope.launch {
            val notes = repository.getGrades(examId, exerciseId).sortedBy { it.animalName.lowercase() }
            // Ensuite : elles arrivent peut-être du serveur pendant ce temps
            val lues = cache.reponses(examId.trim(), exerciseId.trim())
            // Un autre exercice a été choisi entre-temps (copies réparties par cas)
            val courant = _exerciseIdCourant.value.trim()
            if (courant.isNotEmpty() && !courant.equals(exerciseId.trim(), ignoreCase = true)) return@launch
            publierReponses(lues)
            publierNotes(notes)
        }
    }

    private fun journaliser(message: String) {
        _importLogs.update { (it + message).takeLast(JOURNAL_MAX) }
    }

    /** Importe un lot de copies : témoin, progression et journal remis à zéro, erreur montrée et journalisée. */
    private fun importer(cleErreur: String, bloc: suspend () -> Unit) {
        viewModelScope.launch {
            _importProgress.value = 0.0
            _importLogs.value = emptyList()
            suivre(_isImportingBins, cleErreur, bloc) ?: _message.value?.let { journaliser(it) }
        }
    }

    /**
     * Importe [copies] une à une et garde le résultat dans l'historique, sur le modèle de [session].
     * [importer] reçoit l'entrée d'une copie échouée ([entree]) et la complète ; son erreur n'arrête pas le lot.
     */
    private suspend fun <T> importerUneAUne(
        copies: List<T>,
        session: ExamCopyImportSession,
        entree: (T) -> ExamCopyImportEntry,
        nom: (T) -> String,
        importer: suspend (T, ExamCopyImportEntry) -> ExamCopyImportEntry
    ): ExamCopyImportSession {
        val entrees = copies.mapIndexed { rang, copie ->
            val echec = entree(copie)
            try {
                importer(copie, echec.copy(success = true))
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                journaliser(translate("notation.log.erreurCopie", nom(copie), e.messageLisible()))
                echec.copy(error = e.message ?: translate("general.unknownError"))
            }.also { _importProgress.value = (rang + 1.0) / copies.size }
        }
        val instant = maintenantMs()
        val terminee =
            session.copy(sessionId = instant.toString(), importedAtEpochMs = instant, entries = entrees)
        cache.ecrireSession(terminee)
        _lastImportSession.value = terminee
        _importSessionHistory.value = cache.sessions(terminee.examId, terminee.exerciseId)
        return terminee
    }

    /**
     * Importe les copies dont un export CSV Moodle donne les enregistrements jsonbin. Une copie déjà téléchargée
     * est relue du cache, sauf si [forceRefresh] ; [offlineOnly] : cache seulement.
     */
    fun importFromMoodleCsv(
        csvContent: String,
        examId: String,
        exerciseId: String,
        sourceFileName: String = "moodle.csv",
        forceRefresh: Boolean = false,
        offlineOnly: Boolean = false,
        onCompleted: (() -> Unit)? = null
    ) {
        if (!idsRenseignes(examId, exerciseId)) return
        importer("notation.message.importImpossible") {
            journaliser(translate("notation.log.lecture"))
            val lignes = lireCsvMoodle(csvContent)
            if (lignes.isEmpty()) {
                _message.value = translate("notation.message.aucunBin")
                return@importer
            }
            journaliser(translate("notation.log.copiesTrouvees", lignes.size.toString()))
            val partage = createJsonShareService()
            val dossier = cache.dossierCopies(examId, exerciseId)
            val session = importerUneAUne(
                lignes,
                ExamCopyImportSession(
                    examId = examId, exerciseId = exerciseId, sourceFileName = sourceFileName,
                    importedAtEpochMs = 0, forceRefresh = forceRefresh, offlineOnly = offlineOnly
                ),
                entree = {
                    ExamCopyImportEntry(
                        it.nom, it.prenom, it.email, it.binId, success = false, importedAtEpochMs = maintenantMs()
                    )
                },
                nom = { it.binId }
            ) { ligne, entree ->
                val id = partage.extractBinIdFromUrl(ligne.binId) ?: ligne.binId.trim()
                val enCache = if (forceRefresh) null else cache.lireCopie(dossier, id)
                if (enCache == null && offlineOnly) error(translate("notation.log.absentCache"))
                journaliser(translate(if (enCache != null) "notation.log.cache" else "notation.log.telechargement", id))
                val copie = extraireEnregistrementJsonBin(enCache ?: partage.downloadJson(id).getOrThrow())
                if (enCache == null) cache.ecrireCopie(dossier, id, copie)
                importerCopies(copie)
                entree.copy(binId = id, fromCache = enCache != null)
            }
            val bilan = translate(
                "notation.message.importTermine", session.successCount.toString(), session.errorCount.toString()
            )
            _message.value = bilan
            journaliser(bilan)
            onCompleted?.invoke()
        }
    }

    /**
     * Importe un lot de fichiers JSON (une copie, ou plusieurs animaux, par fichier ; enveloppe
     * jsonbin acceptée). Avec [rattacher], les copies sans identifiant d'examen sont rattachées à
     * l'examen courant. Le lot est enregistré comme une session d'import (comme le CSV Moodle).
     */
    fun importerLotJson(
        fichiers: List<FichierJson>,
        examId: String,
        exerciseId: String,
        rattacher: Boolean,
        onCompleted: (() -> Unit)? = null
    ) {
        if (!idsRenseignes(examId, exerciseId) || fichiers.isEmpty()) return
        importer("notation.message.importImpossible") {
            journaliser(translate("notation.log.lotJson", fichiers.size.toString()))
            var rattaches = 0
            var autreExamen = 0
            val session = importerUneAUne(
                fichiers,
                ExamCopyImportSession(
                    examId = examId, exerciseId = exerciseId, importedAtEpochMs = 0,
                    sourceFileName = translate("notation.lotJsonSource", fichiers.size.toString())
                ),
                entree = {
                    ExamCopyImportEntry(
                        nom = it.nom.substringBeforeLast('.'), binId = it.nom,
                        success = false, importedAtEpochMs = maintenantMs()
                    )
                },
                nom = { it.nom }
            ) { fichier, entree ->
                val copie = preparerCopieJson(fichier, examId, exerciseId, rattacher)
                importerCopies(copie.json ?: error(copie.erreur.orEmpty()))
                rattaches += copie.rattaches
                autreExamen += copie.autreExamen
                journaliser(translate("notation.log.fichierImporte", fichier.nom, copie.animaux.toString()))
                entree
            }
            val bilan = translate(
                "notation.message.lotJsonTermine",
                session.successCount.toString(), session.errorCount.toString(), rattaches.toString()
            )
            _message.value =
                if (autreExamen == 0) bilan
                else "$bilan ${translate("notation.message.lotJsonAutreExamen", autreExamen.toString())}"
            onCompleted?.invoke()
        }
    }

    /**
     * Examen en ligne de l'école qui porte les identifiants de l'examen courant. [dansEspaceOuvert] :
     * l'école est l'espace ouvert (version web) ou associé (application) ; sinon les copies, avec
     * l'identité des étudiants, ne sont ni chargées ni notées ici (elles iraient dans un autre espace).
     */
    data class ExamenEnLigneTrouve(
        val ecoleId: String,
        val ecoleNom: String,
        val examen: ExamenEnLigne,
        val dansEspaceOuvert: Boolean = true
    )

    /**
     * Cherche, dans les écoles dont le compte est enseignant (vétérinaire ou responsable), l'examen
     * en ligne qui porte les identifiants [examId] / [exerciseId] (casse ignorée). L'école de
     * l'espace ouvert ([espaceOuvertId] : espace de la page web ou associé à l'application) passe
     * d'abord ; un examen trouvé dans une autre école est signalé ([ExamenEnLigneTrouve.dansEspaceOuvert]
     * faux) sans permettre d'en charger les copies ici.
     */
    fun chercherExamenEnLigne(
        service: ServiceExamens,
        examId: String,
        exerciseId: String,
        espaceOuvertId: String?
    ) {
        val codeExamen = examId.trim()
        val codeExercice = exerciseId.trim()
        if (codeExamen.isEmpty() || codeExercice.isEmpty()) {
            _examenEnLigne.value = null
            return
        }
        viewModelScope.launch {
            _examenEnLigne.value = suivre(_operationEnLigne, "notation.enLigne.erreur") {
                service.ecolesEnseignant()
                    .filter { it.role in ROLES_ENSEIGNANT }
                    .sortedByDescending { it.id == espaceOuvertId }
                    .firstNotNullOfOrNull { ecole ->
                        val examens = service.examens(ecole.id).filter { it.examCode.trim().equals(codeExamen, true) }
                        // Un des cas d'un examen qui en a plusieurs : son exercice porte leur numéro
                        (examens.firstOrNull { it.exerciseCode.trim().equals(codeExercice, true) }
                            ?: examens.firstOrNull { estUnCasDe(codeExercice, it.exerciseCode.trim()) })
                            ?.let { ExamenEnLigneTrouve(ecole.id, ecole.name, it, ecole.id == espaceOuvertId) }
                    }
            }
            val trouve = _examenEnLigne.value?.takeIf { it.dansEspaceOuvert && it.examen.submissions > 0 } ?: return@launch
            suivre(_operationEnLigne, "notation.enLigne.erreur") { retrouverLesReponses(service, trouve, codeExamen, codeExercice) }
        }
    }

    /**
     * Relit les réponses des copies déjà dans la base, si cet appareil ne les a pas : copies chargées sur un autre, ou
     * version web rouverte. Sans elles, les questions manqueraient à la note.
     */
    private suspend fun retrouverLesReponses(
        service: ServiceExamens, trouve: ExamenEnLigneTrouve, examId: String, exerciseId: String
    ) {
        if (cache.reponses(examId, exerciseId).isNotEmpty()) return
        val animaux = animalRepository?.getAllAnimals().orEmpty()
            .associateBy({ remiseDeLAnimal(it.uuid) to tentativeDeLAnimal(it.uuid) }, { it.uuid })
        service.reponsesRemises(trouve.ecoleId, trouve.examen.id)
            .groupBy { exerciceDuCas(exerciceDeLExamen(trouve, exerciseId), it.caseNumber) }
            .forEach { (exercice, copies) ->
                val lues = copies.mapNotNull { c ->
                    val reponses = c.answers ?: return@mapNotNull null
                    animaux[c.id to c.attempt]?.let { it to reponses }
                }.toMap()
                if (lues.isEmpty()) return@forEach
                cache.ecrireReponses(examId, exercice, lues)
                if (exercice.equals(_exerciseIdCourant.value.trim(), ignoreCase = true)) publierReponses(lues)
            }
    }

    /** Exercice de l'examen, sans le numéro de cas que porte peut-être [exerciseId]. */
    private fun exerciceDeLExamen(trouve: ExamenEnLigneTrouve, exerciseId: String): String {
        val codeDuServeur = trouve.examen.exerciseCode.trim()
        return if (estUnCasDe(exerciseId, codeDuServeur)) codeDuServeur else exerciseId
    }

    /** L'examen en ligne trouvé, si son école est l'espace ouvert ; sinon l'utilisateur en est averti. */
    private fun examenDeLEspaceOuvert(): ExamenEnLigneTrouve? {
        val trouve = _examenEnLigne.value.orUserError(translate("erreur.raison.examenSansCorrespondance"))
            ?: return null
        if (trouve.dansEspaceOuvert) return trouve
        _message.value = translate("notation.enLigne.autreEspace", trouve.ecoleNom)
        return null
    }

    /**
     * Charge les copies remises de l'examen en ligne dans la base (comme le lot JSON) : chaque copie
     * est rattachée à l'examen sous des identifiants propres à sa remise ([preparerCopieRemise]) ;
     * une copie déjà chargée n'est pas réécrite, celle d'une remise précédente est retirée. Si l'examen a
     * plusieurs cas, chacun devient un exercice ([exerciceDuCas]), avec son barème ; le premier est choisi.
     */
    fun chargerCopiesEnLigne(service: ServiceExamens, onCompleted: (() -> Unit)? = null) {
        val trouve = examenDeLEspaceOuvert() ?: return
        val examId = _examIdCourant.value.trim()
        val exerciseId = _exerciseIdCourant.value.trim()
        if (!idsRenseignes(examId, exerciseId)) return
        importer("notation.enLigne.erreur") {
            val copies = service.copiesRemises(trouve.ecoleId, trouve.examen.id, avecCopies = true)
            journaliser(translate("notation.enLigne.copiesRecues", copies.size.toString()))
            val animauxParId = animalRepository?.getAllAnimals().orEmpty().associateBy { it.uuid }
            val animauxParRemise = animauxParId.values.groupBy { remiseDeLAnimal(it.uuid) }
            var dejaChargees = 0
            val exercice = exerciceDeLExamen(trouve, exerciseId)
            val reponsesParExercice = mutableMapOf<String, MutableMap<String, ReponsesRendues>>()
            val session = importerUneAUne(
                copies,
                ExamCopyImportSession(
                    examId = examId, exerciseId = exerciseId, importedAtEpochMs = 0,
                    sourceFileName = translate("notation.enLigne.source", trouve.ecoleNom)
                ),
                entree = {
                    ExamCopyImportEntry(
                        nom = it.displayName.orEmpty(), email = it.email.orEmpty(), binId = it.id,
                        success = false, importedAtEpochMs = maintenantMs()
                    )
                },
                nom = { identifiantEtudiant(it) }
            ) { copie, entree ->
                val (alimentsConnus, referencesConnues) = fichesRecues.dejaConnues(copie.copy)
                val exerciceDeLaCopie = exerciceDuCas(exercice, copie.caseNumber)
                val prete = preparerCopieRemise(copie, examId, exerciceDeLaCopie, alimentsConnus, referencesConnues)
                prete.erreur?.let { error(it) }
                if (prete.animalId in animauxParId) dejaChargees++
                else {
                    fichesRecues.importer(prete)
                    // Remise précédente du même étudiant : retirée une fois la nouvelle importée
                    animauxParRemise[copie.id].orEmpty().forEach { animalRepository?.deleteAnimal(it) }
                }
                val reponsesDeLExercice = reponsesParExercice.getOrPut(exerciceDeLaCopie) { mutableMapOf() }
                if (copie.answers != null && prete.animalId != null)
                    reponsesDeLExercice[prete.animalId] = copie.answers
                journaliser(
                    translate("notation.enLigne.copieChargee", identifiantEtudiant(copie), copie.attempt.toString())
                )
                entree
            }
            _message.value = translate(
                "notation.enLigne.chargementTermine",
                session.successCount.toString(), session.errorCount.toString(), dejaChargees.toString()
            )
            reponsesParExercice.forEach { (ex, lues) -> cache.ecrireReponses(examId, ex, lues) }
            reponsesParExercice[exerciseId]?.let(::publierReponses)
            val exercices = reponsesParExercice.keys.sortedBy { it.substringAfterLast('-').toIntOrNull() ?: 0 }
            if (exercices.isNotEmpty() && exerciseId !in exercices) {
                choisirExamen(examId, exercices.first())
                _message.value = _message.value + " " + translate("notation.enLigne.parCas", exercices.joinToString(", "))
            }
            onCompleted?.invoke()
        }
    }

    /**
     * Envoie les notes des copies remises en ligne puis les publie ([publier]) ; ou les dépublie.
     * Chaque note porte la remise notée : une note d'une remise précédente (l'étudiant a rendu une
     * nouvelle copie depuis le chargement) est signalée au retour. La publication attend la
     * clôture de l'examen (refusée par le serveur avant). [libelle] nomme un critère du barème
     * (détail montré à l'étudiant).
     */
    fun publierNotesEnLigne(service: ServiceExamens, publier: Boolean, libelle: (CritereBareme) -> String) {
        val trouve = examenDeLEspaceOuvert() ?: return
        viewModelScope.launch {
            suivre(_operationEnLigne, "notation.enLigne.erreur") {
                val examen =
                    if (publier) envoyerNotes(service, trouve, libelle)
                    else service.publierNotes(trouve.ecoleId, trouve.examen.id, false).also {
                        _message.value = translate("notation.enLigne.notesDepubliees")
                    }
                examen?.let { _examenEnLigne.value = trouve.copy(examen = it) }
            }
        }
    }

    /** Enregistre les notes en ligne et, l'examen clos, les publie ; rend l'examen à jour, null sans note à envoyer. */
    private suspend fun envoyerNotes(
        service: ServiceExamens,
        trouve: ExamenEnLigneTrouve,
        libelle: (CritereBareme) -> String
    ): ExamenEnLigne? {
        val notes = notesAPublier(_grades.value, _rule.value, libelle)
        if (notes.isEmpty()) {
            _message.value = translate("notation.enLigne.aucuneNote")
            return null
        }
        val enregistrees = service.enregistrerNotes(trouve.ecoleId, trouve.examen.id, notes)
        // Remises encore acceptées : la publication attend la clôture
        val ouvert = enregistrees.exam.open
        val examen =
            if (ouvert) enregistrees.exam else service.publierNotes(trouve.ecoleId, trouve.examen.id, true)
        val bilan =
            if (ouvert) translate("notation.enLigne.notesEnregistreesExamenOuvert", enregistrees.saved.toString())
            else translate("notation.enLigne.notesPubliees", notes.size.toString())
        // Autre cas de l'examen, ou copies chargées avant les dernières remises
        val sansNote = examen.submissions - examen.results
        _message.value = listOfNotNull(
            bilan,
            enregistrees.outdated.takeIf { it > 0 }?.let { translate("notation.enLigne.notesPerimees", it.toString()) },
            sansNote.takeIf { it > 0 }?.let { translate("notation.enLigne.copiesSansNote", it.toString()) }
        ).joinToString(" ")
        return examen
    }

    /**
     * Importe un cas reçu pour avis ([fr.vetbrain.vetnutri_mp.Data.preparerCasRecu]) : même import
     * sûr qu'une copie d'examen (aucune fiche du compte réécrite), sans rattachement à un examen.
     * [lecture] faux : « Dupliquer dans ma base », fiche ordinaire gardée. [lecture] vrai : fiche
     * de lecture, à ouvrir en lecture seule dans la fiche animal ; elle se retire par
     * [retirerFichesDeLecture]. [onFini] reçoit l'identifiant de l'animal créé (ou déjà présent), ou l'erreur.
     */
    fun importerCasRecu(
        casId: String,
        contenu: String,
        lecture: Boolean = false,
        /** Titre du cas : nom du duplicata d'un animal anonymisé. */
        titre: String? = null,
        /** Compte et espace qui importent ([fr.vetbrain.vetnutri_mp.Data.numeroDansLeCas]). */
        lecteur: String? = null,
        /** Duplicata déplacé d'un autre espace : s'il est déjà là, c'est un échec (rien à retirer au départ). */
        deplacement: Boolean = false,
        onFini: (animalId: String?, erreur: String?) -> Unit
    ) {
        viewModelScope.launch {
            try {
                onFini(fichesRecues.importerCas(casId, contenu, lecture, titre, lecteur, deplacement), null)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.w(ORIGINE, "Cas non importé : ${e.message}")
                onFini(null, e.message ?: translate("cas.erreur"))
            }
        }
    }

    /**
     * Exporte la fiche [animalId] telle qu'elle est dans la base, avec la version lue (version web) :
     * départ du déplacement d'un duplicata vers un autre espace. [onFini] : fiche lue et export, ou erreur.
     */
    fun exporterFiche(
        animalId: String,
        exporter: suspend (AnimalEv) -> String,
        onFini: (animal: AnimalEv?, export: String?, erreur: String?) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val animal = animalRepository?.getAnimalById(animalId)
                if (animal == null) onFini(null, null, translate("cas.illisible"))
                else onFini(animal, exporter(animal), null)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.w(ORIGINE, "Fiche non exportée : ${e.message}")
                onFini(null, null, e.message ?: translate("cas.erreur"))
            }
        }
    }

    /**
     * Retire des fiches de lecture restées dans la base ([fr.vetbrain.vetnutri_mp.Data.fichesDeLectureRestees]),
     * sauf celle d'un cas ouvert en ce moment ; [onFini] : liste à relire.
     */
    fun retirerAnimaux(animalIds: List<String>, onFini: () -> Unit = {}) {
        viewModelScope.launch {
            val retires = lireOuNull(ORIGINE, "Fiche de lecture restée non retirée") {
                fichesRecues.retirerAnimaux(animalIds)
            }
            if (retires == true) onFini()
        }
    }

    /** Retire les fiches de lecture des cas ouverts (fiche animal quittée) ; [onFini] : liste à relire. */
    fun retirerFichesDeLecture(onFini: () -> Unit = {}) {
        viewModelScope.launch {
            lireOuNull(ORIGINE, "Fiche de lecture non retirée") { fichesRecues.retirerFichesDeLecture() }
            onFini()
        }
    }

    companion object {
        /** Rôles d'enseignant dans une école (copies, notes, publication). */
        val ROLES_ENSEIGNANT = setOf("responsable", "veterinaire")

        private const val ORIGINE = "ExamGradingViewModel"
        private const val POINTS_CRITERE = 0.6
        private const val JOURNAL_MAX = 300
        private val HORS_IDENTIFIANT = Regex("[^a-z0-9]+")

    }
}
