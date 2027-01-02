package fr.vetbrain.vetnutri_mp.DataBase

import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toEntity
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

/**
 * Copies évitées au lancement quand la base n'a pas changé ([TemoinDeCopie]) : la base d'un utilisateur ne doit
 * jamais passer pour déjà copiée alors qu'une écriture manque à la copie.
 */
class TemoinDeCopieTest : FichierDeBase() {
    private val bak = File("$chemin.bak")

    private fun creerAnimaux() = executerSql(
        "CREATE TABLE ANIMALS (uuid TEXT NOT NULL PRIMARY KEY)", "INSERT INTO ANIMALS VALUES ('a1')"
    )

    /** Marque le .bak par sa date : une copie refaite la change. */
    private fun recopie(): Boolean {
        val avant = bak.lastModified()
        Thread.sleep(5)
        backupDatabaseFiles(chemin)
        return bak.lastModified() != avant
    }

    @Test
    fun bak_nEstRefaitQuApresUneEcriture() {
        creerAnimaux()
        backupDatabaseFiles(chemin)
        assertEquals(false, recopie(), "base inchangée")

        executerSql("UPDATE ANIMALS SET uuid = 'a2'")
        assertEquals(true, recopie(), "même taille, contenu différent")
        assertEquals("a2", enSql("$chemin.bak") { c ->
            c.prepare("SELECT uuid FROM ANIMALS").use { it.step(); it.getText(0) }
        })
        assertEquals(false, recopie())
    }

    @Test
    fun bak_estRefaitSIlAEteRemplaceOuSupprime() {
        creerAnimaux()
        backupDatabaseFiles(chemin)
        bak.writeText("autre fichier")
        assertEquals(true, recopie())
        assertEquals(1, readAnimalCount("$chemin.bak"))
        bak.delete()
        assertEquals(true, recopie())
    }

    /** Ouvre la base comme au lancement et rend la copie que le témoin dit à jour. */
    private suspend fun auLancement(faire: suspend (AppDatabase) -> Unit = {}): String? = avecLaBase { db ->
        val memoire = assertNotNull(db.memoireDeSauvegarde)
        memoire.copieAJour().also { faire(db) }
    }

    private fun noter(db: AppDatabase) = db.memoireDeSauvegarde!!.run { noter(assertNotNull(etat()), "copie") }

    @Test
    fun sauvegarde_resteAJourDUnLancementALAutreTantQueRienNEstEcrit() = runTest {
        assertNull(auLancement { db ->
            db.animalDao().insert(AnimalEv(uuid = "a1", nom = "Rex").toEntity())
            noter(db)
            assertEquals("copie", db.memoireDeSauvegarde?.copieAJour())
        })
        // La fermeture a versé le WAL dans la base : au doute, la première copie est refaite
        auLancement(::noter)
        repeat(3) { assertEquals("copie", auLancement(), "lancement ${it + 1}") }
    }

    /** L'application quitte sans fermer la base : son WAL reste plein, et c'est le lancement suivant qui le verse. */
    @Test
    fun sauvegarde_resteAJourApresUnArretQuiLaisseLeWal() = runTest {
        val copie = File(dossier, "arret").apply { mkdir() }
        avecLaBase { db ->
            db.animalDao().insert(AnimalEv(uuid = "a1", nom = "Rex").toEntity())
            noter(db)
            dossier.listFiles { f -> f.isFile }.orEmpty().forEach { f ->
                f.copyTo(File(copie, f.name)).setLastModified(f.lastModified())
            }
        }
        dossier.listFiles { f -> f.isFile }.orEmpty().forEach { it.delete() }
        copie.listFiles().orEmpty().forEach { f ->
            f.copyTo(File(dossier, f.name)).setLastModified(f.lastModified())
        }
        assertEquals(true, File("$chemin-wal").length() > 0, "le WAL doit être plein")

        repeat(3) { assertEquals("copie", auLancement(), "lancement ${it + 1}") }
        assertEquals(1, avecLaBase { it.animalDao().getAnimalsCount() })
    }

    @Test
    fun sauvegarde_nEstPlusAJourApresUneEcriture() = runTest {
        auLancement()
        auLancement(::noter)
        assertEquals("copie", auLancement { db ->
            db.animalDao().insert(AnimalEv(uuid = "a1", nom = "Rex").toEntity())
            assertNull(db.memoireDeSauvegarde?.copieAJour(), "écriture par l'application")
        })
        assertNull(auLancement())

        auLancement(::noter)
        executerSql("DELETE FROM ANIMALS")
        assertNull(auLancement(), "écriture par un autre programme")

        auLancement(::noter)
        setAsideDatabaseFiles(chemin, "reset")
        assertNull(auLancement(), "base neuve à la place de l'ancienne")
    }
}
