package fr.vetbrain.vetnutri_mp.Administration

import fr.vetbrain.vetnutri_mp.Compte.ClientCompte
import fr.vetbrain.vetnutri_mp.Compte.StatutDemande
import fr.vetbrain.vetnutri_mp.Compte.TypeOrganisation
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.verifierTextes
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.apiDeTest
import fr.vetbrain.vetnutri_mp.Utils.enJson
import fr.vetbrain.vetnutri_mp.Utils.exigerLeServeur
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.racineDepot
import fr.vetbrain.vetnutri_mp.Utils.requis
import fr.vetbrain.vetnutri_mp.Utils.routeInconnue
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.MonCompteViewModel
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Administration des comptes : inscriptions, rôles, demandes de type et d'organisation, domaines validés
 * d'office, clés et journal ; côté compte, profil, demandes et activation de la double authentification.
 */
class AdministrationTest {

    private val api = FauxServeurAdministration()

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    private fun monCompte() = MonCompteViewModel({ ClientCompte(api) }, { _, _ -> true }, Dispatchers.Unconfined)

    @Test
    fun ficheDUnCompteSessionsEtCleRevoquee() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        vm.ouvrirCompte("u-1").join()
        val fiche = assertNotNull(vm.ecran.value.ficheCompte)
        assertEquals("u-1", fiche.account.id)
        assertEquals("Clinique des Alpes", fiche.workspaces.single().name)
        assertEquals("École test", fiche.schools.single().name)
        assertEquals("Dr Moi", fiche.log.single().adminName)
        vm.fermerSessions(fiche.account).join()
        assertTrue(api.aRecu("/admin/users/u-1/sessions/close"))
        assertTrue("2" in assertNotNull(vm.ecran.value.message))

        vm.chargerInvitations().join()
        vm.revoquerInvitation(vm.ecran.value.invitations.single()).join()
        assertTrue(api.cleRevoquee)

        vm.choisirStatutComptes(StatutCompte.SANS_FILTRE).join()
        assertTrue(api.appels.any { it.chemin.startsWith("/admin/accounts?status=all&") })
        assertFalse(vm.ecran.value.comptesASuivre)
    }

    @Test
    fun lePreTriDesInscriptionsEstLuAvecLaFile() = runBlocking {
        val signaux = listOf("hors_navigateur", "courriel_jetable", "signal_futur")
        api.preTris["u-1"] =
            """{"level": "suspect", "score": 80, "flags": [${signaux.joinToString { enJson(it) }}]}"""
        val vm = api.ecranAdministrationCharge()
        val (suspect, ancien) = vm.ecran.value.comptes
        val preTri = assertNotNull(suspect.screening)
        assertTrue(preTri.suspect)
        assertEquals(80, preTri.score)
        assertEquals(signaux, preTri.flags, "un signal inconnu de cette version est gardé")
        assertNull(ancien.screening, "compte antérieur au pré-tri, ou serveur plus ancien")
        // Chaque signal du serveur a son libellé dans les trois langues.
        exigerLeServeur()
        val poids = File(racineDepot, "server/src/Auth/SignupScreening.php").readText()
            .substringAfter("POIDS = [").substringBefore("];")
        val codes = Regex("'([a-z_]+)' => \\d+,").findAll(poids).map { it.groupValues[1] }.toList()
        assertTrue(codes.size >= 10, codes.toString())
        val niveaux = listOf("ok", "check", "suspect").map { "admin.pretri.niveau.$it" }
        verifierTextes(codes.map { "admin.pretri.signal.$it" } + niveaux)
    }

    @Test
    fun unCompteSansAdresseConfirmeeSeValideALaDemande() = runBlocking {
        api.statuts["u-9"] = "pending_email"
        val vm = api.ecranAdministrationCharge()
        vm.choisirStatutComptes(StatutCompte.ADRESSE_A_CONFIRMER).join()
        val compte = vm.ecran.value.comptes.single()
        assertEquals("u-9", compte.id)

        // La validation ordinaire ne passe pas : le serveur exige la demande expresse.
        vm.valider(compte).join()
        assertEquals("pending_email", api.statuts["u-9"])
        assertNotNull(vm.ecran.value.erreur)

        vm.valider(compte, sansCourriel = true).join()
        assertEquals("active", api.statuts["u-9"])
        assertEquals("true", api.envoi("/validate").texte("withoutEmail"))
        assertTrue(vm.ecran.value.comptes.isEmpty(), "la liste est relue")
    }

    @Test
    fun lesInscriptionsEnAttenteSeValidentEtSeRefusent() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        assertEquals(listOf("u-1", "u-2"), vm.ecran.value.comptes.map { it.id })

        vm.valider(vm.ecran.value.comptes.first()).join()
        assertEquals("active", api.statuts["u-1"])
        assertEquals(listOf("u-2"), vm.ecran.value.comptes.map { it.id }, "la file est relue après la validation")
        assertNotNull(vm.ecran.value.message)

        // Sans motif, rien ne part
        vm.refuser(vm.ecran.value.comptes.first(), "  ").join()
        assertEquals("pending_admin", api.statuts["u-2"])
        assertFalse(api.aRecu("/refuse"))

        vm.refuser(vm.ecran.value.comptes.first(), "Profession non vérifiable").join()
        assertEquals("refused", api.statuts["u-2"])
        assertEquals("Profession non vérifiable", api.envoi("/refuse").texte("reason"))
        assertTrue(vm.ecran.value.comptes.isEmpty())
    }

    @Test
    fun uneDemandeDOrganisationSAccepteOuSeRefuseAvecUnMotif() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        val demande = vm.ecran.value.demandes.single()
        assertEquals("École de Lyon", demande.name)
        assertEquals("u-3@test.invalid", demande.requester?.email)
        assertTrue(demande.enAttente)

        // Sans motif, le refus ne part pas
        vm.refuserOrganisation(demande, " ").join()
        assertEquals("pending", api.demandes["d-1"])
        assertFalse(api.aRecu("/refuse"))

        vm.accepterOrganisation(demande).join()
        assertEquals("accepted", api.demandes["d-1"])
        assertTrue(vm.ecran.value.demandes.isEmpty(), "la file des demandes en attente est relue")
        assertNotNull(vm.ecran.value.message)

        vm.choisirStatutDemandes(StatutDemande.ACCEPTEE).join()
        assertEquals("w-9", vm.ecran.value.demandes.single().workspaceId)

        // Une demande déjà décidée : l'erreur du serveur est montrée, l'écran reste ouvert
        vm.refuserOrganisation(demande, "Trop tard").join()
        assertNotNull(vm.ecran.value.erreur)
        assertFalse(vm.ecran.value.accesRefuse)
    }

    @Test
    fun domainesValidesAutomatiquement() = runBlocking {
        val domaines = sortedMapOf<String, String?>()
        val rattachements = mutableMapOf<String, String>()
        val appels = mutableListOf<String>()
        val serveur = apiDeTest { methode, chemin, corps ->
            appels += "$methode $chemin"
            when (methode) {
                "POST" -> with(lireJson(corps)) {
                    val domaine = requis("domain").lowercase()
                    domaines[domaine] = texte("note")
                    texte("workspaceId")?.let { rattachements[domaine] = "$it/${texte("memberRole")}" }
                }
                "DELETE" -> domaines.remove(chemin.substringAfterLast('/'))
            }
            val liste = domaines.map { (domaine, note) -> """{"domain": "$domaine", "note": ${enJson(note)}}""" }
            """{"domains": [${liste.joinToString()}],
                "organisations": [{"id": "w-1", "type": "ecole", "name": "VetAgro Sup"}]}"""
        }
        val vm = serveur.ecranAdministration()
        vm.chargerDomainesValides().join()
        assertEquals(emptyList(), vm.ecran.value.domainesValides)
        vm.ajouterDomaineValide(" vetagro-sup.fr ", "  ").join()
        vm.ajouterDomaineValide("vet-alfort.fr", "École d'Alfort", "w-1", "veterinaire").join()
        assertEquals("w-1/veterinaire", rattachements["vet-alfort.fr"])
        assertEquals(listOf("VetAgro Sup"), vm.ecran.value.organisationsDomaines.map { it.name })
        assertEquals(listOf("vet-alfort.fr", "vetagro-sup.fr"), vm.ecran.value.domainesValides?.map { it.domain })
        assertNull(vm.ecran.value.domainesValides?.last()?.note, "note vide non envoyée")
        vm.retirerDomaineValide("vetagro-sup.fr").join()
        assertEquals(listOf("vet-alfort.fr"), vm.ecran.value.domainesValides?.map { it.domain })
        val derniers = listOf("DELETE /admin/auto-domains/vetagro-sup.fr", "GET /admin/auto-domains")
        assertEquals(derniers, appels.takeLast(2), "liste relue après le retrait")

        // Serveur sans la liste : carte masquée (null), pas d'erreur
        val ancien = apiDeTest { _, _, _ -> routeInconnue() }.ecranAdministration()
        ancien.chargerDomainesValides().join()
        assertNull(ancien.ecran.value.domainesValides)
        assertNull(ancien.ecran.value.erreur)
    }

    @Test
    fun unServeurSansDemandesDOrganisationNeBloquePasLEcran() = runBlocking {
        val ancien = apiDeTest { methode, chemin, corps ->
            if ("workspace-requests" in chemin) routeInconnue() else api.appelJson(methode, chemin, corps)
        }
        val vm = ancien.ecranAdministrationCharge()
        assertNull(vm.ecran.value.erreur)
        assertTrue(vm.ecran.value.demandes.isEmpty())
        assertEquals(listOf("u-1", "u-2"), vm.ecran.value.comptes.map { it.id })
        assertEquals(1, vm.ecran.value.propositions.size)
    }

    @Test
    fun monCompteDeposeEtRetireUneDemandeDOrganisation() = runBlocking {
        val vm = monCompte()
        vm.charger().join()
        assertEquals(listOf("d-1"), vm.ecran.value.demandes.map { it.id })

        vm.ouvrirFormulaireOrganisation()
        vm.demanderOrganisation(TypeOrganisation.CLINIQUE, "  ", "").join()
        assertTrue(vm.ecran.value.formulaireOrganisation, "sans nom, rien ne part")
        vm.demanderOrganisation(TypeOrganisation.CLINIQUE, " Clinique des Lilas ", "").join()
        val envoi = api.envoi("/workspace-requests")
        assertEquals("cabinet" to "Clinique des Lilas", envoi.texte("type") to envoi.texte("name"))
        assertFalse(vm.ecran.value.formulaireOrganisation)
        assertEquals(listOf("d-1", "d-2"), vm.ecran.value.demandes.map { it.id })
        assertNotNull(vm.ecran.value.message)

        vm.retirerDemandeOrganisation("d-2").join()
        assertEquals("cancelled", api.demandes["d-2"])
        assertEquals("cancelled", vm.ecran.value.demandes.single { it.id == "d-2" }.status)
    }

    @Test
    fun leProfilSeModifieEtLeChangementDeTypeAttendUnAdministrateur() = runBlocking {
        val compte = monCompte()
        compte.charger().join()
        assertEquals("Dr Moi", compte.ecran.value.profil?.displayName)

        // Enseignant sans école : refusé sur le poste, rien ne part
        compte.ouvrirFormulaireProfil()
        compte.enregistrerProfil("Dr Moi", "", " ", "enseignant").join()
        assertNotNull(compte.ecran.value.erreur)
        assertTrue(api.appels.none { it.methode == "POST" })

        // Nom seul : le type n'est pas envoyé
        compte.enregistrerProfil("Dr Moi-Même", "", "", "veterinaire").join()
        assertFalse("profession" in api.envoi("/account/profile"))
        assertEquals("Dr Moi-Même", compte.ecran.value.profil?.displayName)
        assertNull(compte.ecran.value.profil?.professionRequest)

        compte.enregistrerProfil("Dr Moi-Même", "", "ENVA", "enseignant").join()
        assertEquals("veterinaire", compte.ecran.value.profil?.profession, "le type attend la décision")
        assertEquals("enseignant", compte.ecran.value.profil?.professionRequest?.profession)

        val admin = api.ecranAdministrationCharge()
        val demande = admin.ecran.value.demandesType.single()
        admin.deciderTypeCompte(demande, true).join()
        assertEquals("enseignant", api.typeProfil)
        assertNotNull(admin.ecran.value.message)
        assertTrue(admin.ecran.value.demandesType.isEmpty())
    }

    @Test
    fun roleEtDesactivationDUnCompteActif() = runBlocking {
        val vm = api.ecranAdministration()
        vm.choisirStatutComptes(StatutCompte.ACTIF).join()
        val compte = vm.ecran.value.comptes.single()
        assertFalse(compte.administrateur)

        vm.changerRole(compte, true).join()
        assertEquals("admin", api.roles["u-3"])
        assertTrue(vm.ecran.value.comptes.single().administrateur)

        vm.desactiver(compte).join()
        assertEquals("disabled", api.statuts["u-3"])
        assertTrue(vm.ecran.value.comptes.isEmpty(), "le compte désactivé quitte la liste des actifs")
    }

    @Test
    fun unCompteNonAdministrateurVoitLAccesRefuse() = runBlocking {
        api.interdit = true
        val vm = api.ecranAdministrationCharge()
        assertTrue(vm.ecran.value.accesRefuse)
        assertNull(vm.ecran.value.erreur)
        assertFalse(vm.ecran.value.chargement)
    }

    @Test
    fun unAutreRefusNeFermePasLEcran() = runBlocking {
        val vm = api.ecranAdministrationCharge()
        vm.changerRole(vm.ecran.value.comptes.first(), true).join()
        assertNotNull(vm.ecran.value.erreur)
        assertFalse(vm.ecran.value.accesRefuse)
    }

    @Test
    fun sansSessionLAdministrationEstIndisponible() = runBlocking {
        val vm = AdministrationSiteViewModel({ null }, Dispatchers.Unconfined)
        vm.charger().join()
        assertEquals(false, vm.ecran.value.disponible)
    }

    @Test
    fun journalEtClesDInvitation() = runBlocking {
        val vm = api.ecranAdministration()
        vm.chargerJournal().join()
        vm.chargerInvitations().join()
        val ecran = vm.ecran.value
        assertEquals(listOf(5L, 4L), ecran.journal.map { it.id })
        assertNull(ecran.journal.first().adminId, "entrée de la ligne de commande")
        assertFalse(ecran.journalASuivre, "page incomplète : pas de suite")
        val cle = ecran.invitations.single()
        assertEquals("École test", cle.workspace?.name)
        assertEquals(1, cle.usedBy.size)
        assertTrue(cle.valid)
    }

    @Test
    fun activationDeLaDoubleAuthentification() = runBlocking {
        val vm = monCompte()
        vm.charger().join()
        val securite = assertNotNull(vm.ecran.value.securite)
        assertTrue(securite.administrateur)
        assertFalse(securite.totpActif)
        assertFalse(securite.sessionValidee, "administrateur sans session validée : pas d'administration")

        vm.ouvrirActivationTotp()
        vm.preparerTotp("faux").join()
        assertNull(vm.ecran.value.preparationTotp)
        assertNotNull(vm.ecran.value.erreur)

        vm.preparerTotp("secret").join()
        assertEquals("JBSWY3DPEHPK3PXP", vm.ecran.value.preparationTotp?.secret)

        vm.confirmerTotp("000000").join()
        assertTrue(vm.ecran.value.codesSecours.isEmpty())
        assertNotNull(vm.ecran.value.preparationTotp, "code faux : le secret reste affiché")

        vm.confirmerTotp("123 456").join()
        assertEquals(listOf("AAAA-BBBB", "CCCC-DDDD"), vm.ecran.value.codesSecours)
        assertTrue(vm.ecran.value.securite!!.sessionValidee)

        vm.fermerActivationTotp()
        assertTrue(vm.ecran.value.codesSecours.isEmpty(), "les codes de secours ne sont montrés qu'une fois")
        assertFalse(vm.ecran.value.activationTotp)
    }
}
