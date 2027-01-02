package fr.vetbrain.vetnutri_mp.Navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.TopBar
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Data.ExamSession
import fr.vetbrain.vetnutri_mp.Data.RoleExploration
import fr.vetbrain.vetnutri_mp.Data.ficheDeTdCopiee
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.View.AdministrationSiteView
import fr.vetbrain.vetnutri_mp.View.AnimalDetailView
import fr.vetbrain.vetnutri_mp.View.BackupRestoreView
import fr.vetbrain.vetnutri_mp.View.BulkAddBiblioToFoodsView
import fr.vetbrain.vetnutri_mp.View.BulkReferenceEditorView
import fr.vetbrain.vetnutri_mp.View.CalculationTabsView
import fr.vetbrain.vetnutri_mp.View.ConseilEditView
import fr.vetbrain.vetnutri_mp.View.CopieDeTdView
import fr.vetbrain.vetnutri_mp.View.CreateAnimalView
import fr.vetbrain.vetnutri_mp.View.CrossConsultationAnalysisView
import fr.vetbrain.vetnutri_mp.View.CrossConsultationGradingView
import fr.vetbrain.vetnutri_mp.View.CrossConsultationResultsView
import fr.vetbrain.vetnutri_mp.View.ExamensEnLigneView
import fr.vetbrain.vetnutri_mp.View.FabricationAlimentView
import fr.vetbrain.vetnutri_mp.View.FoodEditView
import fr.vetbrain.vetnutri_mp.View.FoodListView
import fr.vetbrain.vetnutri_mp.View.LegacyMigrationView
import fr.vetbrain.vetnutri_mp.View.LocalOuvrirAdministrationSite
import fr.vetbrain.vetnutri_mp.View.MultiRationExplorerView
import fr.vetbrain.vetnutri_mp.View.NewReferenceEvEditView
import fr.vetbrain.vetnutri_mp.View.ONGLET_REFERENTIELS
import fr.vetbrain.vetnutri_mp.View.OrganisationView
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.OngletParametres
import fr.vetbrain.vetnutri_mp.View.SettingsView
import fr.vetbrain.vetnutri_mp.View.SpeciesPreferencesView
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CasDeLaBase
import fr.vetbrain.vetnutri_mp.ViewModel.ExamensEnLigneViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel

/** Affiche l'écran choisi par [nav] ; seul cet écran est composé. */
@Composable
internal fun AppNavHost(
    nav: AppNavController,
    models: AppNavModels,
    examSession: ExamSession?
) {
    val enExamen = examSession != null
    val retourListe = { nav.navigate(Screen.List) }
    val retourParametres = { nav.navigate(Screen.Settings) }
    val plein = Modifier.fillMaxSize()

    when (nav.screen) {
        Screen.List -> EcranListeAnimaux(nav, models, examSession)

        Screen.Create -> Column(plein) {
            TopBar(
                title = translate("animal.ajouterTitre"),
                onBackClick = retourListe,
                onSettingsClick = nav::ouvrirParametres
            )
            CreateAnimalView(
                viewModel = models.createAnimalViewModel,
                onAnimalCreated = { nav.ouvrirFiche(it, models.animalDetailViewModel) },
                examSession = examSession,
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
        }

        Screen.Detail -> FicheDeLAnimal(models, enExamen) { consultationOuverte -> AnimalDetailView(
            viewModel = models.animalDetailViewModel,
            settingsViewModel = models.settingsViewModel,
            onNavigateBack = {
                val retour = nav.detailReturnScreen
                nav.detailReturnScreen = Screen.List
                if (retour == Screen.CasEnvoyes) {
                    // Cas refermé : sa fiche de lecture quitte la base du compte
                    models.casViewModel.fermer()
                    models.examGradingViewModel.retirerFichesDeLecture { models.animalListViewModel.loadAnimals() }
                }
                nav.navigate(retour)
            },
            onOpenSettings = nav::ouvrirParametres,
            modifier = plein,
            isExamMode = enExamen,
            previsionPoidsViewModel = models.previsionPoidsViewModel,
            casViewModel = models.casViewModel,
            accesPublicsViewModel = models.accesPublicsViewModel,
            consultationOuverte = consultationOuverte
        ) }

        Screen.FoodList -> FoodListView(
            viewModel = models.foodListViewModel,
            onNavigateBack = retourListe,
            onOpenSettings = nav::ouvrirParametres,
            onEditFood = nav::ouvrirAliment,
            onCreateFood = { nav.ouvrirAliment(null) },
            modifier = plein
        )

        Screen.FoodEdit -> FoodEditView(
            viewModel = models.foodEditViewModel,
            onNavigateBack = { nav.navigate(Screen.FoodList) },
            onNavigateToSettings = nav::ouvrirParametres,
            modifier = plein
        )

        Screen.CalculationTabs -> {
            val ouvrirReferentiel = { referenceId: String? ->
                nav.selectedReferenceEvId = referenceId
                nav.navigate(Screen.NewReferenceEvEdit)
            }
            val ouvrirConseil = { conseilId: String? ->
                nav.selectedConseilId = conseilId
                nav.navigate(Screen.ConseilEdit)
            }
            CalculationTabsView(
                equationViewModel = models.equationViewModel,
                biblioRefViewModel = models.biblioRefViewModel,
                referenceEvViewModel = models.referenceEvViewModel,
                conseilsViewModel = models.conseilsViewModel,
                onNavigateBack = retourListe,
                onEditReferenceEv = ouvrirReferentiel,
                onCreateReferenceEv = { ouvrirReferentiel(null) },
                onBulkEditReferences = { ids ->
                    models.bulkReferenceEditorViewModel.loadReferences(ids)
                    nav.navigate(Screen.BulkReferenceEditor)
                },
                onEditConseil = ouvrirConseil,
                onCreateConseil = { ouvrirConseil(null) },
                selectedTab = nav.selectedCalculationTab,
                onTabChanged = { nav.selectedCalculationTab = it },
                isExamMode = enExamen
            )
        }

        Screen.BulkReferenceEditor -> BulkReferenceEditorView(models.bulkReferenceEditorViewModel) {
            nav.selectedCalculationTab = ONGLET_REFERENTIELS
            nav.navigate(Screen.CalculationTabs)
        }

        Screen.NewReferenceEvEdit -> {
            // Un éditeur par fiche ouverte, gardé d'une recomposition à l'autre : il porte la saisie en cours
            val editeur = rememberViewModel(nav.selectedReferenceEvId) { models.creerEditeurDeReferentiel() }
            NewReferenceEvEditView(editeur, nav.selectedReferenceEvId) {
                nav.selectedReferenceEvId = null
                nav.selectedCalculationTab = ONGLET_REFERENTIELS
                nav.navigate(Screen.CalculationTabs)
            }
        }

        Screen.ConseilEdit -> ConseilEditView(
            viewModel = models.conseilsViewModel,
            conseilId = nav.selectedConseilId,
            onNavigateBack = {
                nav.selectedConseilId = null
                nav.navigate(Screen.CalculationTabs)
            },
            modifier = plein
        )

        Screen.Settings -> EcranParametres(nav, models, enExamen)

        Screen.BulkAddBiblioToFoods -> BulkAddBiblioToFoodsView(models.bulkAddBiblioToFoodsViewModel, retourParametres)

        Screen.SpeciesPreferences -> {
            val espece = nav.selectedSpecies
            if (espece == null) RevenirAuxParametres(nav)
            else Scaffold(
                topBar = {
                    TopBarSimple("${translate("preferences.title")} ${espece.translateEnum()}", retourParametres)
                }
            ) { marges -> SpeciesPreferencesView(espece, models.settingsViewModel, Modifier.padding(marges)) }
        }

        Screen.MultiRation -> MultiRationExplorerView(models.multiRationViewModel, retourListe, modifier = plein)

        Screen.Fabrication -> {
            val exploration by models.multiRationViewModel.parametres.collectAsState()
            FabricationAlimentView(
                viewModel = models.fabricationAlimentViewModel,
                exploration = exploration,
                onVersExploration = { aliment ->
                    models.multiRationViewModel.ajouterAliment(RoleExploration.ENERGIE, aliment)
                    nav.navigate(Screen.MultiRation)
                },
                onNavigateBack = retourListe,
                modifier = plein
            )
        }

        Screen.AdministrationSite -> {
            val synchronisation = LocalSynchronisation.current
            val administration = rememberViewModel(synchronisation) {
                AdministrationSiteViewModel(
                    { synchronisation?.administration() },
                    apresPublication = { synchronisation?.synchroniserMaintenant() }
                )
            }
            AdministrationSiteView(administration, retourParametres)
        }

        Screen.CasEnvoyes -> EcranCasEnvoyes(nav, models)

        Screen.ExamensEnLigne -> {
            val synchronisation = LocalSynchronisation.current
            val examens = rememberViewModel(synchronisation) {
                val fiches = models.settingsViewModel
                ExamensEnLigneViewModel(
                    { synchronisation?.examens() },
                    cas = CasDeLaBase(fiches::animaux, fiches::reloadAnimal, fiches::exportAnimalJson),
                    site = models.accesPublicsViewModel.site
                )
            }
            val ouvrirNotation: (String, String) -> Unit = { examCode, exerciseCode ->
                models.examGradingViewModel.choisirExamen(examCode, exerciseCode)
                models.examGradingViewModel.choisirEtape(0)
                nav.navigate(Screen.CrossAnalysisGrading)
            }
            if (synchronisation != null) OrganisationView(synchronisation, examens, retourListe, ouvrirNotation)
            else ExamensEnLigneView(examens, retourListe, ouvrirNotation)
        }

        Screen.CrossAnalysis -> CrossConsultationAnalysisView(
            viewModel = models.crossAnalysisViewModel,
            onNavigateBack = retourListe,
            onOpenResults = { nav.navigate(Screen.CrossAnalysisResults) },
            onOpenGrading = { nav.navigate(Screen.CrossAnalysisGrading) },
            modifier = plein
        )

        Screen.CrossAnalysisGrading -> CrossConsultationGradingView(
            analysisViewModel = models.crossAnalysisViewModel,
            gradingViewModel = models.examGradingViewModel,
            onNavigateBack = { nav.navigate(Screen.CrossAnalysis) },
            // Copie en lecture seule ; le retour de la fiche ramène à la notation, dans l'état laissé
            onOpenCopie = { animalId, consultationId ->
                models.animalDetailViewModel.openAnimalReadOnly(animalId, consultationId) {
                    nav.detailReturnScreen = Screen.CrossAnalysisGrading
                    nav.navigate(Screen.Detail)
                }
            }
        )

        Screen.CrossAnalysisResults -> CrossConsultationResultsView(
            models.crossAnalysisViewModel, { nav.navigate(Screen.CrossAnalysis) }, modifier = plein
        )

        Screen.BackupRestore -> {
            // Absent tant que le service de sauvegarde n'est pas prêt
            val sauvegardes = models.backupRestoreViewModel
            if (sauvegardes == null) RevenirAuxParametres(nav) else BackupRestoreView(sauvegardes, retourParametres)
        }

        Screen.LegacyMigration -> LegacyMigrationView(
            models.legacyMigrationViewModel, onNavigateBack = retourParametres, modifier = plein
        )
    }
}

/** Écran ouvert sans ce qu'il devait montrer. */
@Composable
private fun RevenirAuxParametres(nav: AppNavController) = LaunchedEffect(nav) { nav.navigate(Screen.Settings) }

@Composable
private fun EcranParametres(nav: AppNavController, models: AppNavModels, enExamen: Boolean) {
    // Retour à l'écran d'origine ; la fiche animal est relue (préférences ou données changées)
    val quitter = {
        val retour = nav.retourParametres
        nav.retourParametres = Screen.List
        if (retour == Screen.Detail) models.animalDetailViewModel.relireAnimal(
            onAbsent = { nav.navigate(Screen.List) },
            onPret = { nav.navigate(Screen.Detail) }
        ) else nav.navigate(retour)
    }
    Scaffold(topBar = { TopBarSimple(translate("settings.title"), quitter) }) { marges ->
        CompositionLocalProvider(LocalOuvrirAdministrationSite provides { nav.navigate(Screen.AdministrationSite) }) {
            SettingsView(
                viewModel = models.settingsViewModel,
                importViewModel = models.importViewModel,
                onImportAnimals = { models.importViewModel.importAnimalsFromFileUI() },
                onAnimalListRefresh = { models.animalListViewModel.loadAnimals() },
                modifier = Modifier.padding(marges),
                onSpeciesClick = { espece ->
                    nav.selectedSpecies = espece
                    nav.navigate(Screen.SpeciesPreferences)
                },
                onBackupClick = { nav.navigate(Screen.BackupRestore) },
                onLegacyMigrationClick = { nav.navigate(Screen.LegacyMigration) },
                onBulkBiblioClick = { nav.navigate(Screen.BulkAddBiblioToFoods) },
                isExamMode = enExamen,
                ongletInitial = nav.ongletParametres
            )
            // Ne vaut que pour cette ouverture
            LaunchedEffect(Unit) { nav.ongletParametres = OngletParametres.INTERFACE }
        }
    }
}

/** La [fiche] ouverte ; copie d'un TD, elle se compare au corrigé de l'enseignant (jamais pendant un examen). */
@Composable
private fun FicheDeLAnimal(
    models: AppNavModels,
    enExamen: Boolean,
    fiche: @Composable (consultationOuverte: Boolean) -> Unit
) {
    val synchronisation = LocalSynchronisation.current
    val animal by models.animalDetailViewModel.animal.collectAsState()
    val td = ficheDeTdCopiee(animal?.uuid)
    if (td == null || enExamen || synchronisation == null) fiche(false)
    else CopieDeTdView(td, models.animalDetailViewModel, { synchronisation.accesPublics() }, fiche)
}
