package fr.vetbrain.vetnutri_mp.Compte

import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.apiDeTest
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.routeInconnue
import fr.vetbrain.vetnutri_mp.View.TypesOrganisation
import fr.vetbrain.vetnutri_mp.ViewModel.ActionProtegee
import fr.vetbrain.vetnutri_mp.ViewModel.AnnoncesViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.MembresEspaceViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SectionEspace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/** Membres d'un espace partagé : client de l'API et écran de « Mon compte ». */
class MembresEspaceTest {

    /** Relectures de la liste des espaces demandées aux autres écrans. */
    private var relectures = 0

    private fun modele(
        serveur: FauxServeurMembres,
        enregistrer: suspend (contenu: String, nom: String) -> Boolean = { _, _ -> true }
    ) = MembresEspaceViewModel(
        { ClientMembres(serveur) }, { relectures++ }, Dispatchers.Unconfined,
        { Instant.parse("2026-12-15T08:00:00Z") }, enregistrer
    )

    private suspend fun MembresEspaceViewModel.ouvrirEspace(id: String) =
        ouvrir(ecran.value.espaces!!.single { it.id == id }).join()

    /** Liste chargée et [espace] ouvert : la clinique ou l'école. */
    private suspend fun ouvert(
        serveur: FauxServeurMembres,
        espace: String = "cli",
        enregistrer: suspend (contenu: String, nom: String) -> Boolean = { _, _ -> true }
    ) = modele(serveur, enregistrer).also {
        it.charger().join()
        it.ouvrirEspace(espace)
    }

    /** Le compte est responsable de l'école, sur un serveur à jour. */
    private fun ecoleDirigee() = FauxServeurMembres(roleEcole = "responsable", complet = true)

    private val MembresEspaceViewModel.prof get() = ecran.value.membres.single { it.userId == "prof" }

    /** Mot de passe et code de double authentification acceptés. */
    private suspend fun MembresEspaceViewModel.confirmerAvecCode() = confirmerIdentite("bon", "123456").join()

    @Test
    fun responsableDonneLeRoleVeterinaireAUnEnseignantDeLaClinique() = runBlocking {
        val serveur = FauxServeurMembres()
        val vm = modele(serveur)
        vm.charger().join()
        // L'espace personnel ne se partage pas : il n'est pas proposé.
        assertEquals(listOf("cli", "eco"), vm.ecran.value.espaces?.map { it.id })

        vm.ouvrirEspace("cli")
        assertTrue(vm.ecran.value.gestion)
        val enseignant = vm.prof
        assertEquals("enseignant", enseignant.profession)
        assertEquals("assistant", enseignant.role)

        vm.changerRole(enseignant, RoleEspace.VETERINAIRE).join()
        assertEquals("""{"role":"veterinaire"}""", serveur.dernierCorps)
        assertEquals("veterinaire", vm.prof.role)
        assertNotNull(vm.ecran.value.message)
        assertNull(vm.ecran.value.erreur)

        // Même rôle : rien ne part.
        val avant = serveur.appels.size
        vm.changerRole(vm.prof, RoleEspace.VETERINAIRE).join()
        assertEquals(avant, serveur.appels.size)
    }

    @Test
    fun retraitDUnMembreEtRefusDuServeurAffiche() = runBlocking {
        val serveur = FauxServeurMembres()
        val vm = ouvert(serveur)

        serveur.refus = "Un espace garde au moins un responsable."
        vm.retirer(vm.prof).join()
        assertEquals("Un espace garde au moins un responsable.", vm.ecran.value.erreur)
        assertEquals(2, vm.ecran.value.membres.size)
        assertFalse(vm.ecran.value.chargement)

        serveur.refus = null
        vm.retirer(vm.prof).join()
        assertTrue("DELETE /workspaces/cli/members/prof" in serveur.appels)
        assertEquals(listOf("moi"), vm.ecran.value.membres.map { it.userId })
        assertNull(vm.ecran.value.erreur)
    }

    @Test
    fun cleCreeeMontreeUneFoisPuisRevoquee() = runBlocking {
        val serveur = FauxServeurMembres()
        val vm = ouvert(serveur)

        // Saisie hors bornes : refusée sur le poste, rien ne part.
        val avant = serveur.appels.size
        vm.creerCle(RoleEspace.VETERINAIRE, 0, 1).join()
        vm.creerCle(RoleEspace.VETERINAIRE, 30, 0).join()
        assertEquals(avant, serveur.appels.size)
        assertNotNull(vm.ecran.value.erreur)

        vm.creerCle(RoleEspace.VETERINAIRE, 30, 3).join()
        val corps = lireJson(serveur.dernierCorps)
        assertEquals("veterinaire", corps.texte("role"))
        assertEquals("2027-01-14T08:00:00Z", corps.texte("expiresAt"))
        assertEquals(3, corps["maxUses"]?.jsonPrimitive?.int)
        assertEquals("VN-CLE-BRUTE", vm.ecran.value.cleCreee?.key)
        // La liste relue ne porte jamais la clé brute.
        assertNull(vm.ecran.value.cles.single().key)

        vm.oublierCleCreee()
        assertNull(vm.ecran.value.cleCreee)

        vm.revoquerCle(vm.ecran.value.cles.single()).join()
        assertTrue(vm.ecran.value.cles.single().revoquee)

        // Fermer le dialogue oublie membres et clés.
        vm.fermer()
        assertNull(vm.ecran.value.espace)
        assertTrue(vm.ecran.value.cles.isEmpty())
    }

    @Test
    fun responsableRenommeLEspace() = runBlocking {
        val serveur = FauxServeurMembres()
        val vm = ouvert(serveur)

        // Nom vide ou inchangé : rien ne part.
        val avant = serveur.appels.size
        vm.renommer("   ").join()
        assertNotNull(vm.ecran.value.erreur)
        vm.renommer(" Clinique du Parc ").join()
        assertEquals(avant, serveur.appels.size)
        assertEquals(0, relectures)

        vm.renommer("  Clinique des Lilas ").join()
        assertEquals("""{"name":"Clinique des Lilas"}""", serveur.dernierCorps)
        assertEquals("Clinique des Lilas", vm.ecran.value.espace?.name)
        assertEquals("Clinique des Lilas", vm.ecran.value.espaces?.first()?.name)
        assertNull(vm.ecran.value.erreur)
        assertEquals(1, relectures)
    }

    @Test
    fun quitterUnEspaceSaufCeluiQuiEstUtilise() = runBlocking {
        val serveur = FauxServeurMembres()
        val vm = modele(serveur)
        vm.charger().join()

        // L'espace ouvert dans la page (ou associé à l'appareil) ne se quitte pas : rien ne part.
        vm.ouvrirEspace("eco")
        vm.quitter("moi", espaceUtiliseId = "eco").join()
        assertFalse(serveur.ecoleQuittee)
        assertNotNull(vm.ecran.value.erreur)
        assertNotNull(vm.ecran.value.espace)

        vm.quitter("moi", espaceUtiliseId = "cli").join()
        assertTrue(serveur.ecoleQuittee)
        assertNull(vm.ecran.value.espace)
        assertEquals(listOf("cli"), vm.ecran.value.espaces?.map { it.id })
        assertEquals(1, relectures)

        // Refus du serveur (dernier responsable) : l'espace reste, le message est montré.
        vm.ouvrirEspace("cli")
        serveur.refus = "Nommez d'abord un autre responsable."
        vm.quitter("moi", espaceUtiliseId = null).join()
        assertEquals("Nommez d'abord un autre responsable.", vm.ecran.value.erreur)
        assertNotNull(vm.ecran.value.espace)
        assertEquals(1, relectures)
    }

    @Test
    fun simpleMembreVoitLaListeSansDemanderLesCles() = runBlocking {
        val serveur = FauxServeurMembres(roleClinique = "veterinaire")
        val vm = ouvert(serveur)
        assertFalse(vm.ecran.value.gestion)
        assertEquals(2, vm.ecran.value.membres.size)
        assertFalse("GET /workspaces/cli/invitations" in serveur.appels)
        assertNull(vm.ecran.value.erreur)
    }

    @Test
    fun sansSessionRienNEstAffiche() = runBlocking {
        val vm = MembresEspaceViewModel({ null }, dispatcher = Dispatchers.Unconfined)
        vm.charger().join()
        assertNull(vm.ecran.value.espaces)
        assertFalse(vm.ecran.value.chargement)
    }

    @Test
    fun vueDEnsembleDAbordEtJournalParPages() = runBlocking {
        val serveur = FauxServeurMembres()
        val vm = ouvert(serveur)
        assertEquals(SectionEspace.APERCU, vm.ecran.value.section)
        assertEquals(2, vm.ecran.value.apercu!!.membres)
        assertTrue(vm.ecran.value.apercu!!.responsableUnique)
        assertFalse(SectionEspace.ETUDIANTS in vm.ecran.value.sections, "une clinique n'a pas d'étudiants")

        assertFalse(serveur.appels.any { "/log" in it }, "le journal n'est lu que s'il est ouvert")
        vm.choisirSection(SectionEspace.JOURNAL).join()
        assertEquals(50, vm.ecran.value.journal!!.size)
        assertEquals("assistant", vm.ecran.value.journal!!.first().role)
        assertTrue(vm.ecran.value.journalASuivre)
        vm.journalSuivant().join()
        assertEquals(51, vm.ecran.value.journal!!.size)
        assertTrue(vm.ecran.value.journal!!.last().bySite)
        assertFalse(vm.ecran.value.journalASuivre)

        // La section choisie reste après une action qui relit l'espace
        vm.choisirSection(SectionEspace.MEMBRES).join()
        vm.changerRole(vm.prof, RoleEspace.LECTURE).join()
        assertEquals(SectionEspace.MEMBRES, vm.ecran.value.section)
        assertNull(vm.ecran.value.journal, "relu à la prochaine ouverture")
    }

    @Test
    fun simpleMembreOuServeurAnterieurNeVoitQueLesMembres() = runBlocking {
        val simple = FauxServeurMembres()
        val vm = ouvert(simple, "eco")
        assertEquals(listOf(SectionEspace.MEMBRES), vm.ecran.value.sections)
        assertFalse(simple.appels.any { "/overview" in it || "/invitations" in it })

        val ancien = FauxServeurMembres(recent = false)
        val vm2 = ouvert(ancien)
        assertNull(vm2.ecran.value.erreur)
        assertEquals(SectionEspace.MEMBRES, vm2.ecran.value.section)
        val sections = listOf(SectionEspace.MEMBRES, SectionEspace.INVITATIONS, SectionEspace.IDENTITE)
        assertEquals(sections, vm2.ecran.value.sections)
    }

    @Test
    fun adressesDUneListeColleeOuDUnCsv() {
        val csv = "\uFEFFNom;Prénom;N°;Courriel\r\nO'Neil;Léa;42;\"lea.o'neil@etu.test.invalid\"\r\n" +
            "Petit;Tom;43;'tom@etu.test.invalid\r\n"
        val colle = "Zoé <zoe+cours@test.invalid>, TOM@etu.test.invalid; mailto:max@test.invalid. ana@test " +
            "max@@test.invalid"
        val liste = ListeCourriels.lire(csv + colle)
        assertEquals(
            listOf(
                "lea.o'neil@etu.test.invalid", "tom@etu.test.invalid", "zoe+cours@test.invalid", "max@test.invalid"
            ),
            liste.valides
        )
        assertEquals(listOf("ana@test", "max@@test.invalid"), liste.invalides)
        assertEquals(ListeCourriels(emptyList(), emptyList()), ListeCourriels.lire("Nom;Prénom\nPetit;Tom"))
    }

    @Test
    fun inviterUnePromotionParPartiesEtReprendreCeQuiReste() = runBlocking {
        val serveur = FauxServeurMembres(roleEcole = "responsable")
        val vm = ouvert(serveur)
        assertFalse(vm.ecran.value.promotionPossible, "une clinique n'a pas de promotion")
        vm.ouvrirEspace("eco")
        assertTrue(vm.ecran.value.promotionPossible)

        vm.inviterPromotion(60).join()
        assertNotNull(vm.ecran.value.erreur)
        assertTrue(serveur.parties.isEmpty(), "rien à inviter : rien ne part")

        vm.lirePromotion { "Nom;Courriel\nA;a@test.invalid\nB;inscrit@test.invalid" }.join()
        vm.lirePromotion { "C;c@test.invalid\nD;plafond@test.invalid\nE;e@test.invalid\nF;f@faux" }.join()
        vm.lirePromotion { null }.join()
        vm.inviterPromotion(60).join()
        assertNull(vm.ecran.value.erreur)
        assertEquals(listOf(null, "lot-1", "lot-1"), serveur.parties.map { it.first }, "un seul envoi, par parties")
        assertEquals(listOf(2, 2, 1), serveur.parties.map { it.second.size })
        val promotion = vm.ecran.value.promotion
        assertEquals(mapOf("sent" to 3, "enrolled" to 1, "limited" to 1), promotion.bilan)
        assertEquals("plafond@test.invalid\nf@faux", promotion.texte, "seulement ce qui reste à faire")
        assertNull(promotion.avancement)

        // Panne après la première partie : le bilan dit ce qui est parti, la suite reste dans la liste.
        serveur.panneApres = serveur.parties.size + 1
        vm.saisirPromotion("g@test.invalid h@test.invalid i@test.invalid")
        vm.inviterPromotion(60).join()
        assertEquals("Serveur injoignable.", vm.ecran.value.erreur)
        assertEquals(mapOf("sent" to 2), vm.ecran.value.promotion.bilan)
        assertEquals("i@test.invalid", vm.ecran.value.promotion.texte)

        // Un serveur antérieur n'a pas cette invitation.
        val ancien = ouvert(FauxServeurMembres(roleEcole = "responsable", recent = false), "eco")
        assertFalse(ancien.ecran.value.promotionPossible)
    }

    @Test
    fun etudiantsDUneEcoleEtDesinscription() = runBlocking {
        val serveur = FauxServeurMembres(roleEcole = "responsable")
        val vm = ouvert(serveur, "eco")
        assertTrue(SectionEspace.ETUDIANTS in vm.ecran.value.sections)
        vm.choisirSection(SectionEspace.ETUDIANTS).join()
        assertEquals(listOf("e1", "e2"), vm.ecran.value.etudiants!!.map { it.userId })
        vm.retirerEtudiant(vm.ecran.value.etudiants!!.first()).join()
        assertTrue("DELETE /workspaces/eco/students/e1" in serveur.appels)
        assertEquals(listOf("e2"), vm.ecran.value.etudiants!!.map { it.userId })
        assertEquals(SectionEspace.ETUDIANTS, vm.ecran.value.section)
    }

    @Test
    fun invitationParCourriel() = runBlocking {
        val serveur = FauxServeurMembres()
        val vm = ouvert(serveur)
        val avant = serveur.appels.size
        vm.creerCle(RoleEspace.ASSISTANT, 30, 5, "sans arobase").join()
        assertEquals(avant, serveur.appels.size)
        assertNotNull(vm.ecran.value.erreur)

        vm.creerCle(RoleEspace.ASSISTANT, 30, 5, " a@test.invalid ").join()
        val corps = lireJson(serveur.dernierCorps)
        assertEquals("a@test.invalid", corps.texte("email"))
        assertEquals(1, corps["maxUses"]?.jsonPrimitive?.int)
        assertNotNull(vm.ecran.value.message)
        assertNotNull(vm.ecran.value.cleCreee?.key)

        // Courriel non parti : la clé reste à l'écran, à transmettre autrement
        serveur.courrielPart = false
        vm.creerCle(RoleEspace.ASSISTANT, 30, 5, "a@test.invalid").join()
        assertNotNull(vm.ecran.value.erreur)
        assertNotNull(vm.ecran.value.cleCreee?.key)
        // Sans adresse, le champ ne part pas
        vm.creerCle(RoleEspace.ASSISTANT, 30, 5).join()
        assertFalse("email" in serveur.dernierCorps!!)
    }

    @Test
    fun rejoindreUneOrganisationAvecUneCle() = runBlocking {
        val serveur = FauxServeurMembres().apply { ecoleQuittee = true }
        val vm = modele(serveur)
        vm.charger().join()
        assertEquals(listOf("cli"), vm.ecran.value.espaces?.map { it.id })
        vm.rejoindre("  ").join()
        assertEquals(0, relectures)
        vm.rejoindre(" MEMBRE ").join()
        assertEquals("""{"key":"MEMBRE"}""", serveur.dernierCorps)
        assertEquals(listOf("cli", "eco"), vm.ecran.value.espaces?.map { it.id })
        assertEquals(1, relectures, "les autres écrans relisent la liste des espaces")
        val membre = assertNotNull(vm.ecran.value.message)
        vm.rejoindre("ETUDIANT").join()
        assertTrue(vm.ecran.value.message != membre, "un étudiant est inscrit, pas membre")
    }

    @Test
    fun groupesDEtudiantsEtPromotionDesinscrite() = runBlocking {
        val serveur = ecoleDirigee().apply { etudiants += "e3" }
        val vm = ouvert(serveur, "eco")
        assertTrue(vm.ecran.value.groupesPossibles)
        vm.choisirSection(SectionEspace.ETUDIANTS).join()
        vm.creerGroupe(" A3 ").join()
        val a3 = vm.ecran.value.groupes.single()
        assertEquals("A3", a3.name)
        vm.ajouterAuGroupe(a3, listOf("e1", "e2")).join()
        assertEquals(listOf("e1", "e2"), vm.ecran.value.etudiants!!.filter { "A3" in it.groupIds }.map { it.userId })
        assertEquals(2, vm.ecran.value.groupes.single().students)
        vm.retirerDuGroupe(a3, listOf("e2")).join()
        assertEquals(1, vm.ecran.value.groupes.single().students)

        // Une clé d'un autre rôle n'emporte jamais de groupe
        vm.creerCle(RoleEspace.ASSISTANT, 30, 1, groupeId = "A3").join()
        assertFalse("groupId" in serveur.dernierCorps!!)
        vm.creerCle(RoleEspace.ETUDIANT, 30, 1, groupeId = "A3").join()
        assertTrue(""""groupId":"A3"""" in serveur.dernierCorps!!)
        vm.saisirPromotion("a@test.invalid")
        vm.inviterPromotion(30, "A3").join()
        assertTrue(""""groupId":"A3"""" in serveur.dernierCorps!!)

        vm.choisirSection(SectionEspace.ETUDIANTS).join()
        vm.retirerEtudiants(listOf("e1", "e2")).join()
        assertEquals(listOf("e3"), vm.ecran.value.etudiants!!.map { it.userId })
        vm.supprimerGroupe(a3).join()
        assertEquals(emptyList(), vm.ecran.value.groupes)

        // Serveur antérieur : ni groupes, ni section de sécurité
        val ancien = ouvert(FauxServeurMembres(roleEcole = "responsable"), "eco")
        assertFalse(ancien.ecran.value.groupesPossibles)
        assertFalse(SectionEspace.SECURITE in ancien.ecran.value.sections)
    }

    @Test
    fun exportFermetureEtDoubleAuthentificationRedemandentLIdentite() = runBlocking {
        val serveur = ecoleDirigee()
        val fichiers = mutableListOf<Pair<String, String>>()
        val vm = ouvert(serveur, "eco") { contenu, nom -> fichiers.add(nom to contenu) }
        assertTrue(SectionEspace.SECURITE in vm.ecran.value.sections)

        vm.demanderIdentite(ActionProtegee.EXPORTER)
        vm.confirmerIdentite("faux", "").join()
        assertNotNull(vm.ecran.value.erreur)
        assertFalse(vm.ecran.value.totpDemande)
        vm.confirmerIdentite("bon", "").join()
        assertTrue(vm.ecran.value.totpDemande, "le code n'est demandé que si le serveur le veut")
        assertEquals(ActionProtegee.EXPORTER, vm.ecran.value.actionProtegee)
        vm.confirmerIdentite("bon", " 123456 ").join()
        assertNull(vm.ecran.value.actionProtegee)
        assertEquals("vetnutri-organisation-2026-12-15.json", fichiers.single().first)

        vm.demanderIdentite(ActionProtegee.FERMER)
        assertFalse(vm.ecran.value.totpDemande)
        vm.confirmerIdentite("bon", "").join()
        assertNull(serveur.closingAt)
        vm.confirmerAvecCode()
        assertEquals("2027-01-14T08:00:00Z", vm.ecran.value.espace!!.closingAt)
        assertEquals("2027-01-14T08:00:00Z", vm.ecran.value.espaces!!.first { it.id == "eco" }.closingAt)
        assertEquals(1, relectures)

        // Le bandeau l'annonce, et se masque
        val bandeau = AnnoncesViewModel({ null }, { ClientMembres(serveur) }, Dispatchers.Unconfined)
        bandeau.charger().join()
        val fermeture = bandeau.ecran.value.fermeturesVisibles.single()
        bandeau.masquer(fermeture)
        bandeau.charger().join()
        assertEquals(emptyList(), bandeau.ecran.value.fermeturesVisibles)

        vm.annulerFermeture().join()
        assertNull(vm.ecran.value.espace!!.closingAt)

        vm.exigerDoubleAuthentification().join()
        assertNotNull(vm.ecran.value.espace!!.totpRequiredFrom)
        vm.demanderIdentite(ActionProtegee.LEVER_TOTP)
        vm.confirmerIdentite("bon", "").join()
        assertNotNull(vm.ecran.value.espace!!.totpRequiredFrom)
        vm.confirmerAvecCode()
        assertNull(vm.ecran.value.espace!!.totpRequiredFrom)
    }

    @Test
    fun organisationTransmiseAUnAutreMembre() = runBlocking<Unit> {
        val prof = MembreEspace("prof", "Nom prof")
        val serveur = ecoleDirigee()
        val vm = ouvert(serveur, "eco")

        // Partir de l'espace utilisé : refusé avant tout appel
        vm.demanderTransmission(prof, RoleEspace.DEPART, "eco")
        assertNotNull(vm.ecran.value.erreur)
        assertNull(vm.ecran.value.actionProtegee)

        vm.choisirSection(SectionEspace.SECURITE).join()
        vm.demanderTransmission(prof, RoleEspace.VETERINAIRE, "eco")
        vm.confirmerIdentite("bon", "").join()
        assertEquals("responsable", serveur.roleEcole)
        assertNotNull(vm.ecran.value.transmission, "le choix reste pendant la saisie du code")
        vm.confirmerAvecCode()
        assertEquals("veterinaire", vm.ecran.value.espace!!.role)
        assertTrue(""""userId":"prof"""" in serveur.dernierCorps!!)
        assertEquals(listOf(SectionEspace.MEMBRES), vm.ecran.value.sections)
        assertEquals(SectionEspace.MEMBRES, vm.ecran.value.section)
        assertNull(vm.ecran.value.transmission)
        assertNotNull(vm.ecran.value.message)
        assertEquals(1, relectures)

        // Transmettre et partir : l'espace disparaît de la liste
        val vm2 = ouvert(ecoleDirigee(), "eco")
        vm2.demanderTransmission(prof, RoleEspace.DEPART, "perso")
        vm2.confirmerIdentite("bon", "").join()
        vm2.confirmerAvecCode()
        assertNull(vm2.ecran.value.espace)
        assertTrue(vm2.ecran.value.espaces!!.none { it.id == "eco" })
        assertNotNull(vm2.ecran.value.message)
    }

    @Test
    fun annoncesDuSiteDansLaLangueDeLInterface() = runBlocking {
        var reponse: () -> String = {
            """{"notices":[{"id":"n1","kind":"maintenance","fr":"Ce soir","en":"Tonight","zh":null,
                "startsAt":null,"endsAt":null}],
                "news":[{"id":"a1","kind":"news","fr":"Nouveau cours","startsAt":"2026-12-30T08:00:00Z"}]}"""
        }
        val api = apiDeTest { methode, chemin, _ ->
            assertEquals("GET /notices", "$methode $chemin")
            reponse()
        }
        val annonce = ClientAnnonces(api).enCours().notices.single()
        assertEquals(listOf("Ce soir", "Tonight", "Tonight"), listOf("fr", "en", "zh").map { annonce.texte(it) })
        val vm = AnnoncesViewModel({ ClientAnnonces(api) }, dispatcher = Dispatchers.Unconfined)
        vm.charger().join()
        vm.masquer(annonce)
        assertEquals(emptyList(), vm.ecran.value.annoncesVisibles)
        assertEquals(listOf("Nouveau cours"), vm.ecran.value.actualites.map { it.fr }, "pas en bandeau")
        // Panne : ce qui est affiché reste ; serveur antérieur : rien
        reponse = { throw SyncException("Serveur injoignable.") }
        vm.charger().join()
        assertEquals(1 to 1, vm.ecran.value.annonces.size to vm.ecran.value.actualites.size)
        reponse = { """{"notices":[]}""" }
        assertEquals(ReponseAnnonces(), ClientAnnonces(api).enCours(), "serveur sans actualités")
        reponse = { routeInconnue() }
        assertEquals(ReponseAnnonces(), ClientAnnonces(api).enCours())
    }

    @Test
    fun roleVeterinaireSAppelleEnseignantDansUneEcole() {
        assertEquals("sync.role.enseignant", RoleEspace.cleLibelle("veterinaire", TypeOrganisation.ENSEIGNEMENT))
        assertEquals("sync.role.veterinaire", RoleEspace.cleLibelle("veterinaire", TypeOrganisation.CLINIQUE))
        assertEquals("sync.role.responsable", RoleEspace.cleLibelle("responsable", TypeOrganisation.ENSEIGNEMENT))
        // La clé « étudiant » n'existe que pour une école.
        assertTrue(RoleEspace.ETUDIANT in RoleEspace.pourCle(TypeOrganisation.ENSEIGNEMENT))
        assertFalse(RoleEspace.ETUDIANT in RoleEspace.pourCle(TypeOrganisation.CLINIQUE))
        assertFalse(CleInvitation(id = "c", maxUses = 3, uses = 1).epuisee)
        assertTrue(CleInvitation(id = "c", maxUses = 3, uses = 3).epuisee)
    }

    @Test
    fun organisationPourLesCliniquesEtExamensPourLEnseignement() {
        val perso = EspaceApi("p", "personal", "Espace personnel", "responsable")
        val clinique = EspaceApi("c", "cabinet", "Clinique des Alpes", "responsable")
        val ecole = EspaceApi("e", "ecole", "École vétérinaire", "veterinaire")
        with(TypesOrganisation) {
            // Sans clinique : la section reste celle des examens (étudiant compris)
            assertFalse(aUneClinique(listOf(perso)))
            assertTrue(avecExamens(listOf(perso), etudiant = false))
            // École seule : examens d'abord, gestion de l'établissement en plus
            assertFalse(aUneOrganisation(listOf(perso)))
            assertTrue(aUneOrganisation(listOf(perso, ecole)))
            assertTrue(avecExamens(listOf(perso, ecole), etudiant = false))
            // Clinique seule : section Organisation, sans onglet Examens
            assertTrue(aUneClinique(listOf(perso, clinique)))
            assertFalse(avecExamens(listOf(perso, clinique), etudiant = false))
            // Clinique et école, ou clinique et étudiant inscrit : les deux onglets
            assertTrue(avecExamens(listOf(clinique, ecole), etudiant = false))
            assertTrue(avecExamens(listOf(clinique), etudiant = true))
        }
    }
}
