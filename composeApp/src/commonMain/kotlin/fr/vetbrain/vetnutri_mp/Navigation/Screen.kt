package fr.vetbrain.vetnutri_mp.Navigation

/** Écrans de l'application ; [AppNavController.ecranDeRetour] dit où chacun ramène. */
internal sealed class Screen {
    /** Liste des animaux : l'accueil. */
    object List : Screen()
    object Create : Screen()

    /** Fiche d'un animal et ses consultations. */
    object Detail : Screen()
    object FoodList : Screen()
    object FoodEdit : Screen()

    /** Équations, références bibliographiques, référentiels et conseils. */
    object CalculationTabs : Screen()
    object BulkReferenceEditor : Screen()
    object NewReferenceEvEdit : Screen()
    object ConseilEdit : Screen()
    object Settings : Screen()
    object SpeciesPreferences : Screen()
    object BackupRestore : Screen()
    object CrossAnalysis : Screen()
    object CrossAnalysisResults : Screen()
    object CrossAnalysisGrading : Screen()
    object LegacyMigration : Screen()
    object BulkAddBiblioToFoods : Screen()
    object MultiRation : Screen()

    /** Fabrication d'un aliment complet à partir de matières premières. */
    object Fabrication : Screen()

    /** Examens d'une école, ou organisation d'une clinique (compte connecté). */
    object ExamensEnLigne : Screen()

    /** Cas envoyés pour avis ou correction, et cas reçus (compte connecté). */
    object CasEnvoyes : Screen()
    object AdministrationSite : Screen()
}
