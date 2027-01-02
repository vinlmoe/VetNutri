package fr.vetbrain.vetnutri_mp.Utils

actual val isIosPlatform: Boolean = false
actual val ecranTactile: Boolean = false
actual val isWindowsPlatform: Boolean =
    System.getProperty("os.name", "").startsWith("Windows", ignoreCase = true)
actual val installeeParMicrosoftStore: Boolean get() = paquetDuStore != null

private val DOSSIER_DU_STORE = Regex("""\\WindowsApps\\([^\\_]+)_[^\\]*_([^\\_]+)\\""", RegexOption.IGNORE_CASE)

/** Nom de l'application pour Windows, quand elle vient du Microsoft Store ; null sinon. */
internal val paquetDuStore: String? = familleDuPaquet(System.getProperty("jpackage.app-path"))

/** [lanceur] : chemin de l'exécutable ; le Store le range dans « WindowsApps\nom_version_x64__éditeur ». */
internal fun familleDuPaquet(lanceur: String?): String? =
    DOSSIER_DU_STORE.find(lanceur.orEmpty())?.let { "${it.groupValues[1]}_${it.groupValues[2]}" }
