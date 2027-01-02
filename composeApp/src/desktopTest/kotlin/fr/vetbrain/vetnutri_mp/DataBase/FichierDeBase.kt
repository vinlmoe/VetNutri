package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.Room
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest

/** Fichier de base `vetnutri.db` dans un dossier jetable, ouvert comme par l'application ou en SQL brut. */
abstract class FichierDeBase {
    protected val dossier: File = Files.createTempDirectory("vetnutri-base").toFile()
    protected val base = File(dossier, "vetnutri.db")
    protected val chemin: String = base.absolutePath

    @AfterTest
    fun supprimerLeDossier() {
        dossier.deleteRecursively()
    }

    /** Ouvre la base comme au démarrage de l'application (sauvegarde, migrations…), puis la ferme. */
    protected suspend fun <T> avecLaBase(faire: suspend (AppDatabase) -> T): T {
        val ouverte = getRoomDatabase(Room.databaseBuilder<AppDatabase>(name = chemin), chemin)
        return try {
            faire(ouverte)
        } finally {
            ouverte.close()
        }
    }

    protected fun <T> enSql(fichier: String = chemin, faire: (SQLiteConnection) -> T): T =
        BundledSQLiteDriver().open(fichier).use(faire)

    protected fun executerSql(vararg requetes: String, fichier: String = chemin) =
        enSql(fichier) { connexion -> requetes.forEach { connexion.execSQL(it) } }

    /** Fichiers mis de côté sous « vetnutri.db[suffixe].[etiquette].date ». */
    protected fun misDeCote(etiquette: String, suffixe: String = ""): List<File> =
        dossier.listFiles { f -> f.name.startsWith("${base.name}$suffixe.$etiquette.") }.orEmpty().toList()
}
