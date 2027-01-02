package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking

/** Dossier `composeApp` du dépôt. */
val moduleComposeApp: File get() = File(racineDepot, "composeApp")

/** Dossier personnel jetable jusqu'à [close] : préférences, sauvegardes et caches de l'application s'y écrivent. */
class DossierPersonnelDeTest : AutoCloseable {
    private val ancien = System.getProperty("user.home")
    val dossier: File = Files.createTempDirectory("vetnutri-essai").toFile()

    init {
        System.setProperty("user.home", dossier.absolutePath)
    }

    override fun close() {
        System.setProperty("user.home", ancien)
        dossier.deleteRecursively()
    }
}

/** Exécute [faire] avec les dépôts de l'application sur une base en mémoire vide, fermée ensuite. */
fun <T> avecDepots(faire: suspend (RoomRepositories, AppDatabase) -> T): T = runBlocking {
    BaseDeTest().use { faire(RoomRepositories(it.db), it.db) }
}
