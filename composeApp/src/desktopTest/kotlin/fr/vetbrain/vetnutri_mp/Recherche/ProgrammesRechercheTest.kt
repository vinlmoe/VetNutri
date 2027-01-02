package fr.vetbrain.vetnutri_mp.Recherche

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.requis
import fr.vetbrain.vetnutri_mp.View.CarteProgrammesAnimal
import fr.vetbrain.vetnutri_mp.ViewModel.ProgrammesAdminViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ProgrammesAnimalViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SaisieProgramme
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json

/** Programmes de recherche côté application : chemins de l'API, inclusion, saisie de l'administrateur. */
@OptIn(ExperimentalTestApi::class)
class ProgrammesRechercheTest {
    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    /** Faux serveur d'un seul programme, dans sa [version]. */
    private class FauxServeur(var version: Int = 3, private val absent: Boolean = false) : AppelApi {
        val appels = mutableListOf<String>()
        var dernierCorps: String? = null
        var inclusion: InclusionAnimal? = null

        fun programme() = ProgrammeRecherche(
            "p-1", ProgrammeRecherche.OUVERT, version, "Obésité du chien", "Suivi du poids", "etude@example.org",
            listOf("DOG"), listOf("Note corporelle ≥ 7/9", "Âge ≥ 1 an"), listOf("Gestation"),
            documents = listOf(DocumentProgramme("d-1", "consent", "Formulaire", "formulaire.pdf")),
            inclusion = inclusion
        )

        override suspend fun appelJson(methode: String, chemin: String, corps: String?): String {
            appels += "$methode $chemin"
            if (corps != null) dernierCorps = corps
            if (absent) throw ApiException(404, "not_found", "Route inconnue")
            return when {
                methode == "GET" && chemin.endsWith("/programs") && chemin.startsWith("/workspaces") ->
                    Json.encodeToString(ProgrammesAnimal(true, null, listOf(programme())))
                methode == "GET" && chemin == "/admin/research/programs" ->
                    """{"programs":[${Json.encodeToString(programme())}]}"""
                methode == "GET" -> """{"fileName":"formulaire.pdf","data":"JVBERi0="}"""
                methode == "PUT" && chemin.startsWith("/workspaces") -> {
                    if (lireJson(corps).requis("version") != "$version") {
                        throw ApiException(409, "program_changed", "Programme modifié")
                    }
                    inclusion = InclusionAnimal(7, version, "2026-12-30", "2027-01-02T10:00:00Z")
                    "{}"
                }
                methode == "DELETE" -> {
                    inclusion = null
                    ""
                }
                else -> "{}"
            }
        }
    }

    private fun FauxServeur.fiche() =
        ProgrammesAnimalViewModel({ ClientProgrammes(this, "ws 1") }, "a/1", Dispatchers.Unconfined)

    private fun FauxServeur.administration() =
        ProgrammesAdminViewModel({ ClientProgrammesAdmin(this) }, Dispatchers.Unconfined)

    @Test
    fun inclusionPuisRetrait() = runBlocking {
        val serveur = FauxServeur()
        val vm = serveur.fiche()
        vm.charger().join()
        val programme = assertNotNull(vm.ecran.value.etat).programs.single()
        vm.preparerInclusion(programme)
        vm.inclure(LocalDate(2026, 12, 30)).join()
        assertTrue("PUT /workspaces/ws%201/research/animals/a%2F1/programs/p-1" in serveur.appels)
        assertEquals("2026-12-30", lireJson(serveur.dernierCorps).requis("consentDate"))
        assertNull(vm.ecran.value.aInclure)
        assertEquals(7, vm.ecran.value.etat?.programs?.single()?.inclusion?.number)

        vm.retirer(programme).join()
        assertNull(vm.ecran.value.etat?.programs?.single()?.inclusion)
        vm.ouvrirDocument(programme, programme.documents.single()).join()
        assertEquals("formulaire.pdf", vm.ecran.value.fichier?.fileName)
    }

    /** Critères changés entre la lecture et l'envoi : rien n'est inclus, le nouveau texte est relu. */
    @Test
    fun programmeModifieEntreTemps() = runBlocking {
        val serveur = FauxServeur()
        val vm = serveur.fiche()
        vm.charger().join()
        vm.preparerInclusion(vm.ecran.value.etat?.programs?.single())
        serveur.version = 4
        vm.inclure(LocalDate(2026, 12, 30)).join()
        assertNull(serveur.inclusion)
        assertNull(vm.ecran.value.aInclure)
        assertNotNull(vm.ecran.value.erreur)
        assertEquals(4, vm.ecran.value.etat?.programs?.single()?.version)
    }

    /** Serveur d'une version antérieure : rien sur la fiche, une explication pour l'administrateur. */
    @Test
    fun serveurAnterieur() = runBlocking {
        val fiche = FauxServeur(absent = true).fiche()
        fiche.charger().join()
        assertNull(fiche.ecran.value.etat)
        assertNull(fiche.ecran.value.erreur)
        val admin = FauxServeur(absent = true).administration()
        admin.charger().join()
        assertTrue(admin.ecran.value.absent)
    }

    @Test
    fun saisieDeLAdministrateur() = runBlocking {
        val serveur = FauxServeur()
        val vm = serveur.administration()
        vm.charger().join()
        vm.saisir(SaisieProgramme(titre = "Étude"))
        vm.enregistrer().join()
        assertFalse(serveur.appels.any { it.startsWith("POST") }, "saisie incomplète envoyée")

        vm.saisir(
            SaisieProgramme(
                titre = " Étude ", description = "But", contact = "moi", especes = setOf("CAT"),
                inclusion = "Un\n\n  Deux  \n", objectif = "40"
            )
        )
        vm.enregistrer().join()
        val recu = Json.decodeFromString<ChampsProgramme>(
            Json.encodeToString(lireJson(serveur.dernierCorps).filterKeys { it != "version" })
        )
        assertEquals(ChampsProgramme("Étude", "But", "moi", listOf("CAT"), listOf("Un", "Deux"), emptyList(), true, 40), recu)
        assertNull(vm.ecran.value.saisie)

        // Une modification cite la version lue
        vm.saisir(SaisieProgramme.de(serveur.programme()))
        vm.enregistrer().join()
        assertEquals("PUT /admin/research/programs/p-1", serveur.appels.last { it.startsWith("PUT") })
        assertEquals("3", lireJson(serveur.dernierCorps).requis("version"))

        vm.ajouterDocument("p-1", "consent", "Gros", "A".repeat(7_000_000)).join()
        assertEquals(translate("programme.document.tropLourd"), vm.ecran.value.erreur)
        assertFalse(serveur.appels.any { it.endsWith("/documents") })
    }

    /** Téléphone : « Inclure » n'est actif qu'une fois tout coché et la date saisie. */
    @Test
    fun inclureDepuisLaFicheSurTelephone() {
        val serveur = FauxServeur()
        val vm = serveur.fiche()
        runDesktopComposeUiTest(width = 390, height = 800) {
            setContent {
                VetNutriTheme {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.verticalScroll(rememberScrollState())) { CarteProgrammesAnimal(vm) }
                    }
                }
            }
            vm.charger()
            waitForIdle()
            val inclure = translate("programme.inclure")
            onNodeWithText(inclure).performClick()
            waitForIdle()
            fun bouton() = onAllNodes(hasText(inclure)).onLast()
            listOf(
                "Note corporelle ≥ 7/9", "Âge ≥ 1 an", translate("programme.exclusion.absent", "Gestation"),
                translate("programme.consentement.signe")
            ).forEach {
                bouton().assertIsNotEnabled()
                onNodeWithText(it).performScrollTo().performClick()
                waitForIdle()
            }
            val date = onNode(hasSetTextAction())
            date.performScrollTo().performTextInput("30/12/2099")
            waitForIdle()
            bouton().assertIsNotEnabled()
            vm.preparerInclusion(serveur.programme().copy(consentRequired = false, exclusionCriteria = emptyList()))
            waitForIdle()
            serveur.programme().inclusionCriteria.forEach {
                onNodeWithText(it).performScrollTo().performClick()
                waitForIdle()
            }
            bouton().assertIsEnabled().performClick()
            waitForIdle()
            onNodeWithText("n° 7", substring = true).assertExists()
        }
        assertEquals(7, serveur.inclusion?.number)
    }
}
