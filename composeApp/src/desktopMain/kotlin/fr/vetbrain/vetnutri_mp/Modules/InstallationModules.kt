package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.paquetDuStore
import java.io.File
import java.io.IOException
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit

/** Système de l'ordinateur ; [AUTRE] : Word et PowerPoint n'y existent pas. */
internal enum class Poste { WINDOWS, MAC, AUTRE }

/**
 * Pose les compléments de Word et de PowerPoint là où ces logiciels les chargent d'eux-mêmes, dans le compte de
 * l'utilisateur : aucun droit d'administrateur. Rien n'est écrit dans le registre de Windows.
 */
internal class InstallationModules(
    val poste: Poste = posteActuel(),
    private val maison: File = File(System.getProperty("user.home")),
    private val reglages: File = System.getenv("APPDATA")?.let { File(it) } ?: File(maison, "AppData/Roaming"),
    private val reglagesPrives: File? =
        paquetDuStore?.let { File(maison, "AppData/Local/Packages/$it/LocalCache/Roaming") },
    private val demarrageChoisi: () -> File? = ::dossierDemarrageDuRegistre
) {
    /** Word et PowerPoint existent pour ce système. */
    val disponible: Boolean get() = poste != Poste.AUTRE

    /** Dossier où ce module se charge ; null hors de Windows et de macOS. */
    private fun dossier(module: ModuleOffice): File? = when (poste) {
        Poste.WINDOWS -> when (module) {
            ModuleOffice.POWERPOINT -> File(reglages, "Microsoft/AddIns")
            ModuleOffice.WORD -> demarrageChoisi()
                // « Démarrage » : d'anciennes versions françaises de Word
                ?: File(reglages, "Microsoft/Word/Démarrage").takeIf { it.isDirectory }
                ?: File(reglages, "Microsoft/Word/STARTUP")
        }
        Poste.MAC -> when (module) {
            ModuleOffice.POWERPOINT -> File(maison, "$GROUPE_OFFICE/Add-Ins.localized")
            ModuleOffice.WORD -> File(maison, "$GROUPE_OFFICE/Startup.localized/Word")
        }
        Poste.AUTRE -> null
    }

    /** Script par lequel Office pour Mac atteint le dossier d'échange. */
    private fun script(module: ModuleOffice): File? {
        if (poste != Poste.MAC) return null
        val logiciel = if (module == ModuleOffice.WORD) "Word" else "Powerpoint"
        return File(maison, "Library/Application Scripts/com.microsoft.$logiciel/$SCRIPT")
    }

    /** Fichier où ce module est installé, ou le serait. */
    fun fichier(module: ModuleOffice): File? = dossier(module)?.let { File(it, module.fichier) }

    fun installe(module: ModuleOffice): Boolean = fichier(module)?.isFile == true

    /** Installe, ou met à jour. Office garde le fichier ouvert tant qu'il tourne sous Windows : l'erreur le dit. */
    fun installer(module: ModuleOffice): File {
        val fichier = fichier(module) ?: throw ErreurModule(translate("documents.installation.sansOffice"))
        try {
            script(module)?.let { ecrireSiDifferent(it, ressourceModule(SCRIPT).toByteArray()) }
            ecrireSiDifferent(fichier, module.complement())
        } catch (e: IOException) {
            AppLog.w("Modules", "${module.fichier} non écrit : ${e.message}")
            throw ErreurModule(translate("documents.installation.ouvert", module.nom))
        }
        if (effacerCopieInvisible(fichier)) {
            throw ErreurModule(translate("documents.installation.dossierAbsent", module.nom, fichier.parent))
        }
        return fichier
    }

    /**
     * Vrai si Windows a rangé [fichier] à part, où Office ne le voit pas : il le fait pour une application du
     * Microsoft Store, quand le dossier n'existe pas encore. La copie est effacée, avec les dossiers créés pour elle.
     */
    private fun effacerCopieInvisible(fichier: File): Boolean {
        if (reglagesPrives == null || !fichier.startsWith(reglages)) return false
        val copie = File(reglagesPrives, fichier.relativeTo(reglages).path)
        if (!copie.isFile) return false
        generateSequence(copie) { it.parentFile }.takeWhile { it != reglagesPrives && it.delete() }.count()
        return true
    }

    fun retirer(module: ModuleOffice) {
        val fichier = fichier(module) ?: return
        if (fichier.exists() && !fichier.delete()) {
            throw ErreurModule(translate("documents.installation.ouvert", module.nom))
        }
        script(module)?.delete()
    }

    /** Au démarrage et au changement de langue : les modules déjà installés suivent la version du logiciel. */
    fun mettreAJour() = ModuleOffice.entries.filter { installe(it) }.forEach {
        try {
            installer(it)
        } catch (e: ErreurModule) {
            // Office ouvert : au prochain démarrage du logiciel
            AppLog.d("Modules", e.message.orEmpty())
        }
    }

    companion object {
        const val SCRIPT = "VetNutri.applescript"
        const val STYLE = "vetnutri.sty"
        private const val GROUPE_OFFICE = "Library/Group Containers/UBF8T346G9.Office/User Content.localized"

        fun posteActuel(): Poste {
            val nom = System.getProperty("os.name").lowercase()
            return when {
                nom.startsWith("windows") -> Poste.WINDOWS
                nom.startsWith("mac") -> Poste.MAC
                else -> Poste.AUTRE
            }
        }

        private fun ecrireSiDifferent(fichier: File, contenu: ByteArray) {
            if (fichier.isFile && fichier.readBytes().contentEquals(contenu)) return
            fichier.parentFile.mkdirs()
            fichier.writeBytes(contenu)
        }

        /** Les mêmes fichiers, pour les poser soi-même sur un autre poste ou les confier au service informatique. */
        fun enregistrerDans(dossier: File): List<File> {
            val fichiers = ModuleOffice.entries.map { it.fichier to it.complement() } + listOf(
                STYLE to ressourceModule(STYLE).toByteArray(), SCRIPT to ressourceModule(SCRIPT).toByteArray(),
                "LISEZMOI.txt" to translate("documents.installation.lisezmoi").replace("\n", "\r\n").toByteArray()
            )
            dossier.mkdirs()
            return fichiers.map { (nom, contenu) -> File(dossier, nom).also { it.writeBytes(contenu) } }
        }

        private val VALEUR_DU_REGISTRE = Regex("""STARTUP-PATH\s+REG_\w+\s+(.+)""")
        private val VARIABLE = Regex("%([^%]+)%")

        /**
         * Dossier lu dans la [sortie] de « reg », écrite dans la page de codes de la console : un accent
         * (C:\Users\Zoé) ne se lit bien que dans l'une d'elles.
         */
        internal fun dossierLu(sortie: ByteArray, variable: (String) -> String?): File? =
            listOf("UTF-8", "IBM850", "windows-1252", "IBM437").filter { Charset.isSupported(it) }
                .firstNotNullOfOrNull { page ->
                    VALEUR_DU_REGISTRE.find(sortie.toString(charset(page)))?.groupValues?.get(1)?.trim()
                        ?.replace(VARIABLE) { variable(it.groupValues[1]) ?: it.value }
                        ?.takeIf { '\uFFFD' !in it }?.let { File(it) }?.takeIf { it.isDirectory }
                }

        /**
         * Dossier de démarrage choisi dans les options de Word (Emplacement des fichiers) ; null s'il est resté par
         * défaut.
         */
        private fun dossierDemarrageDuRegistre(): File? = try {
            val cle = "HKCU\\Software\\Microsoft\\Office\\16.0\\Word\\Options"
            val p = ProcessBuilder("reg", "query", cle, "/v", "STARTUP-PATH").redirectErrorStream(true).start()
            val sortie = p.inputStream.use { it.readBytes() }
            if (p.waitFor(5, TimeUnit.SECONDS)) dossierLu(sortie, System::getenv) else null
        } catch (e: IOException) {
            AppLog.d("Modules", "Registre : ${e.message}")
            null
        }
    }
}
