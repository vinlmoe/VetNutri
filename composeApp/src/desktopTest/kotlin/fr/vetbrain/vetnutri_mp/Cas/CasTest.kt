package fr.vetbrain.vetnutri_mp.Cas

import fr.vetbrain.vetnutri_mp.Compte.AuteurLigne
import fr.vetbrain.vetnutri_mp.Compte.AuteursConsultation
import fr.vetbrain.vetnutri_mp.Data.NOM_ANIMAL_ANONYME
import fr.vetbrain.vetnutri_mp.Data.lireFichier
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Sync.AppelApi
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.apiDeTest
import fr.vetbrain.vetnutri_mp.Utils.lireJson
import fr.vetbrain.vetnutri_mp.Utils.requis
import fr.vetbrain.vetnutri_mp.Utils.routeInconnue
import fr.vetbrain.vetnutri_mp.Utils.textes
import fr.vetbrain.vetnutri_mp.ViewModel.CasViewModel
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
 * Écran des cas contre un faux serveur : envoi, lien et commentaires, cas vivant, boîte de dépôt,
 * boîte de réception, annuaire et co-auteurs.
 */
class CasTest {
    private val api = FauxServeurCas()

    @BeforeTest
    fun francais() = LocalizationManager.initialize("fr")

    private fun modele(api: AppelApi = this.api, auteurs: Map<String, AuteursConsultation> = emptyMap()) =
        CasViewModel({ ClientCas(api) }, { "https://vetnutri.fr" }, Dispatchers.Unconfined) { auteurs }

    private suspend fun CasViewModel.envoyerCas(
        options: OptionsEnvoiCas = OptionsEnvoiCas(),
        titre: String = "Rex",
        message: String = "",
        exporter: suspend () -> String = { exportDeCas() }
    ) = envoyer(titre, message, "a-1", anonymiser = true, options, exporter).join()

    @Test
    fun lesContactsSontProposesSansDoublon() {
        val petit = ContactCas("u-petit", "Dr Petit", workspace = "Clinique des Tilleuls")
        val contacts = ContactsCas(
            recent = listOf(
                ContactCas("u-martin", "Dr Martin", lastAt = "2026-12-10T10:00:00Z"), petit.copy(workspace = null)
            ),
            colleagues = listOf(petit, ContactCas("u-roux", "Dr Roux", workspace = "Clinique des Tilleuls"))
        )
        assertEquals(listOf("u-martin", "u-petit", "u-roux"), contacts.suggestions().map { it.userId })
        val vm = modele()
        vm.ajouterContact(petit)
        vm.ajouterContact(petit)
        assertEquals(listOf("u-petit"), vm.ecran.value.destinatairesChoisis.map { it.userId })
        assertEquals("Clinique des Tilleuls", vm.ecran.value.destinatairesChoisis.single().structure)
    }

    @Test
    fun envoiLienPuisCommentairesAccroches() = runBlocking {
        val vm = modele()

        vm.envoyerCas(OptionsEnvoiCas(joursValidite = 30), message = "Votre avis ?")
        assertEquals("https://vetnutri.fr/#cas=JETON", vm.ecran.value.lienCree)
        val envoye = assertNotNull(api.contenu)
        assertFalse(envoye.contains("Mme Durand"), "le propriétaire ne part pas")
        assertTrue(envoye.contains("c-2"), "la fiche entière part")
        assertEquals(listOf("k-1"), vm.ecran.value.envoyes.map { it.id })

        // Le destinataire colle le lien : le cas et son contenu sont remis à la fiche animal
        var ouverts = 0
        vm.ouvrirLien("mauvais lien") { ouverts++ }.join()
        assertNotNull(vm.ecran.value.erreur)
        assertNull(vm.ecran.value.ouvert)
        var recu: CasEnvoye? = null
        vm.ouvrirLien(vm.ecran.value.lienCree!!) {
            recu = it
            ouverts++
        }.join()
        assertEquals(1, ouverts)
        assertEquals(api.contenu, recu?.content)
        assertEquals("k-1", vm.ecran.value.ouvert?.id)
        assertNull(vm.ecran.value.animalOuvert, "aucune fiche ne montre encore le cas")
        vm.rattacher("copie-k-1-0-a-1")
        assertEquals("copie-k-1-0-a-1", vm.ecran.value.animalOuvert)

        vm.commenter(AncreCas.LIGNE, "l-r-1", NatureCommentaire.ERREUR, "  ").join()
        assertTrue(vm.ecran.value.commentaires.isEmpty(), "un commentaire vide ne part pas")
        vm.commenter(AncreCas.LIGNE, "l-r-1", NatureCommentaire.ERREUR, "Quantité trop élevée").join()
        val commentaire = vm.ecran.value.commentaires.single()
        assertEquals("l-r-1", commentaire.anchorId)
        assertEquals(NatureCommentaire.ERREUR, commentaire.kind)

        vm.commenter(AncreCas.LIGNE, "l-r-1", NatureCommentaire.REMARQUE, "Corrigé", parentId = commentaire.id).join()
        assertEquals(commentaire.id, vm.ecran.value.commentaires.last().parentId)

        vm.traiter(commentaire, true).join()
        assertTrue(vm.ecran.value.commentaires.first().resolved)

        // Le commentaire supprimé emporte sa réponse
        vm.supprimerCommentaire(commentaire).join()
        assertTrue(vm.ecran.value.commentaires.isEmpty())

        vm.fermer().join()
        assertNull(vm.ecran.value.ouvert)
        assertNull(vm.ecran.value.animalOuvert)
        vm.retirerLien(vm.ecran.value.envoyes.single()).join()
        assertTrue(api.retire)
        assertTrue(vm.ecran.value.envoyes.single().revoked)
    }

    @Test
    fun unCasVivantSuitLaFicheEtUnCasFigeNeBougePas() = runBlocking {
        val vm = modele()
        var fiche = exportDeCas()

        vm.envoyerCas(OptionsEnvoiCas(vivant = true)) { fiche }
        assertTrue(api.vivant)
        assertEquals(listOf("k-1"), vm.ecran.value.casVivants("a-1").map { it.id })
        assertTrue(vm.ecran.value.casVivants("autre").isEmpty())

        // Fiche quittée sans changement : rien ne repart ; un autre animal ne touche pas au cas
        vm.actualiserCasVivants("a-1") { fiche }.join()
        vm.actualiserCasVivants("autre") { error("pas d'export pour un animal sans cas vivant") }.join()
        assertEquals(0, api.misesAJour)

        // Fiche modifiée : le cas reçoit la nouvelle fiche, toujours anonymisée
        fiche = fiche.replace("Surpoids", "Surpoids, régime revu")
        vm.actualiserCasVivants("a-1") { fiche }.join()
        assertEquals(1, api.misesAJour)
        val renvoye = assertNotNull(api.contenu)
        assertTrue(renvoye.contains("régime revu"))
        assertFalse(renvoye.contains("Mme Durand"))
        assertNotNull(vm.ecran.value.envoyes.single().updatedAt)
        vm.actualiserCasVivants("a-1") { fiche }.join()
        assertEquals(1, api.misesAJour, "un contenu déjà envoyé ne repart pas")

        // Un cas figé n'est jamais renvoyé
        val fige = FauxServeurCas()
        val vmFige = modele(fige)
        vmFige.envoyerCas { fiche }
        vmFige.actualiserCasVivants("a-1") { error("un cas figé ne demande pas d'export") }.join()
        assertEquals(0, fige.misesAJour)
        assertNull(vmFige.ecran.value.erreur)
    }

    @Test
    fun unCasVivantRenvoyeGardeLeNomCommeALEnvoi() = runBlocking {
        suspend fun nomRenvoye(vm: CasViewModel, motif: String): String {
            vm.actualiserCasVivants("a-1") { exportDeCas().replace("Surpoids", motif) }.join()
            return lireFichier(api.contenu).animals.single().name
        }
        val garde = modele()
        garde.envoyerCas(OptionsEnvoiCas(vivant = true))
        assertEquals("Rex", lireFichier(api.contenu).animals.single().name)
        assertEquals("Rex", nomRenvoye(garde, "Contrôle 1"))
        // Application rouverte : le titre du cas (« Rex ») dit que le nom était gardé
        assertEquals("Rex", nomRenvoye(modele(), "Contrôle 2"))

        val retire = modele()
        retire.envoyerCas(OptionsEnvoiCas(vivant = true, garderNomAnimal = false))
        assertEquals(NOM_ANIMAL_ANONYME, nomRenvoye(retire, "Contrôle 3"))
        assertEquals(3, api.misesAJour)
    }

    @Test
    fun laBoiteDeDepotDUnEnseignantRecoitLeCas() = runBlocking {
        // Adresse du site terminée par une barre : une seule dans le lien
        val enseignant = CasViewModel({ ClientCas(api) }, { "https://vetnutri.fr/" }, Dispatchers.Unconfined)
        enseignant.creerBoite("  ").join()
        assertTrue(api.boites.isEmpty())
        enseignant.creerBoite("TD nutrition A3").join()
        val boite = enseignant.ecran.value.boites.single()
        val lien = enseignant.lienDeLaBoite(boite)
        assertEquals("https://vetnutri.fr/#depot=BOITE-0", lien)
        assertTrue(estLienDeDepot(lien))
        assertFalse(estLienDeDepot("https://vetnutri.fr/#cas=JETON"))

        // L'étudiant colle le lien de dépôt là où s'ouvrent les cas : rien ne s'ouvre, le lien est gardé
        val etudiant = modele()
        etudiant.ouvrirLien(lien) { error("un lien de dépôt n'ouvre aucun cas") }.join()
        assertEquals(lien, etudiant.ecran.value.dernierDepot)
        assertEquals("Pr Martin", etudiant.ecran.value.boiteVerifiee?.owner?.displayName)
        assertNotNull(etudiant.ecran.value.message)

        // Un lien de dépôt faux n'envoie rien
        etudiant.envoyerCas(OptionsEnvoiCas(depot = "https://vetnutri.fr/#depot=INCONNU"))
        assertNull(api.contenu)
        assertNotNull(etudiant.ecran.value.erreur)

        etudiant.envoyerCas(OptionsEnvoiCas(depot = lien))
        assertEquals(lien, api.depot)
        assertEquals("TD nutrition A3", etudiant.ecran.value.depotFait?.title)
        assertNull(etudiant.ecran.value.erreur)

        enseignant.supprimerBoite(boite).join()
        assertTrue(enseignant.ecran.value.boites.isEmpty())
    }

    @Test
    fun sansCompteLEcranLExplique() = runBlocking {
        val vm = CasViewModel({ null }, { "https://vetnutri.fr" }, Dispatchers.Unconfined)
        vm.charger().join()
        assertFalse(vm.ecran.value.disponible)
        assertNull(vm.ecran.value.erreur)
    }

    @Test
    fun boiteDeReceptionFiltreeParEtatEtRecherche() {
        fun recu(id: String, etat: String, de: String = "Léa") =
            CasEnvoye(id = id, title = "Cas $id", status = etat, sender = PersonneCas("u", de))
        val recus = listOf(
            recu("a", EtatCas.A_TRAITER).copy(unread = true, dropbox = "TD A3"),
            recu("b", EtatCas.EN_COURS, de = "Dr Élodie"),
            recu("c", EtatCas.AVIS_RENDU),
            // Avis rendu, puis réponse de l'auteur : le cas revient dans « À traiter »
            recu("d", EtatCas.AVIS_RENDU).copy(newComments = 2)
        )
        // Un cas en cours (premier commentaire fait) reste à traiter jusqu'à l'avis rendu
        assertEquals(listOf("a", "b", "d"), recus.filtres(FiltreReception.A_TRAITER).map { it.id })
        assertEquals(listOf("b"), recus.filtres(FiltreReception.EN_COURS).map { it.id })
        assertEquals(listOf("c"), recus.filtres(FiltreReception.AVIS_RENDUS).map { it.id })
        assertEquals(4, recus.filtres(FiltreReception.TOUS).size)
        // Recherche sans accents ni casse : auteur, boîte de dépôt
        assertEquals(listOf("b"), recus.filtres(FiltreReception.TOUS, "elodie").map { it.id })
        assertEquals(listOf("a"), recus.filtres(FiltreReception.TOUS, "td a3").map { it.id })
        assertEquals(2, recus.nouveautes())

        val martin = DestinataireCas(displayName = "Pr Martin")
        val envoyes = listOf(CasEnvoye(id = "e", title = "Chat obèse", mine = true, recipients = listOf(martin)))
        assertEquals(listOf("e"), envoyes.recherches("martin").map { it.id })
        assertTrue(envoyes.recherches("dupont").isEmpty())
    }

    @Test
    fun leDestinataireDitOuIlEnEst() = runBlocking {
        var etat = EtatCas.A_TRAITER
        val appels = mutableListOf<String>()
        fun cas() =
            """{"id": "k-1", "title": "Rex", "mine": false, "status": "$etat", "unread": true, "newComments": 1}"""
        val api = apiDeTest { methode, chemin, corps ->
            appels += "$methode $chemin"
            when (chemin) {
                "/cases" -> """{"sent": [], "received": [${cas()}]}"""
                "/case-dropboxes" -> """{"dropboxes": []}"""
                "/cases/k-1/status" -> {
                    etat = lireJson(corps).requis("status")
                    """{"case": ${cas()}}"""
                }
                else -> routeInconnue()
            }
        }
        val vm = CasViewModel({ ClientCas(api) }, { "https://vetnutri.fr" }, Dispatchers.Default)
        // Pastille de l'icône : lecture silencieuse, sans barre de progression
        vm.chargerEnSilence().join()
        assertEquals(1, vm.ecran.value.nouveautes)
        assertFalse(vm.ecran.value.chargement)
        val recu = vm.ecran.value.recus.single()
        assertTrue(recu.unread)

        vm.changerEtat(recu, EtatCas.AVIS_RENDU).join()
        assertNull(vm.ecran.value.erreur)
        assertEquals(EtatCas.AVIS_RENDU, vm.ecran.value.recus.single().status)
        assertTrue("POST /cases/k-1/status" in appels)

        // Filtre et onglet gardés par le modèle (aller-retour vers la fiche)
        vm.choisirOnglet(1)
        vm.choisirFiltre(FiltreReception.TOUS)
        assertEquals(1, vm.ecran.value.onglet)
        assertEquals(FiltreReception.TOUS, vm.ecran.value.filtre)
    }

    @Test
    fun unEtudiantAdresseSonCasAUnEnseignantDeLAnnuaire() = runBlocking {
        val requetes = mutableListOf<Pair<String, String?>>()
        val api = apiDeTest { methode, chemin, corps ->
            val appel = "$methode $chemin"
            requetes += appel to corps
            when {
                chemin == "/directory/me" -> """{"entry": null, "allowed": false, "kind": null}"""
                chemin.startsWith("/directory") -> """{"entries": [
                    {"userId": "u-1", "displayName": "Pr Paul", "kind": "enseignant", "specialties": ["nutrition"],
                     "structure": "École", "acceptsCases": true},
                    {"userId": "u-2", "displayName": "Dr Fermé", "kind": "veterinaire", "acceptsCases": false}]}"""
                appel == "GET /case-notifications" -> """{"mail": "each"}"""
                chemin == "/case-notifications" -> corps!!
                appel == "POST /cases" -> """{"case": {"id": "k-9", "title": "Rex", "mine": true}, "token": "T"}"""
                else -> routeInconnue()
            }
        }
        val vm = modele(api)

        // Un étudiant ne s'inscrit pas : les enseignants lui sont proposés d'abord
        vm.chargerAnnuaire().join()
        assertEquals("GET /directory?kind=enseignant", requetes.last().first)
        assertEquals(listOf("u-1", "u-2"), vm.ecran.value.annuaire.map { it.userId })
        assertFalse(assertNotNull(vm.ecran.value.monAnnuaire).allowed)
        assertEquals(CourrielsCas.CHAQUE, vm.ecran.value.courriels)
        vm.chercherAnnuaire(" élodie lyon ", null, "nephrologie").join()
        assertEquals("GET /directory?q=%C3%A9lodie%20lyon&specialty=nephrologie", requetes.last().first)

        // Un compte qui ne prend pas de cas ne se choisit pas ; pas de doublon
        val (paul, ferme) = vm.ecran.value.annuaire
        vm.ajouterDestinataire(ferme)
        assertTrue(vm.ecran.value.destinatairesChoisis.isEmpty())
        vm.ajouterDestinataire(paul)
        vm.ajouterDestinataire(paul)
        assertEquals(listOf("u-1"), vm.ecran.value.destinatairesChoisis.map { it.userId })

        vm.envoyerCas(OptionsEnvoiCas(destinataires = listOf("u-1"), urgence = UrgenceCas.SOUS_48H))
        val envoi = lireJson(requetes.last().second)
        assertEquals(listOf("u-1"), envoi.textes("recipients"))
        assertEquals("soon", envoi.texte("urgency"))
        assertEquals(listOf("Pr Paul"), vm.ecran.value.adresseA)
        assertTrue(vm.ecran.value.destinatairesChoisis.isEmpty(), "le choix ne vaut que pour cet envoi")
        vm.oublierLien()
        assertTrue(vm.ecran.value.adresseA.isEmpty())

        // Sans destinataire, l'urgence ne part pas
        vm.envoyerCas(OptionsEnvoiCas(urgence = UrgenceCas.URGENT))
        val simple = lireJson(requetes.last().second)
        assertNull(simple["recipients"])
        assertNull(simple["urgency"])

        vm.choisirCourriels(CourrielsCas.AUCUN).join()
        assertEquals(CourrielsCas.AUCUN, vm.ecran.value.courriels)

        // Serveur sans annuaire : l'onglet le dit, sans erreur
        val ancien = modele(apiDeTest { _, _, _ -> routeInconnue() })
        ancien.chargerAnnuaire().join()
        assertFalse(ancien.ecran.value.annuaireDisponible)
        assertNull(ancien.ecran.value.erreur)
        assertEquals(TypeAnnuaire.ENSEIGNANT, MonAnnuaire(allowed = false).typeProposeParDefaut())
        assertNull(MonAnnuaire(allowed = true).typeProposeParDefaut())
    }

    @Test
    fun retourDeRefereEtEnvoiParAdresse() = runBlocking {
        var envoye: String? = null
        val api = apiDeTest { methode, chemin, corps ->
            when ("$methode $chemin") {
                "GET /cases" -> """{"sent": [], "received": [
                    {"id": "0f8fad5b-d9cb-469f-a165-70867728950e", "title": "Rex", "mine": false,
                     "sender": {"userId": "u-7", "displayName": "Dr Traitant"}},
                    {"id": "k-2", "title": "Retour : Félix", "mine": false, "readOnly": true,
                     "replyTo": {"id": "k-1", "title": "Félix"}, "invitations": [{"email": "a@b.fr"}]}]}"""
                "GET /case-dropboxes" -> """{"dropboxes": []}"""
                "POST /cases" -> {
                    envoye = corps
                    """{"case": {"id": "k-3", "title": "Retour", "mine": true}, "token": "T"}"""
                }
                else -> routeInconnue()
            }
        }
        val vm = modele(api)
        vm.charger().join()
        val (origine, retour) = vm.ecran.value.recus
        assertTrue(retour.readOnly)
        assertEquals("Félix", retour.replyTo?.title)

        // La fiche dupliquée d'un cas reçu propose le retour à son auteur ; une autre fiche, non
        assertEquals(origine, casRecuDOrigine("copie-0f8fad5b-d9cb-469f-a165-70867728950e-1-a-1", vm.ecran.value.recus))
        assertNull(casRecuDOrigine("a-1", vm.ecran.value.recus))

        val options = OptionsEnvoiCas(
            reponseA = origine.id, lectureSeule = true,
            courriels = listOf(" Confrere@Exemple.fr ", "confrere@exemple.fr"), urgence = UrgenceCas.URGENT
        )
        vm.envoyerCas(options, titre = "Retour : Rex")
        val corps = lireJson(envoye)
        assertEquals(origine.id, corps.texte("replyTo"))
        assertEquals("true", corps.texte("readOnly"))
        assertEquals(listOf("Confrere@Exemple.fr"), corps.textes("emails"), "une adresse, une fois")
        assertEquals("urgent", corps.texte("urgency"))
        assertEquals(listOf("Confrere@Exemple.fr", "Dr Traitant"), vm.ecran.value.adresseA)

        assertTrue(adresseValide(" a.b@exemple.fr "))
        assertFalse(adresseValide("a.b@exemple"))
        assertFalse(adresseValide("a b@exemple.fr"))
    }

    @Test
    fun coAuteursEtMiseAJourDUnCasFigeDansLeMemeFil() = runBlocking {
        val requetes = mutableListOf<Pair<String, String?>>()
        val api = apiDeTest { methode, chemin, corps ->
            val appel = "$methode $chemin"
            if (methode != "GET") requetes += appel to corps
            when (appel) {
                "GET /cases" -> """{"sent": [], "received": [{"id": "k-9", "title": "Rex", "mine": false,
                    "coauthor": true, "animalId": "a-1", "status": "new"}]}"""
                "GET /case-dropboxes" -> """{"dropboxes": []}"""
                "GET /cases/settings" -> """{"importWorkspaceId": null}"""
                "PUT /cases/settings" -> """{"importWorkspaceId": "w-clinique"}"""
                "POST /cases" -> """{"case": {"id": "k-1", "title": "Rex", "mine": true}, "token": "T"}"""
                "POST /cases/k-1/content" -> """{"case": {"id": "k-1", "title": "Rex", "mine": true,
                    "updatedAt": "2026-12-16T10:00:00Z"}}"""
                else -> routeInconnue()
            }
        }
        val auteurs = AuteursConsultation(
            consultationId = "c-1", createdBy = AuteurLigne("u-petit", "Dr Petit"),
            updatedBy = AuteurLigne("u-roux", "Dr Roux")
        )
        val vm = modele(api, mapOf("c-1" to auteurs))

        // Co-auteur : suit le cas, ne le « traite » pas tant qu'il n'y a rien de nouveau
        vm.charger().join()
        val suivi = vm.ecran.value.recus.single()
        assertTrue(suivi.coauthor)
        assertEquals(emptyList(), listOf(suivi).filtres(FiltreReception.A_TRAITER))

        // Les comptes des consultations partent comme co-auteurs (le serveur ne garde que les collègues)
        vm.envoyerCas()
        val envoi = lireJson(requetes.last().second)
        assertEquals(listOf("u-petit", "u-roux"), envoi.textes("coAuthors"))

        // Cas figé : « Mettre à jour le cas » renvoie la fiche du moment ; inchangée, rien ne part
        val cas = vm.ecran.value.envoyes.first()
        vm.mettreAJourCas(cas, "a-1") { exportDeCas() }.join()
        assertEquals("POST /cases", requetes.last().first, "fiche inchangée : pas d'envoi")
        vm.mettreAJourCas(cas, "a-1") { exportDeCas().replace("Surpoids", "Surpoids, contrôle à 1 mois") }.join()
        assertEquals("POST /cases/k-1/content", requetes.last().first)
        assertEquals("2026-12-16T10:00:00Z", vm.ecran.value.envoyes.first().updatedAt)

        // Espace des cas reçus
        vm.chargerReglage().join()
        assertTrue(vm.ecran.value.reglageDisponible)
        vm.choisirEspaceDesCas("w-clinique").join()
        assertEquals("w-clinique", vm.ecran.value.espaceDesCas)
    }
}
