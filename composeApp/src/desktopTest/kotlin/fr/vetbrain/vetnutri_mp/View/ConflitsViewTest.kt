package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.BaseDeTest
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Sync.MemoireSessionStore
import fr.vetbrain.vetnutri_mp.Sync.SyncManager
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Bandeau et écran des modifications faites en même temps, sur les données d'une vraie synchronisation : ce que
 * l'utilisateur lit, et ce que ses boutons font.
 */
@OptIn(ExperimentalTestApi::class)
class ConflitsViewTest {
    private val serveur = FauxServeur()
    private val base = BaseDeTest()
    private val scope = CoroutineScope(SupervisorJob())
    private val dossier = Files.createTempDirectory("vetnutri-conflits").toFile()
    private val manager = SyncManager(
        base.store, MemoireSessionStore(), serveur::client, scope, antiRebondMs = 60_000,
        dossierTemporaire = dossier.path
    )

    @AfterTest
    fun fermer() {
        manager.arreter()
        base.fermerApres(scope)
        dossier.deleteRecursively()
    }

    /** Modifie une ligne du serveur, comme depuis un autre appareil. */
    private fun ailleurs(table: String, cle: String, vararg valeurs: Pair<String, JsonPrimitive>) {
        val ligne = assertNotNull(serveur.ligne(table, """["$cle"]"""), "$table $cle").row
        serveur.ecrireDirectement(table, JsonObject(ligne + valeurs))
    }

    /** Observation, poids et ration modifiés des deux côtés. */
    private fun preparer() = runBlocking {
        base.aliment("croquettes", "Croquettes adulte")
        base.aliment("huile", "Huile de colza")
        base.animalAvecRation("an-1", "co-1", "ra-1", "croquettes")
        base.inserer(
            "ALIMENTS", "uuid" to "ra-1-l2", "refAlimUnif" to "huile", "refRation" to "ra-1", "quantity" to 5.0
        )
        base.executer("UPDATE CONSULTATIONS SET date = '2026-12-01', observation = 'Bon état' WHERE uuid = 'co-1'")
        manager.definirServeur("http://localhost:8080")
        manager.connecter("veto@test.invalid", "secret")
        manager.choisirEspace("ws-1")
        manager.envoyerDonneesLocales().join()
        serveur.auteur = "u-2"
        ailleurs(
            "CONSULTATIONS", "co-1", "observation" to JsonPrimitive("Pelage terne depuis un mois"),
            "weight" to JsonPrimitive(12.9)
        )
        ailleurs("ALIMENTS", "ra-1-l1", "quantity" to JsonPrimitive(90.0))
        serveur.auteur = "u-1"
        base.executer(
            "UPDATE CONSULTATIONS SET observation = 'Prurit léger, à revoir', weight = 13.2 WHERE uuid = 'co-1'"
        )
        base.executer("UPDATE ALIMENTS SET quantity = 120 WHERE uuid = 'ra-1-l1'")
        manager.synchroniserMaintenant().join()
        assertEquals(2, manager.etat.value.conflitsADecider)
    }

    private fun essai(largeur: Int, hauteur: Int, bloc: ComposeUiTest.() -> Unit) {
        preparer()
        runDesktopComposeUiTest(largeur, hauteur) {
            setContent {
                VetNutriTheme {
                    Column(Modifier.fillMaxSize().background(Color.White)) {
                        BandeauConflits(manager)
                        Box(Modifier.weight(1f))
                    }
                }
            }
            onNodeWithText(translate("sync.conflits.bandeau.plusieurs", "2")).assertExists()
            onNodeWithText(translate("sync.conflits.choisir")).performClick()
            attendreTexte(translate("sync.conflits.reprendreMaVersion"))
            // Images pour une relecture : -Dvetnutri.captures=<dossier>
            System.getProperty("vetnutri.captures")?.let { d ->
                val image = onAllNodes(isRoot()).onLast().captureToImage().toAwtImage()
                ImageIO.write(image, "png", File(d, "conflits-$largeur.png"))
            }
            bloc()
        }
    }

    @Test
    fun ordinateurReprendUnSeulChampPuisGardeSaRation() = essai(1000, 1400) {
        assertEquals(2, nombreDe("Dr Claire Petit", extrait = true), "l'auteur est nommé")
        for (texte in listOf(
            "Pelage terne depuis un mois", "Prurit léger, à revoir", nombreLisible(12.9) + " kg",
            nombreLisible(13.2) + " kg", "90 g", "120 g"
        )) assertTrue(nombreDe(texte) > 0, texte)
        // Le poids est décoché : seule l'observation est reprise.
        assertEquals(2, onAllNodes(isToggleable()).fetchSemanticsNodes().size)
        onAllNodes(isToggleable())[if (premierChampEstLePoids()) 0 else 1].performClick()
        onNodeWithText(translate("sync.conflits.reprendreMaVersion")).performClick()
        attendreConflits(1)
        val consultation = runBlocking { base.lignes("SELECT observation, weight FROM CONSULTATIONS") }.single()
        assertEquals(listOf("Prurit léger, à revoir", 12.9), consultation.values.toList())

        onNodeWithText(translate("sync.conflits.garderMaRation")).performClick()
        attendreConflits(0)
        assertEquals(1L, valeur("SELECT COUNT(*) FROM RATIONS"))
        assertEquals(120.0, valeur("SELECT quantity FROM ALIMENTS WHERE refAlimUnif = 'croquettes'"))
        waitUntil(timeoutMillis = 10_000) { onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        onNodeWithText(translate("sync.conflits.choisir")).assertDoesNotExist()
    }

    private fun valeur(sql: String) = runBlocking { base.valeur(sql) }

    private fun ComposeUiTest.attendreConflits(nombre: Int) =
        waitUntil(timeoutMillis = 10_000) { manager.etat.value.conflitsADecider == nombre }

    private fun ComposeUiTest.premierChampEstLePoids(): Boolean {
        fun haut(texte: String) = onNodeWithText(texte).fetchSemanticsNode().boundsInRoot.top
        return haut(translate("animal.weight")) < haut(translate("consultation.observation"))
    }

    @Test
    fun telephoneToutDecocherNeLaisseRienAReprendre() = essai(390, 844) {
        val cases = onAllNodes(isToggleable())
        repeat(cases.fetchSemanticsNodes().size) { cases[it].performScrollTo().performClick() }
        onNodeWithText(translate("sync.conflits.reprendreMaVersion")).assertIsNotEnabled()
        onNodeWithText(translate("sync.conflits.garderEnregistree")).performScrollTo().performClick()
        attendreConflits(1)
        assertEquals("Pelage terne depuis un mois", valeur("SELECT observation FROM CONSULTATIONS"))
        // « Plus tard » : le bandeau reste.
        onNodeWithText(translate("commun.plusTard")).performClick()
        waitForIdle()
        onNodeWithText(translate("sync.conflits.bandeau.un")).assertExists()
    }
}
