package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Data.PreferencesApplication
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Sync.configurerClientSync
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.ViewModel.EtatSessionWeb
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/** Préférences de la version web : gardées avec le compte, oubliées par la page à la déconnexion. */
class PreferencesDuCompteTest {
    private val serveur = FauxServeur()
    private var enPanne = false

    /** Client du faux serveur, dont l'adresse des préférences ne répond plus pendant une [enPanne]. */
    private fun client(): HttpClient {
        val traiter = serveur.engine.config.requestHandlers.single()
        return HttpClient(MockEngine { requete ->
            if (enPanne && requete.url.encodedPath.endsWith("/account/preferences")) throw Error("Fail to fetch")
            traiter(this, requete)
        }) { configurerClientSync() }
    }

    private val page = serveur.conteneur(client())
    private val session = page.session(finDeSession = page::oublierPreferences)

    private suspend fun depot() = session.ouvrirEspace().let {
        page.application(it.profil, it.espace, CoroutineScope(Dispatchers.Unconfined)).preferencesRepository
    }

    private fun texteServeur() = serveur.preferences.toString()

    @BeforeTest
    fun preparer() {
        LocalizationManager.initialize("fr")
        UserErrors.dismiss()
    }

    @AfterTest
    fun terminer() = UserErrors.dismiss()

    @Test
    fun retrouveesALaConnexionSuivanteEtOublieesParLaPage() = runBlocking {
        val depot = depot()
        assertEquals("", depot.getLoadedPreferences().nomUtilisateur)
        depot.savePreferences(PreferencesApplication(nomUtilisateur = "Dr A", numeroOrdre = "12345"))
        assertTrue("Dr A" in texteServeur(), texteServeur())

        session.deconnecter()
        session.attendreEtat<EtatSessionWeb.Connexion>()
        assertNull(depot.preferencesFlow.value)
        assertTrue("Dr A" in texteServeur(), "la déconnexion n'efface rien sur le serveur")

        assertEquals("12345", depot().getLoadedPreferences().numeroOrdre)
        assertNull(UserErrors.current.value)
    }

    @Test
    fun unePanneNEffaceRienEtNeBloquePasLApplication() = runBlocking {
        serveur.preferences = Json.parseToJsonElement("""{"user": {"name": "Dr A"}}""").jsonObject
        enPanne = true
        val depot = depot()
        assertEquals("", depot.getLoadedPreferences().nomUtilisateur)
        assertNotNull(UserErrors.current.value, "la panne est annoncée")

        // Le serveur répond de nouveau, mais l'écran montrait les valeurs par défaut
        enPanne = false
        assertFails { depot.savePreferences(PreferencesApplication(ville = "Lyon")) }
        assertTrue("Dr A" in texteServeur(), texteServeur())

        val relues = depot.getLoadedPreferences()
        assertEquals("Dr A", relues.nomUtilisateur)
        depot.savePreferences(relues.copy(ville = "Lyon"))
        assertTrue("Dr A" in texteServeur() && "Lyon" in texteServeur(), texteServeur())

        enPanne = true
        assertFails { depot.savePreferences(relues.copy(ville = "Paris")) }
        assertEquals("Lyon", depot.getLoadedPreferences().ville)
    }

    @Test
    fun illisiblesEllesSontGardeesAvecLesSuivantes() = runBlocking {
        serveur.preferences = Json.parseToJsonElement("""{"user": "Dr A"}""").jsonObject
        val depot = depot()
        assertEquals("", depot.getLoadedPreferences().nomUtilisateur)
        assertNotNull(UserErrors.current.value)

        depot.savePreferences(PreferencesApplication(nomUtilisateur = "Dr B"))
        val gardees = serveur.preferences?.get("illisibles").toString()
        assertEquals("""[{"user":"Dr A"}]""", gardees)
        depot.oublier()
        assertEquals("Dr B", depot.getLoadedPreferences().nomUtilisateur)
        depot.savePreferences(PreferencesApplication(nomUtilisateur = "Dr C"))
        assertEquals(gardees, serveur.preferences?.get("illisibles").toString())
    }
}
