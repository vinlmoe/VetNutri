package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.DataBase.BiblioRefDao
import fr.vetbrain.vetnutri_mp.DataBase.EquationDao
import fr.vetbrain.vetnutri_mp.DataBase.EquationEntity
import fr.vetbrain.vetnutri_mp.RoomRepositories
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.test.runTest

/**
 * Les dépôts lisent leurs tables dès leur création, sans qu'on les attende : fermer la base à cet instant ne doit ni
 * faire planter SQLite, ni laisser s'échapper l'échec d'une de ces lectures.
 */
class FermetureDepotsTest {

    /** `runTest` échoue si une exception s'échappe d'une coroutine, même lancée ailleurs. */
    @Test
    fun uneBaseSeFermePendantQueSesDepotsLaLisent() = runTest {
        repeat(8) { tour ->
            val db = BaseDeTest().db
            repeat(400) {
                db.equationDao().insertEquation(
                    EquationEntity(
                        "e$it", "Equation $it", "d".repeat(400), "BW*$it", null, "NEED", false, null, "[]", null, false
                    )
                )
            }
            val depots = RoomRepositories(db)
            // Un tour sur deux, la fermeture tombe un peu plus loin dans les lectures
            if (tour % 2 == 1) Thread.sleep(tour.toLong())
            db.fermer()
            assertTrue(db.lectures.isCompleted)
            assertFailsWith<Exception> { depots.equationRepository.getAllEquations() }
        }
    }

    @Test
    fun lePremierChargementEnEchecNeFaitPasEchouerLeReste() = runTest {
        val portee = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val depot = DatabaseBiblioRefRepository(enPanne<BiblioRefDao>(), portee)
        portee.coroutineContext.job.children.toList().joinAll()
        // Celui qui demande une référence ou les équations, lui, apprend l'échec
        assertFailsWith<IllegalStateException> { depot.getBiblioRefById("b1") }
        val equations = DatabaseEquationRepository(enPanne<EquationDao>(), enPanne<BiblioRefDao>())
        assertFailsWith<IllegalStateException> { equations.getAllEquations() }
    }

    private inline fun <reified T> enPanne(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, _, _ ->
            error("base illisible")
        } as T
}
