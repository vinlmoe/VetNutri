package fr.vetbrain.vetnutri_mp.Localization

import fr.vetbrain.vetnutri_mp.Utils.racineDepot
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Lecture des ressources livrées avec l'application. */
class ResourceReaderTest {
    private val lecteur = ResourceReader()
    private val donneesInitiales = "data/vetnutri_export_init.json"

    @Test
    fun laVersionDesDonneesInitialesEstCelleDuFichier() {
        val version = assertNotNull(lecteur.readJsonVersion(donneesInitiales))
        val fichier = File(racineDepot, "composeApp/src/commonMain/resources/$donneesInitiales")
        val debut = fichier.bufferedReader().use { lecture -> lecture.readLine() + lecture.readLine() }
        assertTrue("\"version\": \"$version\"" in debut, "$version ne figure pas dans $debut")
    }

    @Test
    fun unFichierAbsentNaPasDeVersion() = assertNull(lecteur.readJsonVersion("absent.json"))

    @Test
    fun unFichierSansVersionNEnInventePas() = assertNull(lecteur.readJsonVersion("strings_fr.json"))

    @Test
    fun lireUneRessourceAbsenteEchoue() {
        assertFailsWith<IllegalStateException> { lecteur.readResource("absent.json") }
    }

    @Test
    fun lesDonneesInitialesSeDecodent() {
        val donnees = lecteur.readApiEnvelopeOptimized(donneesInitiales)
        assertEquals(lecteur.readJsonVersion(donneesInitiales), donnees.version)
        assertTrue(donnees.foods.isNotEmpty())
    }
}
