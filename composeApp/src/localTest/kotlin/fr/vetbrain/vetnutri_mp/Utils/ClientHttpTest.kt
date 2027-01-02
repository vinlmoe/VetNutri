package fr.vetbrain.vetnutri_mp.Utils

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondRedirect
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Redirections suivies par les lectures ponctuelles : jamais de https vers http. */
class ClientHttpTest {
    private val demandees = mutableListOf<String>()

    private suspend fun lireDepuis(redirection: String): String {
        val client = HttpClient(
            MockEngine { requete ->
                demandees += "${requete.url}"
                if (demandees.size == 1) respondRedirect(redirection) else respond("contenu")
            },
            lecturesPonctuelles
        )
        return client.lireTexte("https://exemple.fr/version.xml", "test")
    }

    @Test
    fun uneRedirectionSecuriseeEstSuivie() = runTest {
        assertEquals("contenu", lireDepuis("https://exemple.fr/ailleurs.xml"))
    }

    @Test
    fun uneRedirectionNonSecuriseeEstRefusee() = runTest {
        assertFailsWith<UpdateException> { lireDepuis("http://exemple.fr/ailleurs.xml") }
        assertEquals(listOf("https://exemple.fr/version.xml"), demandees)
    }
}
