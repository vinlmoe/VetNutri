package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.toApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Import de fiches : décompte, échec partiel signalé et annulation transmise. */
class ExportImportFailureTest {

    private val envelope = ApiEnvelope(
        "2.0.0", 0, listOf(AnimalEv(uuid = "one", nom = "Rex").toApi(), AnimalEv(uuid = "two", nom = "Milo").toApi())
    )

    private val backing = InMemoryAnimalRepository()

    @Test
    fun countsEverySuccessfullyImportedAnimal() = runTest {
        val counts = ExportImportRepository(backing).importAll(envelope)
        assertEquals(2, counts.animals)
        assertEquals(0, counts.errorCount)
        assertEquals(2, backing.getAllAnimals().size)
    }

    @Test
    fun partialFailureIsVisibleWithoutListener() = runTest {
        val failing = object : AnimalRepository by backing {
            override suspend fun saveAnimal(animal: AnimalEv) {
                if (animal.uuid == "two") error("write failed")
                backing.saveAnimal(animal)
            }
        }
        val counts = ExportImportRepository(failing).importAll(envelope)
        assertEquals(1, counts.animals)
        assertEquals(1, counts.errorCount)
        assertFailsWith<IllegalStateException> { counts.requireComplete() }
        assertNotNull(backing.getAnimalById("one"))
        assertNull(backing.getAnimalById("two"))
    }

    @Test
    fun cancellationIsNotConvertedIntoImportSuccess() = runTest {
        val cancelled = object : AnimalRepository by backing {
            override suspend fun saveAnimal(animal: AnimalEv): Unit = throw CancellationException("cancelled")
        }
        assertFailsWith<CancellationException> { ExportImportRepository(cancelled).importAll(envelope) }
    }
}
