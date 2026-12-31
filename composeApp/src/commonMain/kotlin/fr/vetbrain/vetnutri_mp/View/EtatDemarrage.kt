package fr.vetbrain.vetnutri_mp.View

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fr.vetbrain.vetnutri_mp.Enumer.TextConstant
import fr.vetbrain.vetnutri_mp.Localization.ResourceReader
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ImportCounts
import fr.vetbrain.vetnutri_mp.Service.BackupService.BackupMetadata
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.DatabaseChangeNotifier
import fr.vetbrain.vetnutri_mp.Utils.DatabaseChangeNotifier.ChangeType
import fr.vetbrain.vetnutri_mp.Utils.DatabaseVersionManager
import fr.vetbrain.vetnutri_mp.Utils.TermsAcceptanceStorage
import fr.vetbrain.vetnutri_mp.Utils.UpdateChecker
import fr.vetbrain.vetnutri_mp.Utils.compareVersions
import fr.vetbrain.vetnutri_mp.Utils.isIosPlatform
import fr.vetbrain.vetnutri_mp.Utils.isWindowsPlatform
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel.ImportResult
import fr.vetbrain.vetnutri_mp.ViewModel.StartupViewModel
import fr.vetbrain.vetnutri_mp.getPlatform
import fr.vetbrain.vetnutri_mp.performDatabaseFactoryReset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** Contenu de la base ; [needsUpdate] : il manque les aliments ou les référentiels. */
internal data class DatabaseStatus(
    val foodCount: Int,
    val referenceCount: Int,
    val conseilsCount: Int = 0,
    val needsUpdate: Boolean,
    val error: String? = null
)

/** Seules les versions pour ordinateur et iPhone/iPad se mettent à jour hors d'un magasin d'applications. */
private val CHERCHE_NOUVELLE_VERSION =
    isIosPlatform || listOf("Java", "Windows", "Linux").any { it in getPlatform().name }

/**
 * État de l'écran de démarrage : contenu de la base, versions des données et de l'application, et propositions faites
 * à l'utilisateur (mise à jour des données, reprise d'une sauvegarde, remise à zéro d'une base illisible).
 */
@Stable
internal class EtatDemarrage(
    private val base: StartupViewModel,
    private val reglages: SettingsViewModel,
    private val scope: CoroutineScope,
    private val chercherSauvegarde: suspend () -> BackupMetadata?,
    private val restaurer: suspend (BackupMetadata) -> Result<ImportCounts>
) {
    private val conditions = TermsAcceptanceStorage()
    private val versions = DatabaseVersionManager()

    var verification by mutableStateOf(true)
        private set
    var statut by mutableStateOf<DatabaseStatus?>(null)
        private set

    /** Base réécrite (import, restauration, remise à zéro) : l'utilisateur ne peut pas continuer. */
    var ecritureEnCours by mutableStateOf(false)
        private set

    /** Appareil associé à un espace : la base partagée vient du serveur, elle ne se met pas à jour ici. */
    var catalogueDuServeur by mutableStateOf(false)
        private set
    var conditionsAcceptees by mutableStateOf(false)
        private set

    // --- Données intégrées à l'application

    var versionImportee by mutableStateOf<String?>(null)
        private set
    var versionIntegree by mutableStateOf<String?>(null)
        private set
    val donneesPlusRecentes: Boolean
        get() {
            val integree = versionIntegree ?: return false
            return versionImportee?.let { compareVersions(integree, it) > 0 } ?: true
        }

    /** Mise à jour proposée d'office, parce que les données intégrées sont plus récentes. */
    private var miseAJourProposee by mutableStateOf(false)

    /** Mise à jour demandée par le bouton, à confirmer. */
    var miseAJourAConfirmer by mutableStateOf(false)
        private set

    /** Import réussi ou refusé : il n'est plus proposé d'office. */
    private var propositionTraitee by mutableStateOf(false)
    val propositionVisible: Boolean
        get() = miseAJourProposee && !ecritureEnCours && !miseAJourAConfirmer && !propositionTraitee

    /** Import automatique (Windows) remis à la fin de la proposition de restauration. */
    private var importDiffere = false

    // --- Nouvelle version de l'application

    var rechercheVersion by mutableStateOf(false)
        private set
    var rechercheVersionEchouee by mutableStateOf(false)
        private set
    var nouvelleVersion by mutableStateOf<UpdateChecker.UpdateCheckResult?>(null)
        private set

    // --- Sauvegardes et base illisible

    /** Sauvegarde proposée parce que la base n'a aucun animal. */
    var sauvegardeProposee by mutableStateOf<BackupMetadata?>(null)
        private set
    var restauration by mutableStateOf(false)
        private set

    /** Résultat de la restauration, à annoncer. */
    var messageRestauration by mutableStateOf<String?>(null)
        private set
    var baseIllisible by mutableStateOf(false)
        private set

    /** Sauvegarde citée quand la base est illisible ; elle sera proposée au redémarrage. */
    var sauvegardeDeSecours by mutableStateOf<BackupMetadata?>(null)
        private set

    /** Remise à zéro faite : elle prend effet au prochain démarrage. */
    var reinitialisationPrevue by mutableStateOf(false)
        private set

    /** Contrôle la base, les conditions, les données intégrées et l'application ; une fois, à l'ouverture. */
    suspend fun verifier() {
        try {
            catalogueDuServeur = base.catalogueGereParLeServeur()
            statut = lireStatut()
            lireOuNull(TAG, "Doublons de coefficients non supprimés") { base.deduplicateReferenceCoefficients() }
            // Avant tout import automatique
            sauvegardeProposee = lireOuNull(TAG, "Sauvegarde à proposer illisible") {
                if (base.isAnimalBaseEmpty()) chercherSauvegarde() else null
            }
            conditionsAcceptees = conditions.checkTermsAcceptance()
            versionImportee = versions.getStoredJsonVersion()
            versionIntegree = lireVersionIntegree()
            if (donneesPlusRecentes && !catalogueDuServeur) {
                if (isWindowsPlatform) importerAutomatiquement() else miseAJourProposee = true
            }
            if (CHERCHE_NOUVELLE_VERSION) chercherNouvelleVersion()
            delay(DUREE_MINIMALE_MS)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e(TAG, "Base illisible au démarrage", e)
            statut = baseVide(e.messageLisible())
            sauvegardeDeSecours = lireOuNull(TAG, "Sauvegarde de secours illisible") { chercherSauvegarde() }
            baseIllisible = true
        } finally {
            verification = false
        }
    }

    /** Suit les imports et les changements de version annoncés par [DatabaseChangeNotifier]. */
    suspend fun suivreLaBase() {
        DatabaseChangeNotifier.changeEvents.filterNotNull().collect { changement ->
            when (changement.type) {
                ChangeType.FOOD_IMPORTED -> actualiserStatut()
                ChangeType.DATABASE_VERSION_UPDATED -> versionImportee = versions.getStoredJsonVersion()
                else -> Unit
            }
            DatabaseChangeNotifier.clearLastEvent()
        }
    }

    private suspend fun lireStatut(): DatabaseStatus {
        val aliments = base.countFoods()
        val referentiels = base.countReferences()
        return DatabaseStatus(
            foodCount = aliments,
            referenceCount = referentiels,
            conseilsCount = base.countConseils(),
            needsUpdate = aliments == 0 || referentiels == 0
        )
    }

    private suspend fun actualiserStatut() {
        lireOuNull(TAG, "Comptage de la base impossible") { lireStatut() }?.let { statut = it }
    }

    private fun baseVide(erreur: String) =
        DatabaseStatus(foodCount = 0, referenceCount = 0, needsUpdate = true, error = erreur)

    // Les ressources sont à la racine sur iOS, sous « data/ » sur les autres plateformes
    private fun lireVersionIntegree(): String? = with(ResourceReader()) {
        readJsonVersion(DONNEES_INTEGREES) ?: readJsonVersion("data/$DONNEES_INTEGREES")
    }

    private suspend fun chercherNouvelleVersion() {
        rechercheVersion = true
        try {
            val resultat = UpdateChecker().checkForUpdate(TextConstant.VERSION.value)
            if (resultat.isUpdateAvailable) nouvelleVersion = resultat
            rechercheVersionEchouee = resultat.error != null
        } finally {
            rechercheVersion = false
        }
    }

    /** Oublie la nouvelle version annoncée. */
    fun fermerNouvelleVersion() {
        nouvelleVersion = null
    }

    /** Bouton de mise à jour : à confirmer, sauf sous Windows où elle part aussitôt. */
    fun demanderMiseAJour() {
        if (isWindowsPlatform) importerAutomatiquement() else miseAJourAConfirmer = true
    }

    /** Import accepté par l'utilisateur ; [force] réécrit la base même si sa version est déjà la bonne. */
    fun confirmerMiseAJour(force: Boolean) = importer(force)

    /** Referme la confirmation demandée par le bouton. */
    fun annulerMiseAJour() {
        miseAJourAConfirmer = false
    }

    /** L'utilisateur ne veut pas des données intégrées : elles ne sont plus proposées d'office. */
    fun refuserProposition() {
        miseAJourProposee = false
        propositionTraitee = true
    }

    private fun importerAutomatiquement() {
        if (sauvegardeProposee != null) {
            importDiffere = true
            return
        }
        if (!ecritureEnCours && !propositionTraitee && !catalogueDuServeur) importer(force = true)
    }

    private fun importer(force: Boolean) {
        val cleErreur = if (force) "startup.update_error" else "startup.json_update_error"
        miseAJourProposee = false
        miseAJourAConfirmer = false
        ecritureEnCours = true
        reglages.launchAutomaticImport(force) { resultat ->
            scope.launch {
                when (resultat) {
                    is ImportResult.Success -> {
                        actualiserStatut()
                        statut = statut?.copy(needsUpdate = false)
                        versionImportee = versions.getStoredJsonVersion()
                        propositionTraitee = true
                    }
                    is ImportResult.Error -> statut = statut?.copy(error = translate(cleErreur, resultat.message))
                }
                ecritureEnCours = false
            }
        }
    }

    /** Enregistre l'acceptation des conditions générales. */
    suspend fun accepterConditions() {
        conditions.acceptTerms()
        conditionsAcceptees = true
    }

    /** Remplit la base avec la sauvegarde proposée. */
    fun restaurerSauvegarde(sauvegarde: BackupMetadata) {
        restauration = true
        ecritureEnCours = true
        scope.launch {
            messageRestauration = restaurer(sauvegarde).fold(
                onSuccess = {
                    translate("startup.empty_db_restore_success", "${it.animals}", "${it.rations}", "${it.foods}")
                },
                onFailure = { translate("startup.empty_db_restore_error", it.messageLisible()) }
            )
            actualiserStatut()
            ecritureEnCours = false
            fermerProposition()
        }
    }

    /** Fin de la proposition de restauration, acceptée ou non ; l'import remis à plus tard peut partir. */
    fun fermerProposition() {
        sauvegardeProposee = null
        restauration = false
        if (importDiffere) {
            importDiffere = false
            importerAutomatiquement()
        }
    }

    /** Oublie le résultat de la restauration. */
    fun fermerMessageRestauration() {
        messageRestauration = null
    }

    /** Garde la base illisible telle quelle. */
    fun garderBaseIllisible() {
        baseIllisible = false
    }

    /** Met la base illisible de côté ; en cas d'échec, la question est posée de nouveau. */
    fun reinitialiserLaBase() {
        baseIllisible = false
        val erreur = performDatabaseFactoryReset()
        if (erreur == null) {
            // Téléphone et tablette : la base est mise de côté à la prochaine ouverture
            reinitialisationPrevue = true
        } else {
            statut = baseVide(translate("startup.factory_reset_error", erreur))
            baseIllisible = true
        }
    }

    /** Oublie l'annonce de la remise à zéro. */
    fun fermerReinitialisation() {
        reinitialisationPrevue = false
    }

    private companion object {
        const val TAG = "EtatDemarrage"
        const val DONNEES_INTEGREES = "vetnutri_export_init.json"

        /** Temps d'affichage de l'écran après les contrôles. */
        const val DUREE_MINIMALE_MS = 2000L
    }
}
