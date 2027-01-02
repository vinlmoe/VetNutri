package fr.vetbrain.vetnutri_mp

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.FichierJson
import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.DataBase.getDatabaseBuilder
import fr.vetbrain.vetnutri_mp.DataBase.getDatabasePath
import fr.vetbrain.vetnutri_mp.DataBase.getRoomDatabase
import fr.vetbrain.vetnutri_mp.DataBase.setAsideDatabaseFiles
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Modules.FenetreModules
import fr.vetbrain.vetnutri_mp.Modules.InstallationModules
import fr.vetbrain.vetnutri_mp.Modules.LienDocuments
import fr.vetbrain.vetnutri_mp.Modules.OutilBureau
import fr.vetbrain.vetnutri_mp.Modules.ressourceModule
import fr.vetbrain.vetnutri_mp.Service.LegacyV2Detector
import fr.vetbrain.vetnutri_mp.Service.previewV2Migration
import fr.vetbrain.vetnutri_mp.Service.runV2Migration
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.FileUtils
import fr.vetbrain.vetnutri_mp.Utils.ImportUtils
import fr.vetbrain.vetnutri_mp.Utils.createExportJson
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalListViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ImportViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import java.io.File
import java.util.Base64
import javax.swing.JFileChooser
import kotlin.system.exitProcess
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.encodeToStream

private const val TAG = "main"

/** Temps laissé, à la fermeture, à un document qui attend sa réponse. */
private const val ATTENTE_DOCUMENTS_MS = 2_000L

/** Fichier d'animaux importé au lancement s'il se trouve dans le dossier courant. */
private const val IMPORT_AU_LANCEMENT = "animaux_import.json"

/** Tâches qui survivent aux écrans, arrêtées avec l'application. */
private val appScope = CoroutineScope(SupervisorJob() + AppDispatchers.IO + CoroutineExceptionHandler { _, erreur ->
    AppLog.e(TAG, "Tâche de fond interrompue", erreur)
})

private var desktopAppDatabase: AppDatabase? = null

/** Lance l'application, ou fait seulement l'import demandé en ligne de commande (`import-ani fichier.json`…). */
suspend fun main(args: Array<String> = emptyArray()) {
    LancementDEssai.preparer()
    LocalizationManager.initialize()
    val appDatabase = getRoomDatabase(getDatabaseBuilder(), getDatabasePath())
    desktopAppDatabase = appDatabase
    // Une base par espace : celle de l'appareil, puis une par autre espace ouvert (rouverte au lancement)
    val basesDesEspaces = basesParEspace(appDatabase, getDatabasePath()) { chemin ->
        getRoomDatabase(getDatabaseBuilder(chemin), chemin)
    }.also { it.demarrer() }

    if (args.isNotEmpty()) exitProcess(importerEnLigneDeCommande(args, RoomRepositories(appDatabase)))

    // Word, PowerPoint et LaTeX demandent leurs valeurs à la base de l'espace ouvert, jamais à une autre
    val lienDocuments = LienDocuments(LienDocuments.dossierParDefaut()) { basesDesEspaces.courante.value }
    val installationModules = InstallationModules()
    val reponseAuxDocuments = appScope.launch { lienDocuments.surveiller() }
    val outilDocuments = OutilBureau(lienDocuments, installationModules) { faire -> appScope.launch { faire() } }
    appScope.launch {
        val fichier = File(IMPORT_AU_LANCEMENT)
        if (fichier.exists()) importerAnimaux(fichier.readText(), RoomRepositories(appDatabase), avecAliments = false)
    }

    application {
        // Les modules installés suivent la version et la langue du logiciel
        LaunchedEffect(LocalizationManager.currentLocale) {
            withContext(AppDispatchers.IO) {
                installationModules.mettreAJour()
                lienDocuments.latex.mettreAJourStyles(ressourceModule(InstallationModules.STYLE))
            }
        }
        val fermeture = rememberCoroutineScope()
        var ferme by remember { mutableStateOf(false) }
        fun fermer() {
            if (ferme) return
            ferme = true
            fermeture.launch {
                // Un document qui attend une réponse la reçoit avant l'arrêt
                withTimeoutOrNull(ATTENTE_DOCUMENTS_MS) { reponseAuxDocuments.cancelAndJoin() }
                appScope.cancel()
                exitApplication()
            }
        }
        if (LancementDEssai.enCours) LaunchedEffect(Unit) {
            delay(LancementDEssai.DUREE)
            fermer()
        }

        Window(
            onCloseRequest = ::fermer,
            visible = !ferme,
            icon = painterResource("icon.png"),
            title = "VetNutri",
            state = rememberWindowState(width = 1200.dp, height = 800.dp)
        ) {
            CompositionLocalProvider(LocalOutilDocuments provides outilDocuments) {
                App(appDatabase, basesDesEspaces)
            }
        }
        if (!ferme) FenetreModules(lienDocuments)
    }
}

/** `import-ani`, `import-food` ou `import-ref`, puis le fichier à importer ; rend le code de sortie du programme. */
private suspend fun importerEnLigneDeCommande(args: Array<String>, depots: DepotsDonnees): Int {
    val fichier = args.getOrNull(1)?.let { File(it).absoluteFile }?.takeIf { it.exists() } ?: return 1
    val contenu = withContext(AppDispatchers.IO) { fichier.readText() }
    when (args[0]) {
        "import-ani" -> importerAnimaux(contenu, depots, avecAliments = true)
        "import-food" -> ImportUtils.importFoodsFromJson(contenu).takeIf { it.isNotEmpty() }
            ?.let { depots.foodRepository.importFoods(it) }
        "import-ref" -> try {
            ImportUtils.importNutritionalRequirementsFromJson(
                contenu, depots.referenceRepository, depots.equationRepository, depots.biblioRefRepository
            )
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.e(TAG, "Import de référentiels", e)
            return 1
        }
        else -> return 1
    }
    val inconnus = depots.foodRepository.valeursInconnues.value.map { it.nutriment.nameToString() }.distinct()
    if (inconnus.isNotEmpty()) AppLog.w(TAG, "Nutriments inconnus, non importés : ${inconnus.joinToString()}")
    return 0
}

private suspend fun importerAnimaux(contenu: String, depots: DepotsDonnees, avecAliments: Boolean) {
    val lus = ImportUtils.importAnimalsFromJson(contenu)
    if (lus.animals.isEmpty()) return
    if (avecAliments && lus.foods.isNotEmpty()) depots.foodRepository.importFoods(lus.foods)
    depots.animalRepository.importAnimals(lus.animals)
}

private fun relancerApplication() {
    val application = ProcessHandle.current().info()
    val commande = application.command().orElse(null) ?: error("Commande de lancement introuvable")
    ProcessBuilder(listOf(commande) + application.arguments().orElse(emptyArray()))
        .directory(File(System.getProperty("user.dir")))
        .start()
}

actual fun performDatabaseFactoryReset(): String? = try {
    appScope.cancel()
    desktopAppDatabase?.close()
    desktopAppDatabase = null
    // La base n'est jamais supprimée : elle est mise de côté (<db>.reset.<epoch>) pour rester
    // récupérable, et le .bak n'est pas remplacé par la base vide qui la suivra.
    val echecs = setAsideDatabaseFiles(getDatabasePath(), "reset")
    if (echecs.isNotEmpty()) {
        translate("bureau.baseNonEcartee", echecs.joinToString(", "))
    } else {
        val echec = runCatching { relancerApplication() }.exceptionOrNull() ?: exitProcess(0)
        translate("bureau.redemarrageImpossible", echec.messageLisible())
    }
} catch (e: Exception) {
    e.rethrowIfCancellation()
    e.messageLisible()
}

actual fun importAnimalsFromFile(viewModel: AnimalListViewModel) =
    importAnimalJsonFile(viewModel) { choisirJson("fichier.choisirAnimaux") }

actual fun importFoodsFromFile(viewModel: SettingsViewModel) =
    importFoodJsonFile(viewModel, appScope) { choisirJson("fichier.choisirJson") }

actual fun importNutritionalRequirementsFromFile(viewModel: ImportViewModel) =
    viewModel.pickNutritionalRequirementsFile {
        FileUtils.choisirTexte(translate("fichier.choisirReferentiels"), translate("fichier.typeReferentiels"), "json")
    }

actual fun importApiFromFile(viewModel: SettingsViewModel) =
    importApiJsonFile(viewModel, appScope) { choisirJson("fichier.choisirExportApi") }

private suspend fun choisirJson(cleDuTitre: String): String? =
    FileUtils.choisirTexte(translate(cleDuTitre), translate("fichier.typeJson"), "json")

actual suspend fun exportJsonToFile(content: String, defaultFileName: String): Boolean =
    FileUtils.enregistrerJson(defaultFileName) { it.writeText(content) }

@OptIn(ExperimentalSerializationApi::class)
actual suspend fun exportApiEnvelopeToFile(envelope: ApiEnvelope, defaultFileName: String): Boolean =
    FileUtils.enregistrerJson(defaultFileName) { fichier ->
        fichier.outputStream().use { createExportJson().encodeToStream(ApiEnvelope.serializer(), envelope, it) }
    }

actual suspend fun openJsonFilesContent(): List<FichierJson>? {
    val choisis = FileUtils.choisirPlusieursJson() ?: return null
    return withContext(AppDispatchers.IO) {
        choisis.map { f ->
            FichierJson(f.name, lireOuNull(TAG, "Lecture impossible : ${f.name}") { f.readText() }.orEmpty())
        }
    }
}

actual suspend fun openImageFileBase64(): String? =
    enBase64(FileUtils.choisir(null, translate("fichier.typeImage"), "png", "jpg", "jpeg"))

actual suspend fun openPdfFileBase64(): String? = enBase64(FileUtils.choisir(null, "PDF (*.pdf)", "pdf"))

private suspend fun enBase64(fichier: File?): String? = fichier?.let {
    withContext(AppDispatchers.IO) { Base64.getEncoder().encodeToString(it.readBytes()) }
}

actual suspend fun openJsonFileContent(): String? = choisirJson("fichier.importerJson")

actual suspend fun detectLegacyV2DbFolder(): String? =
    withContext(AppDispatchers.IO) { LegacyV2Detector.findDbFolder() }

/** Dossier choisi, ou son sous-dossier `db` si c'est lui qui contient la base V2 ; l'utilisateur valide ensuite. */
actual suspend fun browseLegacyV2DbFolder(): String? {
    val choisi = FileUtils.choisir {
        JFileChooser().apply {
            dialogTitle = translate("fichier.choisirDossierV2")
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        }
    } ?: return null
    return withContext(AppDispatchers.IO) {
        listOf(choisi, File(choisi, "db")).find(LegacyV2Detector::isV2DbFolder) ?: choisi
    }.absolutePath
}

actual suspend fun previewLegacyV2Migration(
    dbFolderPath: String
): LegacyMigrationViewModel.MigrationCounts = previewV2Migration(dbFolderPath)

actual suspend fun runLegacyV2Migration(
    dbFolderPath: String,
    onLog: suspend (String) -> Unit
): LegacyMigrationViewModel.MigrationResult {
    val base = desktopAppDatabase ?: return LegacyMigrationViewModel.MigrationResult(
        imported = LegacyMigrationViewModel.MigrationCounts(),
        skipped = LegacyMigrationViewModel.MigrationCounts(),
        errors = listOf(translate("bureau.baseAbsente"))
    )
    return runV2Migration(dbFolderPath, base, onLog)
}
