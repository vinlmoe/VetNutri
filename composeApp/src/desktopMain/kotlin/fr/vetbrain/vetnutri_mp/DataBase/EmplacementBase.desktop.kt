package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.Room
import androidx.room.RoomDatabase
import java.io.File

actual fun getDatabasePath(): String {
    val testDatabaseDir = System.getenv("VETNUTRI_TEST_DATABASE_DIR")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    val dataDir = if (testDatabaseDir != null) {
        File(testDatabaseDir)
    } else {
        // Tout le dossier, à chaque lancement : il contient aussi les sauvegardes, et une installation
        // existante a gardé les droits par défaut
        File(dossierApplication()).let { if (it.isDirectory || it.mkdirs()) restreindreAuCompte(it) }
        File(dossierApplication(), "data")
    }
    if (!dataDir.exists() && dataDir.mkdirs()) restreindreAuCompte(dataDir)
    return File(dataDir, AppDatabase.DATABASE_NAME).absolutePath
}

/**
 * Dossier de l'application (base, sauvegardes, session) lisible par le seul compte du poste : sur un
 * poste partagé, les droits par défaut laissaient les autres comptes le lire. Sans droits POSIX
 * (Windows), le dossier du profil est déjà privé.
 */
internal fun restreindreAuCompte(dossier: File) {
    try {
        val chemin = dossier.toPath()
        if (java.nio.file.FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            java.nio.file.Files.setPosixFilePermissions(
                    chemin, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"))
        }
    } catch (e: java.io.IOException) {
        fr.vetbrain.vetnutri_mp.Utils.AppLog.d("Database", "Droits du dossier de la base inchangés : ${e.message}")
    } catch (e: UnsupportedOperationException) {
        fr.vetbrain.vetnutri_mp.Utils.AppLog.d("Database", "Droits du dossier de la base inchangés : ${e.message}")
    }
}

actual fun getDatabaseBuilder(chemin: String): RoomDatabase.Builder<AppDatabase> =
        Room.databaseBuilder<AppDatabase>(name = chemin)

internal actual fun dossierApplication(): String = "${System.getProperty("user.home")}/.vetnutri_mp"
