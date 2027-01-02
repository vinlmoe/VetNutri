package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.PlatformFile.PlatformFile
import fr.vetbrain.vetnutri_mp.Repository.AnimalRepository
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository
import fr.vetbrain.vetnutri_mp.Repository.InMemoryAnimalRepository
import fr.vetbrain.vetnutri_mp.Utils.DossierPersonnelDeTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Sauvegardes JSON : aller-retour sans perte, rotation sans fichier orphelin, copie long terme, et rien d'effacé par
 * une restauration ou une base vide. [FileService] écrit sous le dossier personnel, remplacé par un dossier jetable.
 */
class BackupServiceTest {
    private val personnel = DossierPersonnelDeTest()
    private val animaux = InMemoryAnimalRepository()
    private val services = mutableListOf<BackupService>()

    /** Autre instance sur le même dossier : une nouvelle installation, ou un dépôt en panne. */
    private fun service(depot: AnimalRepository = animaux) =
        BackupService(ExportImportRepository(depot), FileService()).also { services += it }

    @AfterTest
    fun terminer() {
        services.forEach { it.cleanup() }
        personnel.close()
    }

    private suspend fun animal(uuid: String, nom: String = "Rex") = animaux.saveAnimal(AnimalEv(uuid = uuid, nom = nom))

    @Test
    fun createBackup_thenRestoreOnFreshRepository_roundTripsAnimalData() = runTest {
        animaux.saveAnimal(AnimalEv(uuid = "a1", nom = "Rex", ownerName = "Jean Dupont"))
        assertEquals(1, service().createBackup().getOrThrow().animalCount)

        val restaures = InMemoryAnimalRepository()
        val restauration = service(restaures)
        assertEquals(1, restauration.restoreBackup(restauration.getAvailableBackups().single()).getOrThrow().animals)
        assertEquals("Rex" to "Jean Dupont", restaures.getAnimalById("a1")?.let { it.nom to it.ownerName })
    }

    @Test
    fun manageBackupRotation_neverExceedsMaxBackupFiles_andLeavesNoOrphanMetadata() = runTest {
        val service = service()
        repeat(13) { i ->
            animal("a$i")
            assertTrue(service.createBackup().isSuccess, "la sauvegarde #$i doit réussir")
        }
        assertEquals(10, service.getAvailableBackups().size, "la rotation garde au plus 10 sauvegardes")
        val (metadonnees, sauvegardes) = File(personnel.dossier, ".vetnutri_mp/backups").list().orEmpty()
            .filter { it.endsWith(".json") }.partition { "_metadata" in it }
        assertEquals(10, sauvegardes.size, "aucune sauvegarde orpheline ne doit rester après rotation")
        assertEquals(10, metadonnees.size, "aucune métadonnée orpheline ne doit rester après rotation")
    }

    @Test
    fun restoreMergesWithoutDeletingNewAnimalsAndKeepsRecoveryBackup() = runTest {
        val service = service()
        animal("a", "Original")
        val original = service.createBackup().getOrThrow()
        animal("a", "Modified")
        animal("b", "New")
        assertTrue(service.restoreBackup(original).isSuccess)
        assertEquals("Original", animaux.getAnimalById("a")?.nom)
        assertEquals("New", animaux.getAnimalById("b")?.nom)
        assertEquals(2, service.getAvailableBackups().single { it.fileName != original.fileName }.animalCount)
    }

    @Test
    fun missingMetadataIsReconstructedFromActualContent() = runTest {
        val service = service()
        repeat(3) { animal("a$it") }
        val sauvegarde = service.createBackup().getOrThrow()
        File(sauvegarde.filePath.replace(".json", "_metadata.json")).delete()
        val relue = service.getAvailableBackups().single()
        assertEquals(
            listOf(3, 0, 0, 0), relue.run { listOf(animalCount, foodCount, equationCount, recipeCount) }
        )
    }

    @Test
    fun malformedBackupDoesNotChangeDataOrCreateRecoveryBackup() = runTest {
        val service = service()
        animal("a", "Keep")
        val sauvegarde = service.createBackup().getOrThrow()
        File(sauvegarde.filePath).writeText("invalid json")
        assertTrue(service.restoreBackup(sauvegarde).isFailure)
        assertEquals("Keep", animaux.getAnimalById("a")?.nom)
        assertEquals(1, service.getAvailableBackups().size)
    }

    @Test
    fun importFailureIsNotReportedAsSuccessfulRestoration() = runTest {
        animal("a")
        val sauvegarde = service().createBackup().getOrThrow()
        val enPanne = service(object : AnimalRepository by InMemoryAnimalRepository() {
            override suspend fun saveAnimal(animal: AnimalEv): Unit = error("write failed")
        })
        val echec = enPanne.restoreBackup(sauvegarde).exceptionOrNull()
        assertTrue("La sauvegarde faite avant reste disponible" in echec?.message.orEmpty(), "$echec")
        assertEquals(2, enPanne.getAvailableBackups().size)
    }

    @Test
    fun failedRecoveryBackupPreventsImport() = runTest {
        animal("a")
        val sauvegarde = service().createBackup().getOrThrow()
        var ecritures = 0
        val illisible = object : AnimalRepository by InMemoryAnimalRepository() {
            override suspend fun getAllAnimals(): List<AnimalEv> = error("read failed")
            override suspend fun saveAnimal(animal: AnimalEv) {
                ecritures++
            }
        }
        assertTrue(service(illisible).restoreBackup(sauvegarde).isFailure)
        assertEquals(0, ecritures)
    }

    @Test
    fun automaticBackupOfEmptyDatabaseKeepsBackupWithAnimals() = runTest {
        animal("a")
        val avecAnimaux = service().createBackup().getOrThrow().fileName

        // Base vidée (perte de base) qui lit le même répertoire de sauvegardes
        val vide = service(InMemoryAnimalRepository())
        assertEquals(avecAnimaux, vide.findLatestBackupWithAnimals()?.fileName)
        repeat(12) { assertTrue(vide.createAutomaticBackup().isFailure) }
        assertEquals(1, vide.getAvailableBackups().size)
        assertEquals(avecAnimaux, vide.findLatestBackupWithAnimals()?.fileName)

        // Une sauvegarde manuelle reste possible
        assertTrue(vide.createBackup().isSuccess)
    }

    @Test
    fun automaticBackupOfEmptyDatabaseWithoutPreviousAnimalsIsCreated() = runTest {
        val service = service()
        assertTrue(service.createAutomaticBackup().isSuccess)
        assertNull(service.findLatestBackupWithAnimals())
    }

    @Test
    fun everyHundredthAutomaticBackupIsKeptLongTermDespiteRotation() = runTest {
        val service = service()
        animal("a")
        suspend fun sauvegarder(fois: Int) = repeat(fois) { assertTrue(service.createAutomaticBackup().isSuccess) }
        suspend fun longTerme() = service.getAvailableBackups().filter { it.isLongTerm }

        sauvegarder(BackupService.LONG_TERM_EVERY - 1)
        assertTrue(longTerme().isEmpty())
        sauvegarder(1)
        val gardee = longTerme().single()
        assertEquals(1, gardee.animalCount)

        // La rotation continue sur les sauvegardes ordinaires sans toucher à la long terme
        sauvegarder(15)
        assertEquals(gardee.fileName, longTerme().single().fileName)
        assertEquals(10, service.getAvailableBackups().count { !it.isLongTerm })
        assertTrue(service.restoreBackup(gardee).isSuccess)
    }

    /** Mémoire d'une base dont [version] change à chaque écriture. */
    private class MemoireFactice : MemoireDeSauvegarde {
        var version: Int? = 1
        private var notee: Pair<String, String>? = null
        override fun etat() = version?.toString()
        override fun copieAJour() = notee?.takeIf { it.first == etat() }?.second
        override fun noter(etat: String, copie: String) {
            notee = etat to copie
        }
    }

    @Test
    fun unchangedDatabaseIsNotBackedUpAgainAtNextLaunch() = runTest {
        val memoire = MemoireFactice()
        fun lancement() = service().also { it.memoire = memoire }
        animal("a")
        assertFalse(service().estDejaSauvegardee(), "sans mémoire, la base est toujours sauvegardée")
        assertFalse(lancement().estDejaSauvegardee(), "aucune sauvegarde faite")
        val sauvegarde = lancement().createAutomaticBackup().getOrThrow()
        assertTrue(lancement().estDejaSauvegardee())

        memoire.version = 2
        assertFalse(lancement().estDejaSauvegardee(), "base modifiée")
        memoire.version = null
        assertFalse(lancement().estDejaSauvegardee(), "état inconnu")
        memoire.version = 1
        assertTrue(lancement().estDejaSauvegardee())
        memoire.noter("1", "0.0.1 ${sauvegarde.fileName}")
        assertFalse(lancement().estDejaSauvegardee(), "sauvegarde d'une autre version de l'application")
        lancement().createAutomaticBackup().getOrThrow().let { File(it.filePath).delete() }
        assertFalse(lancement().estDejaSauvegardee(), "sauvegarde supprimée depuis")
    }

    @Test
    fun writeDuringBackupIsNotForgotten() = runTest {
        val memoire = MemoireFactice()
        animal("a")
        val ecritPendantLExport = object : AnimalRepository by animaux {
            override suspend fun getAllAnimals(): List<AnimalEv> = animaux.getAllAnimals().also { memoire.version = 2 }
        }
        val service = service(ecritPendantLExport).also { it.memoire = memoire }
        assertTrue(service.createAutomaticBackup().isSuccess)
        assertFalse(service.estDejaSauvegardee())
    }

    @Test
    fun missingSourceMoveIsFailure() = runTest {
        val (absent, destination) = listOf("missing", "destination")
            .map { PlatformFile(File(personnel.dossier, it).path) }
        assertTrue(FileService().moveFile(absent, destination).isFailure)
    }
}
