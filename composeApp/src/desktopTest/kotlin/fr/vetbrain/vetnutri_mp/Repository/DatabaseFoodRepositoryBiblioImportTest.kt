package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.toApi
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Service.AlimentExcelService
import fr.vetbrain.vetnutri_mp.Service.ExcelFoodService
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** Références bibliographiques des aliments importés (JSON, tableur) : liens écrits, remplacés et relus. */
class DatabaseFoodRepositoryBiblioImportTest {
    private val base = BaseDeTest()
    private val depots = RoomRepositories(base.db)
    private val repository = depots.foodRepository
    private val biblio = base.db.biblioRefDao()

    private val refA = BiblioRef(
        uuid = "a", firstAuthor = "Auteur A", year = 2019, completeRef = "Référence A", comments = "Commentaire A",
        bibtex = "@article{a}", consistent = 1
    )
    private val refB = BiblioRef(
        uuid = "b", firstAuthor = "Auteur B", year = 2022, completeRef = "Référence B", comments = "Commentaire B",
        bibtex = "@article{b}", consistent = 0
    )

    @AfterTest
    fun fermer() = base.close()

    private suspend fun enregistrer(vararg refs: BiblioRef) = refs.forEach { ref ->
        base.inserer(
            "BIBLIO_REFS", "uuid" to ref.uuid, "firstAuthor" to ref.firstAuthor, "year" to ref.year,
            "completeRef" to ref.completeRef, "comments" to ref.comments, "bibtex" to ref.bibtex,
            "consistent" to ref.consistent
        )
    }

    private suspend fun importer(vararg refs: BiblioRef) =
        repository.importFoodsDomain(listOf(AlimentEv(uuid = "food-1", nom = "Test", biblioRefs = refs.toList())))

    private suspend fun liens(aliment: String = "food-1") = base.db.alimentBiblioRefDao().getBiblioRefUuids(aliment)

    @Test
    fun importFoodsDomain_newFoodWithBiblioRefs_persistsJunctions() = runTest {
        enregistrer(refA)
        importer(refA)
        assertEquals(listOf("a"), liens())
    }

    @Test
    fun importFoodsDomain_noBiblioRefs_createsNoJunctionsAndDoesNotThrow() = runTest {
        importer()
        assertTrue(liens().isEmpty())
    }

    @Test
    fun importFoodsDomain_updateWithDifferentBiblioRefs_replacesJunctions() = runTest {
        enregistrer(refA, refB)
        listOf(refA, refB).forEach {
            importer(it)
            assertEquals(listOf(it.uuid), liens())
        }
    }

    @Test
    fun getAllFoods_afterImport_returnsCompleteBiblioRefsForExport() = runTest {
        enregistrer(refA, refB)
        importer(refA, refB)

        val relu = repository.getAllFoods().single()
        assertEquals(listOf(refA, refB), relu.biblioRefs)
        assertEquals(listOf("a", "b"), relu.toApi().biblioRefIds)
    }

    @Test
    fun csvImport_addsUnknownBiblioRefWithoutOverwritingKnownReference() = runTest {
        enregistrer(refA)
        val refADuCsv = refA.copy(firstAuthor = "Auteur du CSV", completeRef = "Ne doit rien écraser")
        val csv = AlimentExcelService().exportToCsv(
            listOf(
                AlimentEv(uuid = "food-from-csv", nom = "Aliment importé", biblioRefs = listOf(refADuCsv, refB))
            )
        )

        val result = ExcelFoodService(repository, depots.biblioRefRepository).importFoodsFromCsv(csv)

        assertTrue(result.success, result.message)
        assertEquals("Référence A", biblio.getBiblioRefById("a")?.completeRef)
        assertEquals("Référence B", biblio.getBiblioRefById("b")?.completeRef)
        assertEquals(setOf("a", "b"), liens("food-from-csv").toSet())
    }
}
