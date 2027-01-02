package fr.vetbrain.vetnutri_mp.Outils

import fr.vetbrain.vetnutri_mp.Data.DonneesInitiales
import fr.vetbrain.vetnutri_mp.Utils.exigerLeDossier
import fr.vetbrain.vetnutri_mp.Utils.moduleComposeApp
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.runTest

/**
 * Le paquet R lit des fichiers écrits par l'application : dictionnaires, base d'exemple, résultats attendus, commandes
 * LaTeX. Un calcul, un nutriment ou une traduction changé ici doit y arriver.
 */
class ExportPaquetRTest {

    private val duDepot = File(moduleComposeApp.parentFile, "vetnutriR/inst/extdata")
    private val dossier: File = Files.createTempDirectory("export-paquet-r").toFile()

    @AfterTest
    fun nettoyer() {
        dossier.deleteRecursively()
    }

    @Test
    fun lesFichiersDuPaquetRSontCeuxDeLApplication() = runTest(timeout = 5.minutes) {
        val fichiers = ExportPaquetR.export(DonneesInitiales.fichier, dossier)
            .map { it.relativeTo(dossier).invariantSeparatorsPath }
        assertTrue(fichiers.size > 10, "Fichiers attendus : dictionnaires, base et résultats")
        exigerLeDossier("vetnutriR")
        val anciens = listOf("dictionnaires", "exemple", "latex").flatMap { sous ->
            File(duDepot, sous).listFiles().orEmpty().map { "$sous/${it.name}" }
        }
        assertEquals(fichiers.sorted(), anciens.sorted(), "Fichiers de vetnutriR/inst/extdata")
        val differents = fichiers.filter { nom ->
            File(dossier, nom).readText().lines() != File(duDepot, nom).readText().lines()
        }
        assertTrue(
            differents.isEmpty(),
            "Fichiers du paquet R à refaire (./gradlew :composeApp:exportPaquetR, puis les tests R) : $differents"
        )
    }
}
