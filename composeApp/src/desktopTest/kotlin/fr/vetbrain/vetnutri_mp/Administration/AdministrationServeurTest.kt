package fr.vetbrain.vetnutri_mp.Administration

import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.verifierTextes
import fr.vetbrain.vetnutri_mp.Utils.exigerLeServeur
import fr.vetbrain.vetnutri_mp.Utils.racineDepot
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Administration : état du serveur, annonces du site, résumé quotidien et organisations existantes. */
class AdministrationServeurTest {

    private val api = FauxServeurAdministration()

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    @Test
    fun lEtatDuServeurAlerteEtLesMigrationsDemandentUnCode() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        val etat = assertNotNull(vm.ecran.value.serveur)
        assertEquals(listOf("single_admin", "migrations_pending"), etat.alerts.map { it.code })
        assertEquals(listOf(false, true), etat.alerts.map { it.urgente })
        assertEquals(true to "3,4", tailleArrondie(etat.databaseBytes))
        assertEquals(false to "12", tailleArrondie(12_345_678))

        // Sans code, rien ne part ; un code faux n'applique rien.
        val avant = api.appels.size
        vm.appliquerMigrations(" ").join()
        assertEquals(avant, api.appels.size)
        vm.appliquerMigrations("000000").join()
        assertNotNull(vm.ecran.value.erreur)
        assertEquals(1, api.migrations.size)
        vm.appliquerMigrations(" 123456 ").join()
        assertNull(vm.ecran.value.erreur)
        assertEquals(emptyList(), vm.ecran.value.serveur!!.migrations.pending)

        vm.purger().join()
        assertTrue("7" in assertNotNull(vm.ecran.value.message))
        vm.essayerCourriel().join()
        assertNotNull(vm.ecran.value.message)
        api.courrielPart = false
        vm.essayerCourriel().join()
        assertNotNull(vm.ecran.value.erreur, "un envoi en échec ne passe pas pour une réussite")
        assertNull(vm.ecran.value.message)
    }

    @Test
    fun uneAnnonceSePublieEtSeRetire() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        vm.chargerServeur().join()
        assertEquals(emptyList(), vm.ecran.value.annonces)
        suspend fun refusee(fr: String, debut: String, fin: String, erreur: String) {
            vm.publierAnnonce("info", fr, "", "", debut, fin).join()
            assertEquals(translate("admin.annonce.erreur.$erreur"), vm.ecran.value.erreur)
        }
        // Alternés : le second refus de dates ne se confond pas avec le premier
        refusee("Bonjour", "demain", "2026-12-23 10:00", "dates")
        refusee(" ", "", "2026-12-23 10:00", "texte")
        refusee("Bonjour", "", "", "dates")
        assertEquals(emptyList(), api.annonces, "une saisie fausse ne part pas")
        vm.publierAnnonce("maintenance", " Ce soir ", "", "", "", "2026-12-23 10:00").join()
        assertNull(vm.ecran.value.erreur)
        val annonce = vm.ecran.value.annonces!!.single()
        assertEquals("maintenance" to "Ce soir", annonce.kind to annonce.fr)
        vm.retirerAnnonce(annonce).join()
        assertEquals(emptyList(), vm.ecran.value.annonces)
        vm.publierAnnonce("news", "Nouveau cours", "", "", "", "").join()
        assertNull(vm.ecran.value.erreur, "une actualité se publie sans date de fin")
        assertEquals(listOf("news"), vm.ecran.value.annonces!!.map { it.kind })
    }

    @Test
    fun leResumeQuotidienSeCoupePourSoi() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        assertTrue(assertNotNull(vm.ecran.value.serveur!!.digest).actif)
        vm.reglerResume(false).join()
        assertEquals("none", api.resume)
        assertFalse(assertNotNull(vm.ecran.value.serveur!!.digest).actif)

        // Migration pas encore appliquée, ou serveur antérieur : pas de réglage.
        api.resume = null
        vm.chargerServeur().join()
        assertNull(vm.ecran.value.serveur!!.digest)
    }

    @Test
    fun lesCodesDuServeurOntLeurLibelleDansLesTroisLangues() {
        exigerLeServeur()
        val serveur = File(racineDepot, "server/src")
        fun codes(motif: String, texte: String) = Regex(motif).findAll(texte).map { it.groupValues[1] }.toList()

        val alertes = codes("ajouter\\('([a-z_]+)'", File(serveur, "Admin/ServerStatus.php").readText())
        assertEquals(AlerteServeur.CODES.toSet(), alertes.toSet())
        val effacees = File(serveur, "Maintenance/Purger.php").readText()
            .substringAfter("return [").substringBefore("];")
        val purge = codes("'([a-zA-Z]+)' => \\$", effacees)
        assertTrue(purge.size >= 10)

        val site = listOf(
            "Admin/Organisations.php", "Routes/admin_server.php", "Routes/admin.php", "Routes/account.php",
            "Auth/AuthController.php", "Admin/SiteNotices.php", "Workspace/WorkspaceClosure.php"
        ).flatMap {
            codes("(?:record\\([^,]+|intervenir\\([^']+), '([a-z_]+)'", File(serveur, it).readText())
        }
        val actionsConnues = setOf(
            "notice_create", "user_email_change", "user_email_change_request", "server_restore_test",
            "workspace_erased", "workspace_member_add", "server_migrate", "invitation_revoke"
        )
        assertEquals(emptySet(), actionsConnues - site.toSet(), "actions du site non trouvées dans le code du serveur")

        val journalDEspace = Regex("(?:log|workspaceLog\\(\\))->record\\(([^;]*);")
        val espace = serveur.walkTopDown().filter { it.extension == "php" && it.name != "WorkspaceRequests.php" }
            .flatMap { journalDEspace.findAll(it.readText()) }
            .flatMap { codes("'((?:member|key|class|student|workspace|logo)_[a-z_]+)'", it.groupValues[1]) }
            .toSet() - "workspace_id"
        val actionsDEspace = setOf(
            "member_join", "class_invite", "class_revoke", "member_leave", "key_create", "student_remove", "logo_set",
            "workspace_update", "student_unenroll", "workspace_totp_on", "workspace_closing", "workspace_export",
            "workspace_transfer"
        )
        assertEquals(emptySet(), actionsDEspace - espace, "actions d'espace non trouvées dans le code du serveur")

        val cles = alertes.map { "admin.serveur.alerte.$it" } + purge.map { "admin.serveur.purge.nature.$it" } +
            site.map { "admin.journal.action.$it" } +
            espace.filterNot { it.startsWith("workspace_member") }.map { "membres.journal.action.$it" } +
            StatutCompte.TOUS.map { "admin.comptes.etat.$it" } + "admin.comptes.statut.all"
        verifierTextes(cles)
    }

    @Test
    fun uneOrganisationSansResponsableSeRetablit() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        vm.chargerOrganisations().join()
        val clinique = vm.ecran.value.organisations!!.single()
        assertTrue(clinique.sansResponsable)
        vm.ouvrirOrganisation(clinique).join()
        assertEquals(listOf("u-9"), vm.ecran.value.organisation!!.members.map { it.userId })

        val avant = api.appels.size
        vm.ajouterMembre("pas une adresse", "responsable").join()
        assertEquals(avant, api.appels.size)
        vm.ajouterMembre("inconnu@test.invalid", "responsable").join()
        assertNotNull(vm.ecran.value.erreur)
        vm.ajouterMembre(" u-3@test.invalid ", "responsable").join()
        assertNull(vm.ecran.value.erreur)
        assertFalse(vm.ecran.value.organisation!!.workspace.sansResponsable)
        assertFalse(vm.ecran.value.organisations!!.single().sansResponsable, "la liste est relue")

        val u9 = vm.ecran.value.organisation!!.members.single { it.userId == "u-9" }
        vm.changerRoleMembre(u9, "lecture").join()
        assertEquals("lecture", api.membres["u-9"])
        vm.retirerMembre(u9).join()
        assertEquals(listOf("u-3"), vm.ecran.value.organisation!!.members.map { it.userId })
        vm.fermerOrganisation()
        assertNull(vm.ecran.value.organisation)
    }

    @Test
    fun unServeurAnterieurGardeLAdministrationSansEtatNiOrganisations() = runBlocking {
        api.serveurRecent = false
        val vm = api.ecranAdministrationCharge()
        vm.chercherFiches("FOOD", "").join()
        assertNull(vm.ecran.value.fichesPartagees)
        assertNull(vm.ecran.value.erreur)
        vm.chargerOrganisations().join()
        assertNull(vm.ecran.value.erreur)
        assertNull(vm.ecran.value.serveur)
        assertTrue(vm.ecran.value.serveurIndisponible)
        assertNull(vm.ecran.value.organisations)
        assertEquals(listOf("u-1", "u-2"), vm.ecran.value.comptes.map { it.id })
    }

    @Test
    fun unEssaiDeRestaurationSeNote() = runBlocking<Unit> {
        val vm = api.ecranAdministrationCharge()
        assertTrue(vm.ecran.value.serveur!!.restoreTest!!.due)
        vm.noterEssaiRestauration().join()
        assertFalse(vm.ecran.value.serveur!!.restoreTest!!.due)
        assertNotNull(vm.ecran.value.message)
    }
}
