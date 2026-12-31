package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.MigrationCounts
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.MigrationResult
import java.io.File
import kotlinx.coroutines.withContext

private const val BASE_ANIMAUX = "Data-Anim.db"
private const val BASE_ALIMENTS = "Data-Food.db"

/** Recherche du dossier de données de VetNutri 2. */
object LegacyV2Detector {
    /** Premier dossier de données trouvé aux emplacements habituels ; null si aucun n'en est un. */
    fun findDbFolder(): String? {
        val home = System.getProperty("user.home") ?: return null
        val appdata = System.getenv("APPDATA").orEmpty()
        return listOfNotNull(
            "db", "../db", "$home/VetNutri2/db", "$home/VetNutri/db", "$home/vetnutri-2-final/db",
            "$home/Documents/VetNutri2/db", "$home/Documents/VetNutri/db", "$home/Desktop/VetNutri2/db",
            "$appdata/VetNutri2/db".takeIf { appdata.isNotBlank() }, "C:/Program Files/VetNutri2/db", "C:/VetNutri2/db"
        ).map(::File).firstOrNull(::isV2DbFolder)?.absolutePath
    }

    fun isV2DbFolder(folder: File): Boolean = folder.isDirectory && File(folder, BASE_ANIMAUX).exists()
}

/** Compte ce que contient l'ancienne base du dossier [dbFolderPath], sans rien écrire. */
suspend fun previewV2Migration(dbFolderPath: String): MigrationCounts = withContext(AppDispatchers.IO) {
    val dossier = File(dbFolderPath)
    val fichierReferentiels = fichierDesReferentiels(dossier)
    AppLog.d(JOURNAL_V2, "Dossier : $dbFolderPath ; référentiels : ${fichierReferentiels?.name}")
    var comptes = MigrationCounts()
    File(dossier, BASE_ANIMAUX).siPresent()?.let(::BaseV2)?.use { v2 ->
        comptes = comptes.copy(
            animals = v2.compter("ANIMALS"), consultations = v2.compter("CONSULTATIONS"),
            rations = v2.compter("RATION"), weights = v2.compter("Weight")
        )
    }
    File(dossier, BASE_ALIMENTS).siPresent()?.let(::BaseV2)?.use { v2 ->
        comptes = comptes.copy(foods = v2.compter("FOOD", v2.conditionAlimentsDeBase()))
    }
    // Ouvert et lu une première fois pour être choisi : ce fichier est lisible
    fichierReferentiels?.let(::BaseV2)?.use { v2 ->
        comptes = comptes.copy(
            biblioRefs = v2.compter(v2.trouver(TABLES_BIBLIO)),
            equations = v2.compter(v2.trouver(TABLES_EQUATIONS)),
            references = v2.compter(v2.trouver(TABLES_REFERENTIELS))
        )
    }
    comptes
}

/**
 * Reprend dans [appDatabase] les données de VetNutri 2 du dossier [dbFolderPath]. Ce que l'application a déjà n'est
 * pas repris une seconde fois ; une ligne en échec est notée dans les erreurs et n'arrête pas la reprise.
 */
suspend fun runV2Migration(
    dbFolderPath: String,
    appDatabase: AppDatabase,
    onLog: suspend (String) -> Unit
): MigrationResult = withContext(AppDispatchers.IO) {
    val dossier = File(dbFolderPath)
    val fichierReferentiels = fichierDesReferentiels(dossier)
    val referentiels = lireReferentiels(fichierReferentiels)
    val reprise = RepriseV2(appDatabase, onLog)

    if (fichierReferentiels == null) {
        reprise.journal("Aucune base de références trouvée avant import des consultations")
    } else {
        reprise.journal(
            "Base de références utilisée: ${fichierReferentiels.name} " +
                "(${referentiels.nombre} UUID de références préchargés)"
        )
        if (referentiels.nombre > 0) reprise.journal("Exemples UUID références V2: ${referentiels.exemples()}")
    }
    reprise.journal(
        "Traducteur UUID références VetNutri 2 -> VetNutri MP actif: $NOMBRE_UUID_CONNUS correspondances"
    )

    // Les aliments d'abord : les rations les citent
    val liens = reprise.lire(File(dossier, BASE_ALIMENTS)) { ImportAlimentsV2(it, reprise).importer() }.orEmpty()
    reprise.lire(File(dossier, BASE_ANIMAUX)) { ImportAnimauxV2(it, reprise, referentiels).importer() }
    val coefficients = reprise.lire(fichierReferentiels) { v2 ->
        ImportReferentielsV2(v2, reprise).importer(fichierReferentiels?.name.orEmpty())
    }
    if (coefficients == null) {
        reprise.journal("Base de références introuvable dans $dbFolderPath — références non importées")
    }
    reprise.relierBiblios(liens)
    reprise.rattacherConsultations(coefficients.orEmpty())

    if (reprise.erreurs.isNotEmpty()) {
        reprise.journal("${reprise.erreurs.size} erreur(s) rencontrée(s) :")
        reprise.erreurs.forEach { reprise.journal("  • $it") }
    }
    reprise.journal("Migration terminée.")
    MigrationResult(reprise.bilan { it.repris }, reprise.bilan { it.ecartes }, reprise.erreurs)
}

private fun File.siPresent(): File? = takeIf { it.exists() }

/** Ouvre [fichier] pour [importer] ; null s'il n'existe pas. */
private suspend fun <T : Any> RepriseV2.lire(fichier: File?, importer: suspend (BaseV2) -> T): T? {
    val present = fichier?.siPresent() ?: return null
    journal("Lecture de ${present.name}...")
    return BaseV2(present).use { importer(it) }
}

private fun RepriseV2.bilan(nombre: (CompteV2) -> Int) = MigrationCounts(
    animals = nombre(animaux),
    consultations = nombre(consultations),
    rations = nombre(rations),
    weights = nombre(pesees),
    foods = nombre(aliments),
    biblioRefs = nombre(biblios),
    equations = nombre(equations),
    references = nombre(referentiels)
)
