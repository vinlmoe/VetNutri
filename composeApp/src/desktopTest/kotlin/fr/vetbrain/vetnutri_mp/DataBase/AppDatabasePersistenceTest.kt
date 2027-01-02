package fr.vetbrain.vetnutri_mp.DataBase

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Ouverture de la base par [getRoomDatabase], comme à chaque démarrage : les données survivent aux réouvertures, et
 * une base illisible ou impossible à migrer est mise de côté, jamais supprimée, pour repartir d'une base vide.
 */
class AppDatabasePersistenceTest : FichierDeBase() {

    private suspend fun enregistrer(vararg noms: String) = avecLaBase { db ->
        for (nom in noms) db.animalDao().insert(
            AnimalEntity(
                uuid = nom, nom = nom, id = null, specieId = null, ownerName = null, birthdate = null, race = null,
                summary = null
            )
        )
    }

    private suspend fun nombreDAnimaux() = avecLaBase { it.animalDao().getAllAnimals().size }

    @Test
    fun getRoomDatabase_persistsDataAcrossReopenOnSamePath() = runTest {
        enregistrer("Rex")

        val relu = avecLaBase { it.animalDao().getAnimalById("Rex") }
        assertEquals("Rex", assertNotNull(relu, "les données écrites doivent survivre à la réouverture").nom)
    }

    @Test
    fun getRoomDatabase_reopeningHealthyDatabase_neverDestroysExistingData() = runTest {
        enregistrer("Rex", "Milo")

        repeat(3) { assertEquals(2, nombreDAnimaux(), "aucune donnée ne doit être perdue entre deux ouvertures") }
    }

    @Test
    fun getRoomDatabase_backsUpFilesBeforeOpening() = runTest {
        enregistrer("Rex")
        nombreDAnimaux()

        assertTrue(File("$chemin.bak").exists(), "une sauvegarde .bak doit être créée avant toute réouverture")
    }

    /** Aucune migration ne part de la version 16 : l'échec se traite à l'ouverture, pas à la première requête. */
    @Test
    fun getRoomDatabase_failedMigration_setsDatabaseAsideInsteadOfLosingIt() = runTest {
        executerSql(
            "CREATE TABLE MARQUE (valeur TEXT)", "INSERT INTO MARQUE VALUES ('donnees-v16')",
            "PRAGMA user_version = 16"
        )

        assertEquals(0, nombreDAnimaux())

        val ancienne = misDeCote("migration-failed").single()
        val marque = enSql(ancienne.path) { connexion ->
            connexion.prepare("SELECT valeur FROM MARQUE").use { if (it.step()) it.getText(0) else null }
        }
        assertEquals("donnees-v16", marque)
    }

    @Test
    fun getRoomDatabase_corruptedFile_rotatesItInsteadOfDeletingAndOpensCleanDatabase() = runTest {
        base.writeText("not a real sqlite database file")

        assertEquals(0, nombreDAnimaux())
        assertEquals("not a real sqlite database file", misDeCote("corrupt").first().readText())
    }

    @Test
    fun checkIntegrity_returnsTrue_forHealthyDatabase() = runTest {
        enregistrer("Rex")

        assertTrue(avecLaBase { it.checkIntegrity() })
    }
}
