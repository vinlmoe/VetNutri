package fr.vetbrain.vetnutri_mp

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.AccesPublics.CodeDeTdRecu
import fr.vetbrain.vetnutri_mp.Components.ActionsCompteEnLigne
import fr.vetbrain.vetnutri_mp.Components.ActiviteUtilisateur
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.ReceptionReguliere
import fr.vetbrain.vetnutri_mp.Components.UserErrorDialog
import fr.vetbrain.vetnutri_mp.Compte.PagesLegales
import fr.vetbrain.vetnutri_mp.Data.ExamSession
import fr.vetbrain.vetnutri_mp.Export.IdentiteDocuments
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Navigation.AppNavController
import fr.vetbrain.vetnutri_mp.Navigation.AppNavHost
import fr.vetbrain.vetnutri_mp.Navigation.AppNavModels
import fr.vetbrain.vetnutri_mp.Navigation.AvecRetourSysteme
import fr.vetbrain.vetnutri_mp.Navigation.ResultatsImports
import fr.vetbrain.vetnutri_mp.Navigation.Screen
import fr.vetbrain.vetnutri_mp.Service.BackupService
import fr.vetbrain.vetnutri_mp.Service.MemoireDeSauvegarde
import fr.vetbrain.vetnutri_mp.Service.ajouterMotsClesParDefaut
import fr.vetbrain.vetnutri_mp.Service.ajouterReferenceParDefaut
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Theme.EchelleInterface
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.DatabaseChangeNotifier
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.View.BandeauAnnonces
import fr.vetbrain.vetnutri_mp.View.BandeauConflits
import fr.vetbrain.vetnutri_mp.View.ONGLET_CONSEILS
import fr.vetbrain.vetnutri_mp.View.ONGLET_MES_TD
import fr.vetbrain.vetnutri_mp.View.RechercheVersion
import fr.vetbrain.vetnutri_mp.View.StartupBackupDialog
import fr.vetbrain.vetnutri_mp.View.StartupScreen
import fr.vetbrain.vetnutri_mp.View.UpdateDialog
import fr.vetbrain.vetnutri_mp.ViewModel.AccesPublicsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalListViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.BackupRestoreViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.BiblioRefViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.BulkAddBiblioToFoodsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.BulkReferenceEditorViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CasViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ConseilsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CreateAnimalViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EquationViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ExamGradingViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.FoodEditViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.FoodListViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ImportViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.MesTdViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.MultiRationViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.NewReferenceEvViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.PrevisionPoidsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ReferenceEvViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.StartupViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

private const val TAG = "AppPrincipale"

/** Le contrôle relit toute la base : il attend que l'application soit affichée. */
private val ATTENTE_CONTROLE_INTEGRITE = 10.seconds

/**
 * Ce qui distingue les plateformes autour de l'application commune.
 *
 * @property enLigne version web : données de l'espace en ligne, pas d'écran de démarrage (import du catalogue embarqué,
 *   sauvegardes, migration), pas de données par défaut écrites dans l'espace.
 * @property verifierIntegrite contrôle de la base locale au démarrage (applications installées).
 * @property compteEnLigne section « Compte » de Paramètres dans la version web (espace, déconnexion).
 * @property actionsCompte version web : compte, espace et déconnexion du bouton de compte de la page principale.
 * @property site version web : adresse de la page (liens des cas et des boîtes de dépôt), au lieu du site par défaut.
 * @property temoinChangementsBase applications installées : compteur des écritures de la base (null s'il n'est pas
 *   fiable) ; la sauvegarde automatique ne repasse que s'il a bougé ([BackupService.temoinDeChangement]).
 * @property memoireDeSauvegarde applications installées : ce que la dernière sauvegarde automatique contient déjà, pour
 *   ne pas la refaire au lancement si rien n'a changé.
 */
data class OptionsApplication(
    val enLigne: Boolean = false,
    val verifierIntegrite: (suspend () -> Boolean)? = null,
    val compteEnLigne: (@Composable () -> Unit)? = null,
    val actionsCompte: ActionsCompteEnLigne? = null,
    val site: String? = null,
    val temoinChangementsBase: (suspend () -> Long?)? = null,
    val memoireDeSauvegarde: MemoireDeSauvegarde? = null
)

/** Version web : les écrans masquent ce qui n'a pas de sens en ligne (fichiers locaux, base embarquée). */
val LocalModeEnLigne = staticCompositionLocalOf { false }

/** Section « Compte » de Paramètres de la version web (null dans les applications installées). */
val LocalCompteEnLigne = staticCompositionLocalOf<(@Composable () -> Unit)?> { null }

/** Version web : actions du bouton de compte de la page principale (null dans les applications installées). */
val LocalActionsCompteEnLigne = staticCompositionLocalOf<ActionsCompteEnLigne?> { null }

/**
 * Application commune (navigation, ViewModels, écrans) sur un [AppContainer] : base Room dans les applications
 * installées (`App`, localMain), espace en ligne dans la version web (`AppWeb`).
 */
@Composable
fun AppPrincipale(appContainer: AppContainer, options: OptionsApplication = OptionsApplication()) {
    LaunchedEffect(Unit) { LocalizationManager.loadLocale() }
    val synchronisation = appContainer.synchronisation
    val startupService = appContainer.startupService
    val nav = remember { AppNavController() }
    val activite = remember { ActiviteUtilisateur() }

    var examSession by remember { mutableStateOf<ExamSession?>(null) }
    var backupService by remember { mutableStateOf<BackupService?>(null) }
    var showStartupBackupDialog by remember { mutableStateOf(false) }
    var showStartupScreen by remember { mutableStateOf(!options.enLigne) }

    val models = rememberAppNavModels(appContainer, nav, backupService, options.site)
    val startupViewModel = remember {
        StartupViewModel(
            foodRepository = appContainer.foodRepository,
            animalRepository = appContainer.animalRepository,
            referenceRepository = appContainer.referenceRepository,
            conseilRepository = appContainer.conseilRepository,
            synchronisation = synchronisation
        )
    }

    // Applications installées : en ligne, rien n'est écrit dans l'espace sans action de l'utilisateur, et il n'y a ni
    // sauvegarde ni base locale
    if (!options.enLigne) {
        LaunchedEffect(appContainer) { ajouterMotsClesParDefaut(appContainer.consultationRepository) }
        LaunchedEffect(appContainer) { ajouterReferenceParDefaut(appContainer.biblioRefRepository) }
        LaunchedEffect(Unit) {
            startupService.backupService.temoinDeChangement = options.temoinChangementsBase
            startupService.backupService.memoire = options.memoireDeSauvegarde
            startupService.initialize()
            backupService = startupService.backupService
        }
    }
    LaunchedEffect(Unit) {
        if (options.verifierIntegrite == null) return@LaunchedEffect
        delay(ATTENTE_CONTROLE_INTEGRITE)
        if (!options.verifierIntegrite.invoke()) DatabaseChangeNotifier.notifyChange(
            DatabaseChangeNotifier.ChangeType.DATABASE_CORRUPTION_DETECTED,
            "PRAGMA integrity_check a échoué au démarrage"
        )
    }
    val rechercheVersion = remember { RechercheVersion() }
    if (!options.enLigne) LaunchedEffect(Unit) { rechercheVersion.lancer() }
    LaunchedEffect(Unit) { EchelleInterface.charger() }
    LaunchedEffect(examSession) {
        models.animalListViewModel.setExamSession(examSession)
        if (examSession != null && nav.selectedCalculationTab == ONGLET_CONSEILS) nav.selectedCalculationTab = 0
    }
    // Chaque retour à une liste la relit
    LaunchedEffect(nav.screen) {
        when (nav.screen) {
            Screen.List -> models.animalListViewModel.loadAnimals()
            Screen.FoodList -> models.foodListViewModel.loadFoods()
            else -> {}
        }
    }
    RelireApresReception(synchronisation, appContainer, nav, models)

    // Version web : arrivée dans l'espace des cas reçus pour y ouvrir un cas (passage demandé à l'ouverture)
    val arriveeCas = options.actionsCompte?.arriveeCas
    LaunchedEffect(arriveeCas) {
        if (arriveeCas != null) {
            models.casViewModel.demanderOuverture(arriveeCas)
            options.actionsCompte.onArriveePrise()
            nav.navigate(Screen.CasEnvoyes)
        }
    }

    // Version web : « Copier dans mon espace » de la page d'un TD
    LaunchedEffect(Unit) {
        if (CodeDeTdRecu.present) {
            models.casViewModel.choisirOnglet(ONGLET_MES_TD)
            nav.navigate(Screen.CasEnvoyes)
        }
    }

    // Démarrée une fois la base prête (écran de démarrage passé), arrêtée à la fermeture. Sans compte, demarrer() ne
    // fait que relire l'état local
    LaunchedEffect(synchronisation, showStartupScreen) {
        if (!showStartupScreen) lireOuNull(TAG, "Synchronisation non démarrée") { synchronisation.demarrer() }
    }
    DisposableEffect(synchronisation) { onDispose { synchronisation.arreter() } }
    if (!showStartupScreen) ReceptionReguliere(synchronisation, activite, ficheOuverte = nav.screen == Screen.Detail)
    IdentiteDesDocuments(synchronisation)

    CompositionLocalProvider(
        LocalSynchronisation provides synchronisation,
        LocalModeEnLigne provides options.enLigne,
        LocalCompteEnLigne provides options.compteEnLigne,
        LocalActionsCompteEnLigne provides options.actionsCompte
    ) {
        VetNutriTheme {
            Box(Modifier.fillMaxSize().then(activite.modifier).imePadding()) {
                if (showStartupScreen) StartupScreen(
                    startupViewModel = startupViewModel,
                    settingsViewModel = models.settingsViewModel,
                    rechercheVersion = rechercheVersion,
                    onDatabaseReady = { showStartupScreen = false },
                    onShowBackupDialog = { showStartupBackupDialog = true },
                    onStartExam = { session -> examSession = session },
                    findRecoveryBackup = startupService.backupService::findLatestBackupWithAnimals,
                    restoreRecoveryBackup = startupService.backupService::restoreBackup
                ) else Column(Modifier.fillMaxSize()) {
                    BandeauAnnonces(synchronisation, activite)
                    BandeauConflits(synchronisation)
                    AvecRetourSysteme(nav) { AppNavHost(nav, models, examSession) }
                }

                // Erreurs signalées par UserErrors (donnée manquante au moment d'agir)
                UserErrorDialog()
                LocalOutilDocuments.current?.Fenetre()
                ResultatsImports(models.animalListViewModel, models.settingsViewModel)
                // Jamais pendant un examen
                if (examSession == null) rechercheVersion.nouvelleVersion?.let {
                    UpdateDialog(it, onDismiss = rechercheVersion::fermer)
                }
                val sauvegardes = models.backupRestoreViewModel
                if (showStartupBackupDialog && sauvegardes != null) StartupBackupDialog(
                    viewModel = sauvegardes,
                    onDismiss = { showStartupBackupDialog = false },
                    onRestore = sauvegardes::restoreBackup
                )
            }
        }
    }
}

/** Données arrivées d'un autre poste : ce qui est affiché est relu. */
@Composable
private fun RelireApresReception(
    synchronisation: SynchronisationService,
    appContainer: AppContainer,
    nav: AppNavController,
    models: AppNavModels
) = LaunchedEffect(synchronisation) {
    val initiale = synchronisation.receptions.value.numero
    synchronisation.receptions.collect { reception ->
        // Première composition : l'écran vient d'être chargé
        if (reception.numero == initiale) return@collect
        // Un aliment créé sur un autre poste doit pouvoir être ajouté à une ration
        if (reception.catalogue) appContainer.foodRepository.forceRefresh()
        when (nav.screen) {
            Screen.List -> models.animalListViewModel.loadAnimals()
            Screen.FoodList -> if (reception.catalogue) models.foodListViewModel.loadFoods()
            Screen.CalculationTabs -> if (reception.catalogue) {
                models.equationViewModel.loadEquations()
                models.biblioRefViewModel.refreshBiblioRefs()
                models.referenceEvViewModel.loadAllReferences()
            }
            else -> {}
        }
        models.animalDetailViewModel.actualiserApresReception()
    }
}

/** Logo et coordonnées de l'espace ouvert pour l'en-tête des documents, relus à chaque changement d'espace. */
@Composable
private fun IdentiteDesDocuments(synchronisation: SynchronisationService) {
    val espaceId = synchronisation.etat.collectAsState().value.espace?.id
    LaunchedEffect(synchronisation, espaceId) {
        IdentiteDocuments.courante = null
        if (espaceId != null) IdentiteDocuments.courante = lireOuNull(TAG, "Coordonnées de l'espace non lues") {
            synchronisation.identiteEspaces()?.identite(espaceId)?.pourDocuments()
        }
    }
}

/**
 * ViewModels des écrans, détruits quand l'application quitte la composition. [site] : adresse de la page dans la
 * version web ; ailleurs, celle du serveur.
 */
@Composable
private fun rememberAppNavModels(
    depots: AppContainer,
    nav: AppNavController,
    backupService: BackupService?,
    site: String?
): AppNavModels {
    val synchronisation = depots.synchronisation
    val adresseDuSite = {
        PagesLegales.site(site?.takeIf { it.isNotBlank() } ?: synchronisation.etat.value.adresseServeur)
    }
    val animaux = rememberViewModel {
        AnimalListViewModel(
            animalRepository = depots.animalRepository,
            foodRepository = depots.foodRepository,
            recipeRepository = depots.recipeRepository,
            referenceEvRepository = depots.referenceRepository,
            equationRepository = depots.equationRepository,
            biblioRefRepository = depots.biblioRefRepository,
            consultationRepository = depots.consultationRepository,
            conseilRepository = depots.conseilRepository
        )
    }
    val reprise = rememberCoroutineScope()
    return AppNavModels(
        animalListViewModel = animaux,
        animalDetailViewModel = rememberViewModel {
            AnimalDetailViewModel(
                depots.consultationRepository,
                depots.animalRepository,
                depots.referenceRepository,
                depots.preferencesRepository,
                depots.foodRepository,
                depots.equationRepository,
                depots.recipeRepository,
                depots.conseilRepository
            )
        },
        createAnimalViewModel = rememberViewModel { CreateAnimalViewModel(depots.animalRepository) },
        settingsViewModel = rememberViewModel {
            SettingsViewModel(
                animalRepository = depots.animalRepository,
                foodRepository = depots.foodRepository,
                recipeRepository = depots.recipeRepository,
                referenceEvRepository = depots.referenceRepository,
                equationRepository = depots.equationRepository,
                biblioRefRepository = depots.biblioRefRepository,
                consultationRepository = depots.consultationRepository,
                conseilRepository = depots.conseilRepository,
                preferencesRepository = depots.preferencesRepository,
                synchronisation = synchronisation
            )
        },
        foodListViewModel = rememberViewModel { FoodListViewModel(depots.foodRepository) },
        foodEditViewModel = rememberViewModel(nav.ouvertureAliment) {
            FoodEditViewModel(depots.foodRepository, nav.selectedFoodUuid, depots.biblioRefRepository)
        },
        biblioRefViewModel = rememberViewModel { BiblioRefViewModel(depots.biblioRefRepository) },
        referenceEvViewModel = rememberViewModel { ReferenceEvViewModel(depots.referenceRepository) },
        creerEditeurDeReferentiel = {
            NewReferenceEvViewModel(depots.referenceRepository, depots.equationRepository, depots.biblioRefRepository)
        },
        equationViewModel = rememberViewModel {
            EquationViewModel(
                equationRepository = depots.equationRepository,
                biblioRepository = depots.biblioRefRepository,
                referenceRepository = depots.referenceRepository
            )
        },
        conseilsViewModel = rememberViewModel { ConseilsViewModel(depots.conseilRepository) },
        importViewModel = rememberViewModel {
            ImportViewModel(
                animalListViewModel = animaux,
                referenceRepository = depots.referenceRepository,
                equationRepository = depots.equationRepository,
                biblioRefRepository = depots.biblioRefRepository
            )
        },
        examGradingViewModel = rememberViewModel {
            ExamGradingViewModel(
                repository = depots.examGradingRepository,
                exportImportRepository = depots.exportImportRepository,
                fileService = depots.fileService,
                foodRepository = depots.foodRepository,
                referenceRepository = depots.referenceRepository,
                animalRepository = depots.animalRepository
            )
        },
        crossAnalysisViewModel = rememberViewModel {
            CrossConsultationAnalysisViewModel(
                animalRepository = depots.animalRepository,
                consultationRepository = depots.consultationRepository,
                referenceEvRepository = depots.referenceRepository,
                equations = depots.equationRepository
            )
        },
        bulkReferenceEditorViewModel = rememberViewModel { BulkReferenceEditorViewModel(depots.referenceRepository) },
        backupRestoreViewModel = backupService?.let { rememberViewModel(it) { BackupRestoreViewModel(it) } },
        legacyMigrationViewModel = remember(reprise) { LegacyMigrationViewModel(scope = reprise) },
        bulkAddBiblioToFoodsViewModel = rememberViewModel {
            BulkAddBiblioToFoodsViewModel(
                foodRepository = depots.foodRepository,
                biblioRefRepository = depots.biblioRefRepository
            )
        },
        multiRationViewModel = rememberViewModel {
            MultiRationViewModel(
                foodRepository = depots.foodRepository,
                referenceEvRepository = depots.referenceRepository,
                equations = depots.equationRepository,
                explorationRepository = depots.multiRationExplorationRepository,
                preferencesRepository = depots.preferencesRepository
            )
        },
        fabricationAlimentViewModel = rememberViewModel {
            FabricationAlimentViewModel(
                foodRepository = depots.foodRepository,
                referenceEvRepository = depots.referenceRepository,
                equations = depots.equationRepository,
                explorationRepository = depots.multiRationExplorationRepository,
                biblioRefRepository = depots.biblioRefRepository
            )
        },
        previsionPoidsViewModel = rememberViewModel {
            PrevisionPoidsViewModel(
                lireReference = { id -> depots.referenceRepository.getReferenceEvById(id) },
                equations = depots.equationRepository,
                depot = depots.previsionPoidsRepository
            )
        },
        casViewModel = rememberViewModel(synchronisation) {
            CasViewModel(
                { synchronisation.cas() },
                adresseDuSite,
                auteurs = { animalId -> synchronisation.auteurs()?.auteursConsultations(animalId).orEmpty() }
            )
        },
        accesPublicsViewModel = rememberViewModel(synchronisation) {
            AccesPublicsViewModel({ synchronisation.accesPublics() }, adresseDuSite)
        },
        mesTdViewModel = rememberViewModel(synchronisation) { MesTdViewModel({ synchronisation.accesPublics() }) }
    )
}
