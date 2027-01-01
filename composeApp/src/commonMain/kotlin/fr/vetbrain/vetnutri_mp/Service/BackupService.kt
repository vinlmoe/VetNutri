package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Enumer.TextConstant
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.PlatformFile.PlatformFile
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository
import fr.vetbrain.vetnutri_mp.Repository.jsonEnveloppe
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

/**
 * Sauvegardes de toute la base en fichiers JSON : création automatique ou demandée, rotation, restauration.
 * Des métadonnées à côté de chaque fichier évitent de le relire pour l'afficher dans la liste.
 */
class BackupService(
    private val exportImportRepository: ExportImportRepository,
    private val fileService: FileService
) {
    companion object {
        private const val TAG = "BackupService"
        private const val MAX_BACKUP_FILES = 10
        private const val BACKUP_PREFIX = "vetnutri_backup_"

        /** Sauvegardes long terme : préfixe distinct, donc jamais touchées par la rotation. */
        private const val LONG_TERM_PREFIX = "vetnutri_longterm_"

        /** Une sauvegarde long terme toutes les N sauvegardes automatiques réussies. */
        internal const val LONG_TERM_EVERY = 100
        private const val AUTO_BACKUP_COUNTER_FILE = "vetnutri_auto_backup_counter.txt"
        private const val BACKUP_EXTENSION = ".json"
        private const val METADATA_SUFFIX = "_metadata.json"
        private val BACKUP_INTERVAL = 10.minutes

        /** Laisse l'application s'afficher : exporter toute la base occupe l'appareil une à plusieurs secondes. */
        private val ATTENTE_AU_LANCEMENT = 5.seconds
    }

    /** Description d'une sauvegarde, enregistrée à côté d'elle ; [createdAt] en millisecondes. */
    @Serializable
    data class BackupMetadata(
        val fileName: String,
        val filePath: String,
        val createdAt: Long,
        val fileSize: Long,
        val animalCount: Int,
        val foodCount: Int,
        val equationCount: Int,
        val conseilCount: Int,
        val recipeCount: Int,
        val rationCount: Int,
        val isLongTerm: Boolean = false
    )

    /** Une création ou une restauration à la fois. */
    private val operationMutex = Mutex()
    private val scope = CoroutineScope(AppDispatchers.IO + SupervisorJob())
    private var backupJob: Job? = null

    /**
     * Témoin des écritures de la base (posé par l'application installée : compteur des changements
     * suivis par Room). Tant qu'il ne bouge pas, la sauvegarde périodique ne refait rien : exporter
     * toute la base, catalogue compris, toutes les dix minutes ne servait qu'à réécrire le même
     * fichier. null (pas de témoin, ou témoin en panne) : sauvegarde à chaque passage.
     */
    var temoinDeChangement: (suspend () -> Long?)? = null

    private suspend fun lireTemoin(): Long? = tenter("Témoin de changement illisible") { temoinDeChangement?.invoke() }

    /** Posée par l'application installée ; null : la base est sauvegardée à chaque lancement. */
    var memoire: MemoireDeSauvegarde? = null

    /** Sauvegarde peu après le lancement, puis à intervalle régulier ; à chaque fois, seulement si la base a changé. */
    fun startAutomaticBackup() {
        backupJob?.cancel()
        backupJob = scope.launch {
            delay(ATTENTE_AU_LANCEMENT)
            var sauvegarde = lireTemoin()
            if (!estDejaSauvegardee()) createAutomaticBackup()
            while (isActive) {
                delay(BACKUP_INTERVAL)
                // Lu avant l'export : une écriture faite pendant la sauvegarde en provoquera une autre.
                val actuel = lireTemoin()
                if (actuel != null && actuel == sauvegarde) continue
                if (createAutomaticBackup().isSuccess) sauvegarde = actuel
            }
        }
    }

    /** Arrête la sauvegarde automatique ; le service n'est plus utilisable. */
    fun cleanup() = scope.cancel()

    // --- Création ------------------------------------------------------------------------------

    /** Sauvegarde demandée par l'utilisateur. */
    suspend fun createBackup(): Result<BackupMetadata> = operationMutex.withLock { createBackupLocked() }

    /**
     * Sauvegarde automatique. Une base sans animaux n'est pas sauvegardée tant qu'une sauvegarde
     * plus ancienne en contient : après une perte de base, la rotation effacerait sinon les
     * dernières sauvegardes utiles en moins de deux heures.
     */
    internal suspend fun createAutomaticBackup(): Result<BackupMetadata> = operationMutex.withLock {
        val etat = memoire?.etat()
        createBackupLocked(skipIfNoAnimals = true).onSuccess { metadata ->
            // Une écriture faite pendant l'export n'y est peut-être pas : rien n'est alors retenu
            if (etat != null && etat == memoire?.etat()) memoire?.noter(etat, copieNotee(metadata.fileName))
            val compteur = PlatformFile.create(cheminDans(AUTO_BACKUP_COUNTER_FILE))
            val nombre = (fileService.readText(compteur).getOrNull()?.trim()?.toIntOrNull() ?: 0) + 1
            fileService.writeText(compteur, nombre.toString())
            if (nombre % LONG_TERM_EVERY == 0) createLongTermCopy(metadata)
        }
    }

    /** Vrai si une sauvegarde automatique, toujours présente, contient déjà la base telle qu'elle est. */
    internal suspend fun estDejaSauvegardee(): Boolean = tenter("Dernière sauvegarde inconnue") {
        val notee = memoire?.copieAJour() ?: return@tenter false
        val nom = notee.substringAfter(' ')
        notee == copieNotee(nom) && fileService.fileExists(PlatformFile.create(cheminDans(nom)))
    } == true

    /** Nom de la sauvegarde, avec la version de l'application : une autre version exporte peut-être davantage. */
    private fun copieNotee(fileName: String) = "${TextConstant.VERSION.value} $fileName"

    /** Copie une sauvegarde automatique sous le préfixe long terme : seul l'utilisateur peut la supprimer. */
    private suspend fun createLongTermCopy(source: BackupMetadata) {
        tenter("Copie long terme impossible") {
            val fileName = source.fileName.replaceFirst(BACKUP_PREFIX, LONG_TERM_PREFIX)
            val destination = PlatformFile.create(cheminDans(fileName))
            ecrireEntier(destination) { fileService.copyFile(PlatformFile.create(source.filePath), it).getOrThrow() }
            saveBackupMetadata(
                source.copy(fileName = fileName, filePath = destination.absolutePath, isLongTerm = true)
            )
        }
    }

    /** À appeler sous [operationMutex]. */
    private suspend fun createBackupLocked(
        rotate: Boolean = true,
        skipIfNoAnimals: Boolean = false
    ): Result<BackupMetadata> = resultat {
        val envelope = exportImportRepository.exportAllEnvelope()
        check(!skipIfNoAnimals || envelope.animals.isNotEmpty() || findLatestBackupWithAnimals() == null) {
            translate("sauvegarde.baseVide")
        }
        val file = nouveauFichier()
        ecrireEntier(file) { temporaire ->
            exportImportRepository.writeEnvelopeToFile(envelope, temporaire).getOrThrow()
            check(temporaire.isFile() && temporaire.length > 0) { translate("sauvegarde.fichierVide") }
        }
        val metadata = metadonnees(file, envelope, createdAt = maintenantMs())
        saveBackupMetadata(metadata)
        if (rotate) manageBackupRotation()
        metadata
    }

    /** Fichier au nom daté ; deux sauvegardes de la même milliseconde prennent des noms différents. */
    private suspend fun nouveauFichier(): PlatformFile {
        val dossier = dossier()
        return generateSequence(maintenantMs()) { it + 1 }
            .map { PlatformFile.create("$dossier/$BACKUP_PREFIX$it$BACKUP_EXTENSION") }
            .first { !it.exists() }
    }

    /** Écrit [destination] par un fichier temporaire : interrompue, l'écriture ne laisse pas de sauvegarde tronquée. */
    private suspend fun ecrireEntier(destination: PlatformFile, ecrire: suspend (PlatformFile) -> Unit) {
        val temporaire = PlatformFile.create("${destination.absolutePath}.tmp")
        try {
            ecrire(temporaire)
            fileService.moveFile(temporaire, destination).getOrThrow()
        } finally {
            if (temporaire.exists()) fileService.deleteFile(temporaire)
        }
    }

    /** Ne garde que les [MAX_BACKUP_FILES] sauvegardes les plus récentes, hors long terme. */
    private suspend fun manageBackupRotation() {
        tenter("Rotation des sauvegardes impossible") {
            fichiers(BACKUP_PREFIX).sortedBy { it.lastModified }.dropLast(MAX_BACKUP_FILES).forEach {
                tenter("Sauvegarde ${it.name} non supprimée") { supprimer(it) }
            }
        }
    }

    // --- Liste ---------------------------------------------------------------------------------

    /** Sauvegardes disponibles, de la plus récente à la plus ancienne ; un fichier illisible est écarté. */
    suspend fun getAvailableBackups(): List<BackupMetadata> =
        tenter("Sauvegardes illisibles") {
            fichiers(BACKUP_PREFIX, LONG_TERM_PREFIX)
                .mapNotNull { file ->
                    tenter("Sauvegarde ${file.name} illisible") {
                        lireMetadonnees(file) ?: reconstituerMetadonnees(file)
                    }
                }
                .sortedByDescending { it.createdAt }
        }.orEmpty()

    /** Sauvegarde la plus récente contenant des animaux, candidate à une restauration. */
    suspend fun findLatestBackupWithAnimals(): BackupMetadata? =
        getAvailableBackups().firstOrNull { it.animalCount > 0 }

    private suspend fun fichiers(vararg prefixes: String): List<PlatformFile> =
        fileService.listFiles(fileService.getBackupDirectory()).filter { file ->
            file.isFile() && prefixes.any(file.name::startsWith) &&
                file.name.endsWith(BACKUP_EXTENSION) && !file.name.endsWith(METADATA_SUFFIX)
        }

    /** Métadonnées enregistrées à côté de [file] ; null si elles manquent ou sont illisibles. */
    private suspend fun lireMetadonnees(file: PlatformFile): BackupMetadata? =
        tenter("Métadonnées de ${file.name} illisibles") {
            val metadataFile = fichierMetadonnees(file.absolutePath)
            if (!fileService.fileExists(metadataFile)) return@tenter null
            jsonEnveloppe.decodeFromString<BackupMetadata>(fileService.readText(metadataFile).getOrThrow())
                // Le dossier a pu changer : sauvegardes copiées d'un autre appareil
                .copy(filePath = file.absolutePath, isLongTerm = file.name.startsWith(LONG_TERM_PREFIX))
        }

    private suspend fun reconstituerMetadonnees(file: PlatformFile): BackupMetadata =
        metadonnees(file, lireEnveloppe(file), createdAt = file.lastModified).also { saveBackupMetadata(it) }

    private fun metadonnees(file: PlatformFile, envelope: ApiEnvelope, createdAt: Long) = BackupMetadata(
        fileName = file.name,
        filePath = file.absolutePath,
        createdAt = createdAt,
        fileSize = file.length,
        animalCount = envelope.animals.size,
        foodCount = envelope.foods.size,
        equationCount = envelope.equations.size,
        conseilCount = envelope.conseils.size,
        recipeCount = envelope.recipes.size,
        rationCount = envelope.rations.size,
        isLongTerm = file.name.startsWith(LONG_TERM_PREFIX)
    )

    /** Un échec n'annule pas la sauvegarde : ses métadonnées seront reconstituées à la lecture. */
    private suspend fun saveBackupMetadata(metadata: BackupMetadata) {
        tenter("Métadonnées de ${metadata.fileName} non enregistrées") {
            val texte = jsonEnveloppe.encodeToString(metadata)
            fileService.writeText(fichierMetadonnees(metadata.filePath), texte).getOrThrow()
        }
    }

    // --- Restauration et suppression -----------------------------------------------------------

    /**
     * Importe la sauvegarde par-dessus la base, après avoir sauvegardé celle-ci : l'échec rendu à l'appelant nomme
     * le fichier qui permet de revenir en arrière.
     */
    suspend fun restoreBackup(metadata: BackupMetadata): Result<ExportImportRepository.ImportCounts> =
        operationMutex.withLock {
            resultat {
                val file = PlatformFile.create(cheminDans(metadata.fileName))
                check(fileService.fileExists(file)) { translate("sauvegarde.fichierIntrouvable", file.absolutePath) }
                // Lue avant toute écriture : un fichier illisible ne change rien
                val envelope = lireEnveloppe(file)
                val recovery = createBackupLocked(rotate = false).getOrThrow()
                resultat {
                    exportImportRepository.importAll(envelope).also {
                        check(it.errorCount == 0) { translate("sauvegarde.erreursImport", "${it.errorCount}") }
                    }
                }.getOrElse { e ->
                    throw IllegalStateException(
                        translate("sauvegarde.restaurationIncomplete", e.messageLisible(), recovery.fileName), e
                    )
                }
            }
        }

    /** Supprime une sauvegarde, long terme comprise. */
    suspend fun deleteBackup(metadata: BackupMetadata): Result<Unit> =
        resultat { supprimer(PlatformFile.create(cheminDans(metadata.fileName))) }

    // --- Fichiers ------------------------------------------------------------------------------

    private suspend fun dossier(): String = fileService.getBackupDirectory().absolutePath

    private suspend fun cheminDans(fileName: String): String = "${dossier()}/$fileName"

    private fun fichierMetadonnees(chemin: String): PlatformFile =
        PlatformFile.create(chemin.removeSuffix(BACKUP_EXTENSION) + METADATA_SUFFIX)

    private suspend fun lireEnveloppe(file: PlatformFile): ApiEnvelope =
        jsonEnveloppe.decodeFromString(fileService.readText(file).getOrThrow())

    /** Supprime une sauvegarde et ses métadonnées. */
    private suspend fun supprimer(file: PlatformFile) {
        listOf(file, fichierMetadonnees(file.absolutePath)).filter { fileService.fileExists(it) }
            .forEach { fileService.deleteFile(it).getOrThrow() }
    }

    /** Résultat de [bloc] ; une annulation n'est pas un échec, elle remonte. */
    private suspend fun <T> resultat(bloc: suspend () -> T): Result<T> = try {
        Result.success(bloc())
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        Result.failure(e)
    }

    /** Valeur de [bloc] ; null après un échec, journalisé avec [message]. */
    private suspend fun <T> tenter(message: String, bloc: suspend () -> T): T? =
        lireOuNull(TAG, message) { bloc() }
}
