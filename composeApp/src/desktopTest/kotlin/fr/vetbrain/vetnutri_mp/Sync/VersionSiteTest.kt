package fr.vetbrain.vetnutri_mp.Sync

import androidx.compose.foundation.layout.Column
import androidx.compose.material.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Enumer.TextConstant
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.exigerLeServeur
import fr.vetbrain.vetnutri_mp.Utils.racineDepot
import fr.vetbrain.vetnutri_mp.View.BandeauMiseAJour
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * Une application plus ancienne que le site ne se synchronise pas, ne perd rien et propose la mise à
 * jour ; à la même version ou plus récente, rien ne change. La comparaison est faite par le serveur
 * (`AppVersionTest`) ; ici, ce que l'application en fait.
 */
@OptIn(ExperimentalTestApi::class)
class VersionSiteTest {
    private val version = TextConstant.VERSION.value
    private val serveur = FauxServeur().apply {
        autresEspaces = listOf("""{"id": "ws-2", "type": "cabinet", "name": "Clinique", "role": "veterinaire"}""")
    }
    private val application = ApplicationEnEssai(serveur)
    private val base = application.base
    private val manager = application.manager

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    @AfterTest
    fun fermer() = application.close()

    private fun nomServeur() = serveur.vivantes("ANIMALS").single().texte("nom")

    private suspend fun associer() {
        base.inserer("ANIMALS", "uuid" to "an-1", "nom" to "Rex")
        application.associer()
    }

    @Test
    fun applicationPlusAncienne_rienNePartNiNArrive_etToutReprendApresLaMiseAJour() = runBlocking<Unit> {
        associer()
        manager.envoyerDonneesLocales().join()
        assertNull(manager.etat.value.versionRequise)
        assertEquals("Rex", nomServeur())

        serveur.versionDemandee = "99.0.1"
        base.executer("UPDATE ANIMALS SET nom = 'Rex II' WHERE uuid = 'an-1'")
        val avant = serveur.requetes.size
        manager.synchroniserMaintenant().join()
        val refus = manager.etat.value
        assertEquals("99.0.1", refus.versionRequise)
        assertEquals(1, refus.modificationsEnAttente)
        assertEquals(0, refus.modificationsRefusees)
        assertTrue(refus.sessionOuverte && !refus.reconnexionRequise && !refus.enCours)
        assertEquals(translate("sync.miseAJour.texte", "99.0.1", version), refus.derniereErreur)
        assertEquals("Rex", nomServeur())
        val demandes = serveur.requetes.drop(avant)
        assertEquals(listOf("GET /workspaces/ws-1/sync/state"), demandes, "arrêté avant de lire la base partagée")

        // Ni copie d'une fiche, ni passage à un autre espace, qui resterait vide.
        assertFalse(manager.dupliquer("FOOD", "x").ok)
        assertEquals(refus.derniereErreur, manager.changerEspace("ws-2"))
        assertEquals("ws-1", manager.etat.value.espace?.id)

        // Application mise à jour (même version que le site), puis plus récente que lui.
        for ((demandee, nom) in listOf(version to "Rex III", "1.0" to "Rex IV")) {
            serveur.versionDemandee = demandee
            base.executer("UPDATE ANIMALS SET nom = '$nom' WHERE uuid = 'an-1'")
            manager.synchroniserMaintenant().join()
            assertNull(manager.etat.value.versionRequise, demandee)
            assertNull(manager.etat.value.derniereErreur, demandee)
            assertEquals(0, manager.etat.value.modificationsEnAttente)
            assertEquals(nom, nomServeur())
        }
    }

    @Test
    fun premierEnvoiRefuse_resteAFaire() = runBlocking<Unit> {
        serveur.versionDemandee = "99.0.1"
        associer()
        manager.envoyerDonneesLocales().join()
        assertEquals("99.0.1", manager.etat.value.versionRequise)
        assertFalse(manager.etat.value.envoiInitialFait)
        assertTrue(serveur.vivantes("ANIMALS").isEmpty())
        assertEquals("Rex", base.valeur("SELECT nom FROM ANIMALS WHERE uuid = 'an-1'"))

        // La déconnexion oublie la demande ; le passage suivant la relit si elle tient encore.
        manager.deconnecter()
        assertNull(manager.etat.value.versionRequise)
        serveur.versionDemandee = version
        assertTrue(manager.connecter("veto@test.invalid", "secret") is ResultatConnexion.Connecte)
        manager.envoyerDonneesLocales().join()
        assertTrue(manager.etat.value.envoiInitialFait)
        assertEquals("Rex", nomServeur())

        // Appareil dissocié : plus rien à synchroniser, plus de mise à jour demandée.
        serveur.versionDemandee = "99.0.1"
        manager.synchroniserMaintenant().join()
        assertEquals("99.0.1", manager.etat.value.versionRequise)
        manager.dissocier()
        assertNull(manager.etat.value.versionRequise)
        assertEquals("Rex", base.valeur("SELECT nom FROM ANIMALS WHERE uuid = 'an-1'"))
    }

    /** Site mis à jour au milieu d'un passage : la fiche citée modifiée attend, sans être rangée dans les refus. */
    @Test
    fun siteMisAJourPendantUnPassage_laFicheCiteeAttend() = runBlocking<Unit> {
        base.aliment("perso-1", "Ration maison", calcium = 1.0)
        base.animalAvecRation("an-2", "co-2", "ra-2", "perso-1")
        associer()
        manager.envoyerDonneesLocales().join()
        serveur.versionDemandee = "99.0.1"
        serveur.versionDemandeeSur = { it.endsWith("/new-version") }
        base.executer("UPDATE NUTRIENT_VALUES SET value = 2.0 WHERE nutrientLabel = 'Calcium'")
        manager.synchroniserMaintenant().join()
        assertEquals("99.0.1", manager.etat.value.versionRequise)
        assertEquals(1 to 0, manager.etat.value.let { it.modificationsEnAttente to it.modificationsRefusees })

        serveur.versionDemandee = version
        manager.synchroniserMaintenant().join()
        assertEquals(1, manager.etat.value.dernierBilan?.nouvellesVersions)
        assertEquals(0, manager.etat.value.modificationsEnAttente)
    }

    @Test
    fun leBandeauOuvreLaPageDeTelechargementEtSeMasque() = runDesktopComposeUiTest(width = 400, height = 600) {
        val ouvertes = mutableListOf<String>()
        val navigateur = object : UriHandler {
            override fun openUri(uri: String) {
                ouvertes += uri
            }
        }
        var etat by mutableStateOf(EtatSynchronisation(adresseServeur = "https://site.test"))
        setContent {
            CompositionLocalProvider(LocalUriHandler provides navigateur) {
                Column {
                    BandeauMiseAJour(etat)
                    Text("écran")
                }
            }
        }
        val titre = translate("sync.miseAJour.titre")
        onNodeWithText(titre).assertDoesNotExist()
        etat = etat.copy(versionRequise = "99.0.1")
        onNodeWithText(titre).assertIsDisplayed()
        onNodeWithText(translate("sync.miseAJour.texte", "99.0.1", version)).assertIsDisplayed()
        onNodeWithText(translate("sync.miseAJour.bouton")).assertIsDisplayed().performClick()
        assertEquals(listOf("https://site.test/telecharger"), ouvertes.toList())
        onNodeWithContentDescription(translate("commun.masquer")).performClick()
        onNodeWithText(titre).assertDoesNotExist()
        onNodeWithText("écran").assertIsDisplayed()
    }

    /** Un seul numéro partout : celui que l'application annonce, celui du site, ceux des paquets. */
    @Test
    fun leNumeroDuSiteEtDesPaquetsEstCeluiDeLApplication() {
        exigerLeServeur()
        fun numeros(fichier: String, motif: String) =
            Regex(motif).findAll(File(racineDepot, fichier).readText()).map { it.groupValues[1] }.toList()
                .also { assertTrue(it.isNotEmpty(), fichier) }
        val trouves = mapOf(
            "site" to numeros("server/src/Sync/AppVersion.php", "const SITE = '([^']+)'"),
            "Android et ordinateur" to numeros("composeApp/build.gradle.kts", "val versionApp = \"([^\"]+)\""),
            "iOS" to numeros(
                "iosApp/iosApp.xcodeproj/project.pbxproj", """MARKETING_VERSION(?:\[[^]]*]")? = ([^;]+);"""
            ),
            "iOS (Info.plist)" to numeros(
                "iosApp/iosApp/Info.plist", """<key>CFBundleShortVersionString</key>\s*<string>([^<]+)</string>"""
            )
        )
        trouves.forEach { (ou, lus) -> lus.forEach { assertEquals(version, it, ou) } }
        assertEquals("VetNutriMP/$version", SyncApiClient.AGENT)
        assertNotNull(Regex("\\d+(\\.\\d+){1,3}").matchEntire(version), "numéro que le serveur sait comparer")
    }
}
