package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Repository.InMemoryEquationRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

/** Équations gardées en mémoire le temps d'une analyse. */
class EquationsMemoriseesTest {

    /** Compte les lectures par identifiant. */
    private class Compteur(private val depot: EquationSource) : EquationSource by depot {
        var lectures = 0

        override suspend fun getEquationById(uuid: String): Equation? {
            lectures++
            return depot.getEquationById(uuid)
        }
    }

    @Test
    fun uneLectureParEquation_memeAbsente() = runTest {
        val depot = InMemoryEquationRepository()
        depot.saveEquation(Equation(uuid = "a", equationScript = "FIBRETOT"))
        val source = Compteur(depot)
        val equations = EquationsMemorisees(source)

        repeat(50) { assertEquals("FIBRETOT", equations.getEquationById("a")?.equationScript) }
        repeat(50) { assertNull(equations.getEquationById("absente")) }

        assertEquals(2, source.lectures)
    }
}
