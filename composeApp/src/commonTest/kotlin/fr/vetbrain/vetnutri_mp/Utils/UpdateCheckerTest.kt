package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

/** Nouvelle version annoncée par le site VetNutri (`GET /downloads`). */
class UpdateCheckerTest {
    private val adresses = mutableListOf<String>()

    private suspend fun chercher(reponse: () -> String) =
        UpdateChecker { adresse -> reponse().also { adresses += adresse } }.checkForUpdate("3.4.4")

    @Test
    fun versionPlusRecente_annonceeAvecLaPageDuSite() = runTest {
        val resultat = chercher { """{"version":"3.4.10","latest":"https://github.com/x","googlePlay":null}""" }
        assertEquals(true to "3.4.10", resultat.isUpdateAvailable to resultat.newVersion)
        assertEquals("https://vetnutri.fr/telecharger", resultat.downloadUrl)
        assertEquals(listOf("https://vetnutri.fr/api/v1/downloads"), adresses)
    }

    /** Même version, plus ancienne (magasins servis avant le site), ou serveur qui ne l'annonce pas encore. */
    @Test
    fun rienAAnnoncer_sansErreur() = runTest {
        for (champ in listOf("\"version\":\"3.4.4\",", "\"version\":\"3.4.3\",", "\"version\":null,", "")) {
            val resultat = chercher { """{$champ"latest":null}""" }
            assertEquals(false to null, resultat.isUpdateAvailable to resultat.newVersion, champ)
            assertNull(resultat.error, champ)
        }
    }

    @Test
    fun siteInjoignableOuReponseIllisible_rechercheEchouee() = runTest {
        for (reponse in listOf({ throw UpdateException("hors ligne") }, { "<html>Maintenance</html>" })) {
            val resultat = chercher(reponse)
            assertEquals(false to null, resultat.isUpdateAvailable to resultat.newVersion)
            assertNotNull(resultat.error)
        }
    }
}
