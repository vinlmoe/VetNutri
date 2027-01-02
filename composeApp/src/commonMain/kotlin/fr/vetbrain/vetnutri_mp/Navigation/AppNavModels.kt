package fr.vetbrain.vetnutri_mp.Navigation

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

/** ViewModels gardés tant que l'application est ouverte : ils passent d'un écran à l'autre avec leur saisie. */
internal class AppNavModels(
    val animalListViewModel: AnimalListViewModel,
    val animalDetailViewModel: AnimalDetailViewModel,
    val createAnimalViewModel: CreateAnimalViewModel,
    val settingsViewModel: SettingsViewModel,
    val foodListViewModel: FoodListViewModel,
    val foodEditViewModel: FoodEditViewModel,
    val biblioRefViewModel: BiblioRefViewModel,
    val referenceEvViewModel: ReferenceEvViewModel,
    /** Éditeur d'un référentiel : un par fiche ouverte. */
    val creerEditeurDeReferentiel: () -> NewReferenceEvViewModel,
    val equationViewModel: EquationViewModel,
    val conseilsViewModel: ConseilsViewModel,
    val importViewModel: ImportViewModel,
    val examGradingViewModel: ExamGradingViewModel,
    val crossAnalysisViewModel: CrossConsultationAnalysisViewModel,
    val bulkReferenceEditorViewModel: BulkReferenceEditorViewModel,
    /** Null tant que le service de sauvegarde n'est pas prêt, et dans la version web. */
    val backupRestoreViewModel: BackupRestoreViewModel?,
    val legacyMigrationViewModel: LegacyMigrationViewModel,
    val bulkAddBiblioToFoodsViewModel: BulkAddBiblioToFoodsViewModel,
    val multiRationViewModel: MultiRationViewModel,
    val fabricationAlimentViewModel: FabricationAlimentViewModel,
    val previsionPoidsViewModel: PrevisionPoidsViewModel,
    /** Cas envoyés pour avis : partagé par l'écran des cas et la fiche animal (cas ouvert, commentaires). */
    val casViewModel: CasViewModel,
    /** Accès publics (TP, TD) : partagé par la fiche animal, qui y range une fiche, et l'écran des cas. */
    val accesPublicsViewModel: AccesPublicsViewModel,
    /** TD ouvert par un étudiant dans l'onglet « Mes TD ». */
    val mesTdViewModel: MesTdViewModel
)
