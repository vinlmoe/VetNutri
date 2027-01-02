package fr.vetbrain.vetnutri_mp.Compte

import fr.vetbrain.vetnutri_mp.EnLigne.attendreEtat
import fr.vetbrain.vetnutri_mp.EnLigne.conteneur
import fr.vetbrain.vetnutri_mp.EnLigne.session
import fr.vetbrain.vetnutri_mp.Sync.ApplicationEnEssai
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.attendre
import fr.vetbrain.vetnutri_mp.ViewModel.EtatSessionWeb
import fr.vetbrain.vetnutri_mp.ViewModel.SyncViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive

/**
 * Connexion par Google ou Apple : version web (ticket rendu dans l'ancre de la page, inscription)
 * et application installée (navigateur du système, code de contrôle, attente, inscription).
 */
class ConnexionExterneTest {

    private val serveur = FauxServeur()

    private fun inscription(profession: String = "veterinaire", ecole: String = "", acceptees: Boolean = true) =
        InscriptionExterne("Dr Camille Martin", profession, ecole = ecole, conditionsAcceptees = acceptees)

    @Test
    fun codeDeControleCalculeCommeLeServeur() {
        // Valeurs de VetNutri\Auth\External\ExternalLogins::codeDeControle (PHP)
        val empreinte = ConnexionExterne.empreinte("secret-de-test")
        assertEquals("99c1a39298ff690e8e12a5a160d678aa948e4c053fe9c92d12a7beb9ea6cbaec", empreinte)
        assertEquals("6B51-5887", ConnexionExterne.codeDeControle(empreinte))
        val secret = ConnexionExterne.nouveauSecret()
        assertEquals(64, secret.length)
        assertNotEquals(secret, ConnexionExterne.nouveauSecret())
        assertEquals(
            "https://vetnutri.fr/api/v1/auth/external/apple/start?mode=app&handoff=$empreinte",
            FournisseursIdentite.adresseDebut("https://vetnutri.fr/", "apple", empreinte)
        )
    }

    @Test
    fun retourDeConnexionWebAvecInscription() = runBlocking {
        val session = serveur.conteneur().session()
        session.demarrer(ticketExterne = "ticket-1")
        val formulaire = session.attendreEtat<EtatSessionWeb.ConnexionExterne> { it.inscription != null }.inscription
        assertEquals("veto@test.invalid", formulaire?.email)
        assertEquals("Camille Martin", formulaire?.nomPropose)
        session.chargerFournisseurs()
        attendre("fournisseurs") { session.fournisseurs.value == listOf("google", "apple") }

        // Case des conditions non cochée : rien ne part
        session.terminerConnexionExterne(inscription = inscription(acceptees = false))
        assertNotNull((session.etat.value as EtatSessionWeb.ConnexionExterne).erreur)
        assertEquals(1, serveur.connexionsExternes.size)

        session.terminerConnexionExterne(inscription = inscription())
        session.attendreEtat<EtatSessionWeb.EspaceOuvert>()
        val corps = serveur.connexionsExternes.last()
        assertEquals("ticket-1", corps.texte("ticket"))
        assertTrue(corps["register"]!!.jsonPrimitive.boolean)
        assertEquals("Dr Camille Martin", corps.texte("displayName"))
        assertEquals(VERSION_CONDITIONS, corps.texte("termsVersion"))
        assertNull(corps["remember"], "une page web n'a pas de session durable")
    }

    @Test
    fun connexionParLeNavigateurProposeeAuxApplicationsSeulement() {
        val reponse = ReponseFournisseurs(listOf("google"), appLink = true)
        assertEquals(listOf("vetnutri", "google"), reponse.pourApplication())
        assertEquals(listOf("google"), reponse.copy(appLink = false).pourApplication(), "serveur antérieur")
        assertEquals("https://vetnutri.fr/telecharger", PagesLegales.telechargement(null))
    }

    @Test
    fun retourEnErreurAfficheSurLaConnexion() = runBlocking {
        val session = serveur.conteneur().session()
        session.demarrer(erreurExterne = "external_login_cancelled")
        assertNotNull(session.attendreEtat<EtatSessionWeb.Connexion>().erreur)
        assertTrue(serveur.connexionsExternes.isEmpty())
    }

    @Test
    fun applicationAttendLeNavigateurPuisInscrit() = runBlocking {
        ApplicationEnEssai(serveur).use { application ->
            val manager = application.manager
            assertNull(manager.definirServeur("http://127.0.0.1:8080"))
            val vm = application.base.suivre(SyncViewModel(manager, Dispatchers.Unconfined))

            vm.chargerFournisseurs()
            attendre("fournisseurs") {
                vm.fournisseurs.value == listOf(FournisseursIdentite.NAVIGATEUR, "google", "apple")
            }

            serveur.externePret = false
            val ouvertes = mutableListOf<String>()
            vm.commencerConnexionExterne("google") { ouvertes += it }
            attendre("navigateur ouvert") { ouvertes.isNotEmpty() }
            val demande = assertNotNull(vm.connexionExterne.value).demande
            val debut = "http://127.0.0.1:8080/api/v1/auth/external/google/start?mode=app&handoff=${demande.empreinte}"
            assertEquals(debut, ouvertes.single())
            attendre("première attente") { serveur.connexionsExternes.isNotEmpty() }
            val premiere = serveur.connexionsExternes.first()
            assertEquals(demande.secret, premiere.texte("handoff"))
            assertEquals("true", premiere.texte("remember"), "session durable de l'application")

            // Confirmé dans le navigateur : l'inscription est demandée
            serveur.externePret = true
            attendre("formulaire d'inscription") { vm.connexionExterne.value?.inscription != null }
            vm.inscrireExterne(inscription("enseignant"))
            assertNotNull(vm.connexionExterne.value?.erreur, "établissement requis pour un enseignant")
            vm.inscrireExterne(inscription("enseignant", ecole = "École vétérinaire"))
            attendre("connecté") { manager.etat.value.sessionOuverte }
            // L'écran se ferme juste après l'ouverture de la session, sur un autre fil
            attendre("écran refermé") { vm.connexionExterne.value == null }
            assertEquals("École vétérinaire", serveur.connexionsExternes.last().texte("school"))
        }
    }
}
