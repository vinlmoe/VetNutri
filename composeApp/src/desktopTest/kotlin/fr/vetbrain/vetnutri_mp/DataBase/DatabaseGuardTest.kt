package fr.vetbrain.vetnutri_mp.DataBase

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Protection des fichiers de base (avec leurs -wal et -shm) : [backupDatabaseFiles] les copie avant l'ouverture,
 * [rotateCorruptDatabaseFiles] et [setAsideDatabaseFiles] les déplacent ; rien n'est jamais supprimé.
 */
class DatabaseGuardTest : FichierDeBase() {

    private fun annexe(suffixe: String) = File("$chemin$suffixe")

    private fun ecrireLesTroisFichiers() {
        base.writeText("main")
        annexe("-wal").writeText("wal-data")
        annexe("-shm").writeText("shm-data")
    }

    /** Remplace la base par une autre, dont la table ANIMALS contient [animaux] lignes. */
    private fun creerBaseAvecAnimaux(animaux: Int) {
        base.delete()
        executerSql(
            "CREATE TABLE ANIMALS (uuid TEXT NOT NULL PRIMARY KEY)",
            *Array(animaux) { "INSERT INTO ANIMALS (uuid) VALUES ('a$it')" }
        )
    }

    private fun animauxDuBak(): Int? = readAnimalCount("$chemin.bak")

    @Test
    fun backupDatabaseFiles_copiesMainDbFile_withoutRemovingOriginal() {
        base.writeText("original-data")

        backupDatabaseFiles(chemin)

        assertTrue(base.exists(), "le fichier original ne doit jamais être supprimé")
        assertEquals("original-data", base.readText())
        assertEquals("original-data", annexe(".bak").readText())
    }

    @Test
    fun backupDatabaseFiles_copiesWalAndShmSidecars_whenPresent() {
        ecrireLesTroisFichiers()

        backupDatabaseFiles(chemin)

        assertEquals("wal-data", annexe("-wal.bak").readText())
        assertEquals("shm-data", annexe("-shm.bak").readText())
    }

    @Test
    fun backupDatabaseFiles_overwritesPreviousBakWithLatestData() {
        creerBaseAvecAnimaux(1)
        backupDatabaseFiles(chemin)
        assertEquals(1, animauxDuBak())

        creerBaseAvecAnimaux(2)
        backupDatabaseFiles(chemin)

        assertEquals(2, animauxDuBak())
    }

    @Test
    fun backupDatabaseFiles_neverReplacesBakWithDatabaseWithoutAnimals() {
        creerBaseAvecAnimaux(3)
        backupDatabaseFiles(chemin)

        // Perte de base : la base courante est vide au démarrage suivant
        creerBaseAvecAnimaux(0)
        backupDatabaseFiles(chemin)
        assertEquals(3, animauxDuBak(), "le .bak contenant des animaux doit être conservé")

        // Base illisible : idem
        base.writeText("not a real sqlite database file")
        backupDatabaseFiles(chemin)
        assertEquals(3, animauxDuBak())
    }

    @Test
    fun setAsideDatabaseFiles_movesFilesWithTag_andNeverDeletes() {
        ecrireLesTroisFichiers()

        assertTrue(setAsideDatabaseFiles(chemin, "reset").isEmpty())

        assertFalse(base.exists())
        assertEquals("main", misDeCote("reset").single().readText())
        assertEquals("wal-data", misDeCote("reset", "-wal").single().readText())
    }

    /** Téléphone et tablette : « Réinitialiser » met la base de côté à l'ouverture suivante, une seule fois. */
    @Test
    fun miseDeCoteDemandee_appliqueeALOuvertureSuivanteSeulement() {
        base.writeText("illisible")
        appliquerMiseDeCoteDemandee(chemin)
        assertTrue(base.exists(), "rien n'a été demandé")

        demanderMiseDeCote(chemin)
        assertTrue(base.exists(), "la base encore ouverte n'est pas touchée")
        appliquerMiseDeCoteDemandee(chemin)
        assertFalse(base.exists())
        assertEquals("illisible", misDeCote("reset").single().readText())

        base.writeText("nouvelle base")
        appliquerMiseDeCoteDemandee(chemin)
        assertEquals("nouvelle base", base.readText())
    }

    @Test
    fun backupDatabaseFiles_missingFiles_doesNotThrowAndCreatesNoBackup() {
        backupDatabaseFiles(chemin)

        for (copie in listOf(".bak", "-wal.bak", "-shm.bak")) assertFalse(annexe(copie).exists(), copie)
    }

    @Test
    fun isDatabaseReadable_missingFile_isValidForFirstLaunch() {
        assertTrue(isDatabaseReadable(chemin))
        assertFalse(base.exists(), "le contrôle ne doit pas créer la base avant Room")
    }

    @Test
    fun isDatabaseReadable_rejectsNonSqliteFile() {
        base.writeText("not a real sqlite database file")

        assertFalse(isDatabaseReadable(chemin))
    }

    @Test
    fun rotateCorruptDatabaseFiles_movesMainFile_leavingOriginalPathFree() {
        base.writeText("corrupt-data")

        rotateCorruptDatabaseFiles(chemin)

        assertFalse(base.exists(), "le chemin principal doit être libéré pour que Room recrée une base vide")
        assertEquals("corrupt-data", misDeCote("corrupt").single().readText())
    }

    @Test
    fun rotateCorruptDatabaseFiles_preservesExistingBakFile() {
        base.writeText("original")
        backupDatabaseFiles(chemin)
        base.writeText("corrupted-after-backup")

        rotateCorruptDatabaseFiles(chemin)

        assertEquals("original", annexe(".bak").readText(), "la dernière sauvegarde saine reste disponible")
    }

    @Test
    fun rotateCorruptDatabaseFiles_movesWalAndShmSidecars() {
        ecrireLesTroisFichiers()

        rotateCorruptDatabaseFiles(chemin)

        for (suffixe in listOf("-wal", "-shm")) {
            assertFalse(annexe(suffixe).exists(), suffixe)
            assertTrue(misDeCote("corrupt", suffixe).isNotEmpty(), suffixe)
        }
    }

    @Test
    fun rotateCorruptDatabaseFiles_missingFiles_doesNotThrow() {
        rotateCorruptDatabaseFiles(chemin)

        assertEquals(emptyList(), dossier.list().orEmpty().toList())
    }
}
