package fr.vetbrain.vetnutri_mp.Compte

import fr.vetbrain.vetnutri_mp.EnLigne.attendreEtat
import fr.vetbrain.vetnutri_mp.EnLigne.conteneur
import fr.vetbrain.vetnutri_mp.EnLigne.ouvrirEspace
import fr.vetbrain.vetnutri_mp.EnLigne.page
import fr.vetbrain.vetnutri_mp.EnLigne.session
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.ApplicationEnEssai
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.PreuveDeTravail
import fr.vetbrain.vetnutri_mp.Utils.apiDeTest
import fr.vetbrain.vetnutri_mp.Utils.attendre
import fr.vetbrain.vetnutri_mp.Utils.exigerLeServeur
import fr.vetbrain.vetnutri_mp.Utils.racineDepot
import fr.vetbrain.vetnutri_mp.Utils.requis
import fr.vetbrain.vetnutri_mp.ViewModel.EtatSessionWeb
import fr.vetbrain.vetnutri_mp.ViewModel.MonCompteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SessionWebViewModel
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive

/**
 * « Mon compte » (droits RGPD) et conditions d'utilisation, pour les deux clients : version web
 * (session de la page, inscription avec la case des conditions) et application installée
 * associée à un compte (session de l'appareil, dissociation après la suppression).
 */
class CompteTest {

    private val serveur = FauxServeur()

    private fun monCompte(
        service: ServiceCompte?,
        enregistrer: suspend (contenu: String, nom: String) -> Boolean = { _, _ -> true }
    ) = MonCompteViewModel({ service }, enregistrer, Dispatchers.Unconfined)

    /** Page affichée sur le formulaire de connexion. */
    private suspend fun connexionAffichee(): SessionWebViewModel = serveur.conteneur().session().also {
        it.demarrer()
        it.attendreEtat<EtatSessionWeb.Connexion>()
    }

    private fun SessionWebViewModel.envoyerInscription(numeroOrdre: String = "", conditionsAcceptees: Boolean = true) =
        inscrire(
            "nouveau@test.invalid", "Un mot de passe 2026", "Dr Nouveau", "veterinaire", numeroOrdre, "",
            conditionsAcceptees
        )

    private suspend fun SessionWebViewModel.attendreRetourALaConnexion() =
        attendreEtat<EtatSessionWeb.Connexion> { it.info != null }

    /** La version du texte suit celle du serveur (Terms::VERSION) et celle des pages publiées. */
    @Test
    fun versionDesConditionsEgaleAuServeurEtAuxPages() {
        exigerLeServeur()
        val php = File(racineDepot, "server/src/Legal/Terms.php").readText()
        assertEquals(VERSION_CONDITIONS, Regex("VERSION = '([^']+)'").find(php)!!.groupValues[1])
        val pages = listOf("cgu.html", "confidentialite.html", "terms.html", "privacy.html").map { "server/public/$it" }
        for (page in pages + "docs/POLITIQUE_CONFIDENTIALITE_ET_CGU.tex") {
            assertTrue(VERSION_CONDITIONS in File(racineDepot, page).readText(), page)
        }
    }

    @Test
    fun adressesDesPagesPubliees() {
        val adresses = mapOf(
            PagesLegales.guide("https://site.test/", "fr") to "https://site.test/guide-utilisateur.pdf",
            PagesLegales.guide("https://site.test", "zh") to "https://site.test/user-guide.pdf",
            PagesLegales.motDePasseOublie("https://site.test/") to "https://site.test/mot-de-passe-oublie",
            PagesLegales.conditions("https://site.test/", "fr") to "https://site.test/cgu.html",
            PagesLegales.confidentialite("https://site.test", "zh") to "https://site.test/privacy.html",
            PagesLegales.conditions(null, "en") to PagesLegales.SITE_PAR_DEFAUT + "/terms.html",
            PagesLegales.confidentialite("pas une adresse", "fr") to
                PagesLegales.SITE_PAR_DEFAUT + "/confidentialite.html"
        )
        for ((adresse, attendue) in adresses) assertEquals(attendue, adresse)
        exigerLeServeur()
        assertTrue(File(racineDepot, "server/public/mot-de-passe-oublie.html").isFile)
    }

    @Test
    fun inscriptionWebExigeLaCaseDesConditions() = runBlocking {
        val session = connexionAffichee()
        session.ouvrirInscription()
        assertTrue(session.etat.value is EtatSessionWeb.Inscription)

        session.envoyerInscription(conditionsAcceptees = false)
        assertNotNull((session.etat.value as EtatSessionWeb.Inscription).erreur)
        assertTrue(serveur.inscriptions.isEmpty(), "rien n'est envoyé sans la case")

        session.envoyerInscription(numeroOrdre = "12345")
        session.attendreRetourALaConnexion()
        val corps = serveur.inscriptions.single()
        assertTrue(corps["acceptTerms"]!!.jsonPrimitive.boolean)
        assertEquals(VERSION_CONDITIONS, corps.texte("termsVersion"))
        assertEquals("12345", corps.texte("ordinalNumber"))
        assertNull(corps["invitationKey"], "clé vide : non envoyée")
    }

    @Test
    fun inscriptionWebResoutLeDefiAntiRobot() = runBlocking {
        serveur.difficulteDefi = 10
        val session = connexionAffichee()
        // Le défi est demandé dès l'ouverture du formulaire, résolu pendant la saisie.
        session.ouvrirInscription()
        attendre("défi demandé") { serveur.defisRemis == 1 }

        session.envoyerInscription()
        session.attendreRetourALaConnexion()
        val corps = serveur.inscriptions.single()
        assertTrue(PreuveDeTravail.verifie(corps.requis("challenge"), corps.requis("solution"), 10))
        assertEquals(1, serveur.defisRemis, "le défi préparé a servi")

        // Défi préparé devenu invalide (expiré, déjà utilisé) : un nouveau est résolu, l'envoi repart seul.
        session.ouvrirInscription()
        attendre("deuxième défi") { serveur.defisRemis == 2 }
        serveur.defisValides.clear()
        session.envoyerInscription()
        session.attendreRetourALaConnexion()
        assertEquals(3, serveur.defisRemis)
        assertEquals(3, serveur.inscriptions.size, "un envoi refusé puis un envoi accepté")
        assertEquals("v1.0.10.defi3", serveur.inscriptions.last().texte("challenge"))

        // Formulaire refusé pour une autre raison : le défi suivant se prépare pendant la correction.
        serveur.versionConditionsServeur = "2099-01-01"
        session.ouvrirInscription()
        session.envoyerInscription()
        session.attendreEtat<EtatSessionWeb.Inscription> { it.erreur != null }
        attendre("défi suivant") { serveur.defisRemis == 5 }
    }

    @Test
    fun inscriptionWebSansDefiSurUnServeurPlusAncien() = runBlocking {
        serveur.defiConnu = false
        val session = connexionAffichee()
        session.ouvrirInscription()
        session.envoyerInscription()
        session.attendreRetourALaConnexion()
        assertNull(serveur.inscriptions.single()["challenge"])
    }

    @Test
    fun rappelEtAcceptationDesConditionsDansLaVersionWeb() = runBlocking {
        val session = serveur.conteneur().session()
        session.ouvrirEspace()
        assertTrue(session.rappelConditions.value, "compte antérieur : conditions à accepter")
        session.accepterConditions()
        attendre("conditions acceptées") { !session.rappelConditions.value }
        assertEquals(VERSION_CONDITIONS, serveur.conditionsAcceptees)
    }

    @Test
    fun exportEtSuppressionDuCompteDansLaVersionWeb() = runBlocking {
        val c = serveur.conteneur()
        val session = c.session()
        session.ouvrirEspace()

        val fichiers = mutableMapOf<String, String>()
        val vm = monCompte(ClientCompte(c.api)) { contenu, nom ->
            fichiers[nom] = contenu
            true
        }
        vm.charger().join()
        assertEquals(true, vm.ecran.value.disponible)
        assertFalse(vm.ecran.value.conditions!!.upToDate)

        // Conditions : rien sans la case cochée.
        vm.accepterConditions().join()
        assertNull(serveur.conditionsAcceptees)
        vm.cocherConditions(true)
        vm.accepterConditions().join()
        assertTrue(vm.ecran.value.conditions!!.upToDate)

        vm.exporter().join()
        val (nom, contenu) = fichiers.entries.single()
        assertEquals("vetnutri-mes-donnees-2026-12-14.json", nom)
        assertTrue("vetnutri-account-export" in contenu)

        vm.demanderSuppression().join()
        assertTrue(vm.ecran.value.impact!!.canDelete)
        vm.confirmerSuppression("faux", "").join()
        assertFalse(vm.ecran.value.supprime)
        assertNotNull(vm.ecran.value.erreur, "mot de passe refusé : message")
        assertFalse(serveur.compteSupprime)

        vm.confirmerSuppression("secret", "").join()
        assertTrue(vm.ecran.value.supprime)
        assertTrue(serveur.compteSupprime)
        session.compteSupprime()
        session.attendreRetourALaConnexion()
        assertNull(c.magasin.espace, "données de l'espace oubliées")
    }

    @Test
    fun adresseDeConnexionChangeeApresConfirmation() = runBlocking {
        var attente: String? = null
        var recent = true
        val envois = mutableListOf<String>()
        val api = apiDeTest { methode, chemin, corps ->
            when {
                chemin == "/account/profile" -> {
                    val demande = attente?.let { """{"email": "$it", "expiresAt": "2026-12-23T10:00:00Z"}""" }
                    val change = if (recent) """, "emailChange": $demande""" else ""
                    """{"user": {"id": "u", "email": "a@test.invalid", "displayName": "A",
                        "profession": "veterinaire"}$change}"""
                }
                chemin == "/account/email" && methode == "DELETE" -> "".also { attente = null }
                chemin == "/account/email" -> {
                    envois += corps!!
                    if ("\"totp\"" !in corps) throw ApiException(401, "totp_required", "Code demandé.")
                    attente = "b@test.invalid"
                    """{"status": "accepted"}"""
                }
                chemin == "/workspace-requests" -> """{"requests": []}"""
                else -> "{}"
            }
        }
        val vm = monCompte(ClientCompte(api))
        vm.charger().join()
        assertTrue(vm.ecran.value.profil!!.emailModifiable)
        assertNull(vm.ecran.value.profil!!.emailChange)

        vm.ouvrirFormulaireAdresse()
        vm.changerAdresse("sans arobase", "secret", "").join()
        assertNotNull(vm.ecran.value.erreur)
        assertEquals(emptyList(), envois)
        vm.changerAdresse(" b@test.invalid ", "secret", "").join()
        assertTrue(vm.ecran.value.totpDemande && vm.ecran.value.formulaireAdresse)
        vm.changerAdresse(" b@test.invalid ", "secret", "123456").join()
        assertFalse(vm.ecran.value.formulaireAdresse)
        assertEquals("b@test.invalid", vm.ecran.value.profil!!.emailChange!!.email)
        assertEquals("a@test.invalid", vm.ecran.value.profil!!.email, "l'actuelle sert jusqu'à la confirmation")

        // Le profil enregistré ne fait pas disparaître la demande
        vm.enregistrerProfil("A", "", "", "veterinaire").join()
        assertNotNull(vm.ecran.value.profil!!.emailChange)
        vm.annulerChangementAdresse().join()
        assertNull(vm.ecran.value.profil!!.emailChange)

        recent = false
        vm.charger().join()
        assertFalse(vm.ecran.value.profil!!.emailModifiable, "serveur antérieur : pas de bouton")
    }

    @Test
    fun groupeDePartageSansAutreResponsableBloqueLaSuppression() = runBlocking {
        val vm = monCompte(ClientCompte(serveur.page().api))
        vm.charger().join()

        // Conséquences annoncées : groupe supprimé, groupe quitté avec ses partages.
        serveur.groupeSansAutreResponsable = true
        vm.demanderSuppression().join()
        val impact = vm.ecran.value.impact!!
        assertTrue(impact.canDelete)
        assertEquals(listOf("Solo"), impact.groupsDeleted.map { it.name })
        assertEquals(2, impact.groupsLeft.single().sharesRemoved)

        // Refus du serveur : conséquences relues, l'obstacle est montré et la suppression n'a pas lieu.
        vm.confirmerSuppression("secret", "").join()
        assertFalse(vm.ecran.value.supprime)
        assertFalse(serveur.compteSupprime)
        val relu = vm.ecran.value.impact!!
        assertFalse(relu.canDelete)
        assertEquals("Club", relu.groupBlockers.single().name)
        assertEquals(1, relu.groupBlockers.single().otherMembers)
    }

    @Test
    fun sansCompteLaFonctionEstExpliquee() = runBlocking {
        val vm = monCompte(null)
        vm.charger().join()
        assertEquals(false, vm.ecran.value.disponible)
        vm.demanderSuppression().join()
        assertNull(vm.ecran.value.impact)
    }

    @Test
    fun texteDesConditionsPlusAncienQueLeServeur() = runBlocking {
        serveur.versionConditionsServeur = "2027-06-01"
        val vm = monCompte(ClientCompte(serveur.page().api))
        vm.charger().join()
        assertFalse(vm.ecran.value.texteAJour)
        vm.cocherConditions(true)
        vm.accepterConditions().join()
        assertNull(serveur.conditionsAcceptees, "aucune acceptation d'un texte non affiché")
    }

    @Test
    fun applicationAssocieeExporteEtSupprimeLeCompte() = runBlocking<Unit> {
        ApplicationEnEssai(serveur).use { application ->
            val manager = application.manager
            assertNull(manager.compte(), "sans compte : fonction masquée")
            application.associer()

            val service = assertNotNull(manager.compte())
            assertTrue("vetnutri-account-export" in service.exporter())
            assertEquals(VERSION_CONDITIONS, service.accepterConditions().acceptedVersion)

            val vm = monCompte(service)
            vm.demanderSuppression().join()
            vm.confirmerSuppression("secret", "").join()
            assertTrue(vm.ecran.value.supprime, vm.ecran.value.erreur)
            manager.dissocier()
            assertNull(manager.etat.value.espace, "appareil dissocié")
            assertFalse(manager.etat.value.sessionOuverte)
            assertNull(manager.compte())
        }
    }
}
