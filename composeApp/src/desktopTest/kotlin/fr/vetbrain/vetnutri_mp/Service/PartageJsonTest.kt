package fr.vetbrain.vetnutri_mp.Service

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest

/** Nouveaux essais du client de partage. */
class PartageJsonTest {
    /** Nombre d'appels faits au serveur quand il répond toujours [statut]. */
    private fun appels(statut: HttpStatusCode): Int {
        var nombre = 0
        val client = HttpClient(MockEngine { nombre++; respond("", statut) }) { configurerPartage() }
        runTest { client.get("https://exemple.test/") }
        return nombre
    }

    @Test
    fun uneErreurPassagereDuServeurEstReessayee() {
        assertEquals(3, appels(HttpStatusCode.ServiceUnavailable))
        assertEquals(3, appels(HttpStatusCode.TooManyRequests))
    }

    @Test
    fun uneReponseDefinitiveNEstPasRedemandee() {
        assertEquals(1, appels(HttpStatusCode.OK))
        assertEquals(1, appels(HttpStatusCode.NotFound))
    }
}
