package fr.vetbrain.vetnutri_mp.DataBase

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlin.time.Clock
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM

private val DB_EXTENSIONS = listOf("", "-wal", "-shm")

/**
 * Applique [operation] à chaque fichier présent de la base [dbPath] (base, WAL, SHM), avec son suffixe.
 * Retourne les fichiers pour lesquels elle a échoué ; les autres sont traités quand même.
 */
private fun pourChaqueFichier(
        dbPath: String,
        operation: FileSystem.(source: Path, suffixe: String) -> Unit
): List<String> {
    val fs = FileSystem.SYSTEM
    return DB_EXTENSIONS.mapNotNull { suffixe ->
        val source = "$dbPath$suffixe".toPath()
        try {
            if (fs.exists(source)) fs.operation(source, suffixe)
            null
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w("DatabaseGuard", "Fichier de base non traité ($source) : ${e.message}")
            source.toString()
        }
    }
}

/** Entier rendu par [sql] sur un fichier de base, lu sans Room ; null si le fichier manque ou ne se lit pas. */
private fun lireEntier(dbPath: String, sql: String): Int? {
    if (!FileSystem.SYSTEM.exists(dbPath.toPath())) return null
    return lireOuNull("DatabaseGuard", "Lecture directe de la base impossible ($sql)") {
        BundledSQLiteDriver().open(dbPath).use { connection ->
            connection.prepare(sql).use { if (it.step()) it.getLong(0).toInt() else null }
        }
    }
}

/**
 * Copie les fichiers de la base en .bak au démarrage, avant que Room ne l'ouvre et ne la migre ; une base restée
 * telle quelle depuis la copie précédente n'est pas recopiée.
 *
 * Un .bak existant n'est jamais remplacé par une base sans animaux (vide, ou illisible) : après une
 * perte de base, le démarrage suivant écraserait sinon la dernière copie utile.
 */
fun backupDatabaseFiles(dbPath: String) {
    if (FileSystem.SYSTEM.exists("$dbPath.bak".toPath()) && (readAnimalCount(dbPath) ?: 0) == 0) return
    val temoin = TemoinDuBak(dbPath)
    if (temoin.aJour()) return
    val echecs = pourChaqueFichier(dbPath) { source, suffixe -> copy(source, "$dbPath$suffixe.bak".toPath()) }
    if (echecs.isEmpty()) temoin.noter()
}

/**
 * Vrai si le fichier s'ouvre en SQLite, ou n'existe pas encore. Room n'ouvre la base qu'à la première
 * requête : sans ce contrôle, une corruption n'apparaîtrait qu'au premier appel d'un DAO.
 */
fun isDatabaseReadable(dbPath: String): Boolean =
        !FileSystem.SYSTEM.exists(dbPath.toPath()) || lireEntier(dbPath, "PRAGMA schema_version") != null

/** Met de côté une base corrompue : Room en crée une vide, le .bak reste disponible. */
fun rotateCorruptDatabaseFiles(dbPath: String) {
    setAsideDatabaseFiles(dbPath, "corrupt")
}

/**
 * Déplace les fichiers de la base vers `<fichier>.<tag>.<epoch>`, sans jamais les supprimer. Retourne
 * les chemins qui n'ont pas pu être déplacés.
 */
fun setAsideDatabaseFiles(dbPath: String, tag: String): List<String> {
    val epoch = Clock.System.now().epochSeconds
    return pourChaqueFichier(dbPath) { source, suffixe -> atomicMove(source, "$dbPath$suffixe.$tag.$epoch".toPath()) }
}

/** Fichier dont la présence demande de mettre la base de côté à la prochaine ouverture. */
private fun demandeDeMiseDeCote(dbPath: String) = "$dbPath.reset-demande".toPath()

/**
 * Android et iOS : l'application ne peut pas se relancer elle-même et la base est encore ouverte ;
 * elle sera mise de côté à la prochaine ouverture ([appliquerMiseDeCoteDemandee]).
 */
fun demanderMiseDeCote(dbPath: String) {
    FileSystem.SYSTEM.write(demandeDeMiseDeCote(dbPath)) { writeUtf8("reset") }
}

/** Met la base de côté si [demanderMiseDeCote] l'a demandé ; la demande ne vaut qu'une fois. */
fun appliquerMiseDeCoteDemandee(dbPath: String) {
    val demande = demandeDeMiseDeCote(dbPath)
    if (!FileSystem.SYSTEM.exists(demande)) return
    if (setAsideDatabaseFiles(dbPath, "reset").isEmpty()) FileSystem.SYSTEM.delete(demande)
}

/** Nombre d'animaux d'un fichier de base ; null s'il n'existe pas, est illisible ou n'a pas de table ANIMALS. */
fun readAnimalCount(dbPath: String): Int? = lireEntier(dbPath, "SELECT COUNT(*) FROM ANIMALS")

/** Version de schéma d'un fichier de base (écrite par Room) ; null s'il n'existe pas ou n'est pas lisible. */
fun readDatabaseVersion(dbPath: String): Int? = lireEntier(dbPath, "PRAGMA user_version")

/** Chemin d'une base mise de côté pour une version de schéma donnée. */
fun parkedDatabasePath(dbPath: String, version: Int): String = "$dbPath.v$version"

/** Déplace les fichiers de la base [from] vers [to] ; une cible existante est renommée, jamais supprimée. */
private fun moveDatabaseFiles(from: String, to: String) {
    val epoch = Clock.System.now().epochSeconds
    pourChaqueFichier(from) { source, suffixe ->
        val cible = "$to$suffixe".toPath()
        if (exists(cible)) atomicMove(cible, "$to$suffixe.old.$epoch".toPath())
        atomicMove(source, cible)
    }
}

/**
 * Protège les données quand une application plus ancienne ouvre une base créée par une version plus
 * récente (Room ne rétrograde pas un schéma) : chaque version retrouve sa propre base, rien n'est
 * supprimé.
 *
 * - Base plus récente que l'application : mise de côté sous `<db>.v<N>`.
 * - Base mise de côté pour la version de l'application (`<db>.v<app>`) alors que la base courante est
 *   absente ou plus ancienne : restaurée, la base courante étant mise de côté à son tour.
 *
 * Retourne un message décrivant l'opération, ou null si rien n'a été fait.
 */
fun protectDatabaseAgainstVersionChange(dbPath: String, appVersion: Int): String? {
    val fs = FileSystem.SYSTEM
    val current = readDatabaseVersion(dbPath)
    val parkedForApp = parkedDatabasePath(dbPath, appVersion)
    val hasParkedForApp = fs.exists(parkedForApp.toPath())

    return when {
        current != null && current > appVersion -> {
            moveDatabaseFiles(dbPath, parkedDatabasePath(dbPath, current))
            if (hasParkedForApp) moveDatabaseFiles(parkedForApp, dbPath)
            "Base de version $current mise de côté (${parkedDatabasePath(dbPath, current)})" +
                    if (hasParkedForApp) " ; base de version $appVersion restaurée" else ""
        }
        hasParkedForApp && (current == null || current < appVersion) -> {
            if (current != null) moveDatabaseFiles(dbPath, parkedDatabasePath(dbPath, current))
            moveDatabaseFiles(parkedForApp, dbPath)
            "Base de version $appVersion restaurée" +
                    if (current != null) " ; base de version $current mise de côté" else ""
        }
        else -> null
    }
}
