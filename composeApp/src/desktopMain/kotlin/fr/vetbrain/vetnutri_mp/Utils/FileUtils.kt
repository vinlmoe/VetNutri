package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.ExcelPlatform.runSwingDialog
import fr.vetbrain.vetnutri_mp.Localization.translate
import java.awt.Component
import java.io.File
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Fichiers choisis et enregistrés par l'utilisateur, à partir du dernier dossier où il a enregistré. */
object FileUtils {
    private const val LAST_SAVE_DIR_KEY = "last_save_directory"
    private val preferencesStorage: PreferencesStorage = createPreferencesStorage()

    // Lecture et écriture du dossier en arrière-plan : les dialogues s'ouvrent sur le thread de l'interface
    private val scope = CoroutineScope(SupervisorJob() + AppDispatchers.IO)
    @Volatile private var lastSaveDirectory: File? = null

    init {
        scope.launch {
            val saved = preferencesStorage.getString(LAST_SAVE_DIR_KEY, "")
            if (lastSaveDirectory == null && saved.isNotBlank()) lastSaveDirectory = File(saved)
        }
    }

    private fun applyLastDirectory(fileChooser: JFileChooser) {
        lastSaveDirectory?.takeIf { it.isDirectory }?.let { fileChooser.currentDirectory = it }
    }

    /** Le dossier de [fichier] sera proposé au prochain enregistrement. */
    internal fun rememberDirectory(fichier: File) {
        val dossier = fichier.parentFile?.takeIf { it.isDirectory } ?: return
        lastSaveDirectory = dossier
        scope.launch { preferencesStorage.saveString(LAST_SAVE_DIR_KEY, dossier.absolutePath) }
    }

    /** Fait choisir un fichier ou un dossier avec [boite], construite sur l'EDT ; null si l'utilisateur annule. */
    suspend fun choisir(boite: () -> JFileChooser): File? = runSwingDialog {
        boite().run { if (showOpenDialog(null) == JFileChooser.APPROVE_OPTION) selectedFile else null }
    }

    /** Fait choisir un fichier d'une des [extensions] ; null si l'utilisateur annule. */
    suspend fun choisir(titre: String?, description: String, vararg extensions: String): File? = choisir {
        JFileChooser().apply {
            dialogTitle = titre
            fileFilter = FileNameExtensionFilter(description, *extensions)
        }
    }

    /** Texte du fichier choisi ; null si l'utilisateur annule, ou si la lecture échoue, ce qui lui est dit. */
    suspend fun choisirTexte(titre: String, description: String, extension: String): String? {
        val fichier = choisir(titre, description, extension) ?: return null
        return withContext(AppDispatchers.IO) {
            try {
                fichier.readText()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                UserErrors.report(translate("fichier.illisible"), e)
                null
            }
        }
    }

    /**
     * Fait choisir plusieurs fichiers JSON, ou des dossiers (tous leurs .json, sans sous-dossiers) ; null si
     * l'utilisateur annule.
     */
    suspend fun choisirPlusieursJson(): List<File>? {
        val choisis = runSwingDialog {
            JFileChooser().run {
                dialogTitle = translate("fichier.importerJsons")
                fileFilter = FileNameExtensionFilter(translate("fichier.typeJson"), "json")
                isMultiSelectionEnabled = true
                fileSelectionMode = JFileChooser.FILES_AND_DIRECTORIES
                applyLastDirectory(this)
                if (showOpenDialog(null) != JFileChooser.APPROVE_OPTION) null
                else selectedFiles.toList().ifEmpty { listOfNotNull(selectedFile) }
            }
        } ?: return null
        return withContext(AppDispatchers.IO) {
            choisis.flatMap { f ->
                if (!f.isDirectory) return@flatMap listOf(f)
                f.listFiles { x -> x.isFile && x.name.endsWith(".json", ignoreCase = true) }
                    .orEmpty().sortedBy { it.name }
            }
        }
    }

    /** Nom proposé : sans caractère interdit dans un nom de fichier (« 23/12/2026 » désignerait des dossiers). */
    internal fun nomPropose(nom: String, extension: String): String {
        val propre = nom.map { if (it in "\\/:*?\"<>|" || it.isISOControl()) '-' else it }.joinToString("").trim()
        return avecExtension(propre.ifEmpty { "vetnutri" }, extension)
    }

    internal fun avecExtension(nom: String, extension: String): String =
        if (nom.endsWith(".$extension", ignoreCase = true)) nom else "$nom.$extension"

    /**
     * « Enregistrer sous » : confirme avant de remplacer un fichier, et dit un échec d'écriture, à ne pas confondre
     * avec une annulation. Vrai si le fichier est écrit.
     */
    suspend fun enregistrer(
        titre: String, nom: String, extension: String, description: String, ecriture: (File) -> Unit
    ): Boolean {
        val fichier = runSwingDialog { choisirDestination(titre, nom, extension, description) } ?: return false
        return withContext(AppDispatchers.IO) { ecrire(fichier, ecriture) }
    }

    /** Enregistre un JSON à l'endroit choisi. */
    suspend fun enregistrerJson(nom: String, ecriture: (File) -> Unit): Boolean =
        enregistrer(translate("fichier.exporterJson"), nom, "json", translate("fichier.typeJson"), ecriture)

    /**
     * Même choix, sans écrire, sur l'EDT : null si l'utilisateur annule. [parent] : fenêtre au-dessus de laquelle
     * s'ouvrir.
     */
    internal fun choisirDestination(
        titre: String, nom: String, extension: String, description: String, parent: Component? = null
    ): File? {
        val selecteur = object : JFileChooser() {
            fun cible(): File = selectedFile.let { File(it.parentFile, avecExtension(it.name, extension)) }

            override fun approveSelection() {
                if (cible().exists()) {
                    val reponse = JOptionPane.showConfirmDialog(
                        this, translate("fichier.remplacer", cible().name), titre, JOptionPane.YES_NO_OPTION
                    )
                    if (reponse != JOptionPane.YES_OPTION) return
                }
                super.approveSelection()
            }
        }
        selecteur.dialogTitle = titre
        selecteur.fileFilter = FileNameExtensionFilter(description, extension)
        applyLastDirectory(selecteur)
        selecteur.selectedFile = File(nomPropose(nom, extension))
        return if (selecteur.showSaveDialog(parent) == JFileChooser.APPROVE_OPTION) selecteur.cible() else null
    }

    internal fun ecrire(fichier: File, ecriture: (File) -> Unit): Boolean = try {
        ecriture(fichier)
        rememberDirectory(fichier)
        true
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        UserErrors.report(translate("fichier.ecritureImpossible", fichier.name, e.messageLisible()), e)
        false
    }
}
