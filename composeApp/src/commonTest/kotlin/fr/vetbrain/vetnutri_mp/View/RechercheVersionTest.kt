package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Utils.UpdateChecker.UpdateCheckResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

/** Annonce d'une nouvelle version de l'application, cherchée à côté de l'écran de démarrage. */
class RechercheVersionTest {
    private val nouvelle = UpdateCheckResult(isUpdateAvailable = true, currentVersion = "1.0", newVersion = "1.1")
    private val aucune = nouvelle.copy(isUpdateAvailable = false, newVersion = null)

    private suspend fun apres(resultat: UpdateCheckResult, active: Boolean = true) =
        RechercheVersion(active) { resultat }.also { it.lancer() }

    @Test
    fun versionTrouveeAnnonceeUneFois() = runTest {
        val recherche = apres(nouvelle)
        assertEquals("1.1" to false, recherche.nouvelleVersion?.newVersion to recherche.echouee)
        recherche.fermer()
        assertNull(recherche.nouvelleVersion)
    }

    @Test
    fun rienAnnonceSansNouvelleVersionNiReseauNiRecherche() = runTest {
        assertEquals(null to false, apres(aucune).let { it.nouvelleVersion to it.echouee })
        assertEquals(null to true, apres(aucune.copy(error = "hors ligne")).let { it.nouvelleVersion to it.echouee })
        assertEquals(null to false, apres(nouvelle, active = false).let { it.nouvelleVersion to it.echouee })
    }
}
