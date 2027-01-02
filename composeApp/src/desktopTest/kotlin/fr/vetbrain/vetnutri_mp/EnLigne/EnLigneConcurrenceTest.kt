package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.NutrientQuantity
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.WeightDate
import fr.vetbrain.vetnutri_mp.DataBase.Mappers.toEntity
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.CleSync
import fr.vetbrain.vetnutri_mp.Sync.FauxServeur
import fr.vetbrain.vetnutri_mp.Sync.ReseauException
import fr.vetbrain.vetnutri_mp.Sync.TypeConflit
import fr.vetbrain.vetnutri_mp.Sync.configurerClientSync
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.attendre
import fr.vetbrain.vetnutri_mp.ViewModel.EtatSessionWeb
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Version web face aux écritures faites ailleurs et aux pannes : chaque enregistrement part sur la
 * version où la saisie a été faite (jamais sur celle relue depuis ; fusion des fiches de patients :
 * [EnLigneFusionTest]), la modification de l'identité ne renvoie pas les consultations, une réponse
 * perdue ne crée pas de doublon, une coupure du navigateur (kotlin.Error) devient une erreur réseau,
 * la session perdue ramène à la connexion et la déconnexion n'est affichée que si le serveur l'a faite.
 */
class EnLigneConcurrenceTest {

    private val serveur = FauxServeur()

    private enum class Panne { AVANT_ENVOI, REPONSE_PERDUE }

    /** Panne de la prochaine requête acceptée par [panneSur]. */
    private var panne: Panne? = null
    private var panneSur: (String) -> Boolean = { true }

    /** Client du faux serveur, avec les pannes du navigateur (fetch échoue par un kotlin.Error). */
    private fun client(): HttpClient {
        val traiter = serveur.engine.config.requestHandlers.single()
        return HttpClient(MockEngine { requete ->
            val chemin = "${requete.method.value} ${requete.url.encodedPath.removePrefix("/api/v1")}"
            val p = panne?.takeIf { panneSur(chemin) }
            if (p != null) panne = null
            if (p == Panne.AVANT_ENVOI) throw Error("Fail to fetch")
            traiter(this, requete).also { if (p == Panne.REPONSE_PERDUE) throw Error("Fail to fetch") }
        }) { configurerClientSync() }
    }

    private suspend fun page() = serveur.page(client())

    /** Modification faite depuis un autre poste, puis « Actualiser » sur cette page. */
    private suspend fun ConteneurWeb.actualiserApres(modification: suspend ConteneurWeb.() -> Unit) {
        page().modification()
        magasin.rafraichir()
    }

    private suspend fun ConteneurWeb.creerAnimal(nom: String, proprietaire: String = ""): AnimalEv {
        val animal = AnimalEv(nom = nom, ownerName = proprietaire)
        animaux.saveAnimal(animal)
        return animal(animal.uuid)
    }

    @BeforeTest
    @AfterTest
    fun nettoyer() = UserErrors.dismiss()

    @Test
    fun saisieSurUneVersionDepasseeEstFusionneeMemeApresActualiser() = runBlocking {
        val c = page()
        val ouverte = c.creerAnimal("Rex Relu", "Mme Martin")
        assertEquals(1L, ouverte.versionEnLigne)

        // Un autre poste change le propriétaire (v2) ; la page actualise, le formulaire reste ouvert.
        c.actualiserApres { animaux.saveAnimal(animal(ouverte.uuid).copy(ownerName = "Proprio Autre Poste")) }
        assertEquals(2L, c.magasin.ligne("ANIMALS", CleSync.simple(ouverte.uuid))?.rowVersion)

        val saisie = ouverte.copy(race = "Beagle")
        assertTrue(c.animaux.enregistrerAnimal(saisie))
        // Second enregistrement du même formulaire : rien n'est écrasé.
        c.animaux.saveAnimal(saisie)
        assertEquals("Beagle", serveur.texte("ANIMALS", ouverte.uuid, "race"))
        assertEquals("Proprio Autre Poste", serveur.texte("ANIMALS", ouverte.uuid, "ownerName"))
        assertTrue(c.base.conflits.value.isEmpty())
    }

    @Test
    fun ficheGardeeALEcranSeModifieDeuxFoisSansFauxConflit() = runBlocking {
        // Fiche animal : « Sauvegarder » garde l'animal à l'écran avec la version lue à l'ouverture.
        val c = page()
        val ouverte = c.creerAnimal("Rex Deux Fois", "Mme Martin")
        assertEquals(1L, ouverte.versionEnLigne)
        c.animaux.updateAnimal(ouverte.copy(ownerName = "Mme Dupré"))
        // Deuxième modification sur la même fiche (version 1, dépassée par ce poste seulement).
        c.animaux.updateAnimal(ouverte.copy(ownerName = "Mme Dupré-Lefèvre", summary = "Résumé"))
        assertEquals("Mme Dupré-Lefèvre", serveur.texte("ANIMALS", ouverte.uuid, "ownerName"))
        assertEquals("Résumé", serveur.texte("ANIMALS", ouverte.uuid, "summary"))

        // Une écriture faite ailleurs entre-temps est gardée.
        c.actualiserApres { animaux.saveAnimal(animal(ouverte.uuid).copy(race = "Beagle")) }
        c.animaux.updateAnimal(ouverte.copy(ownerName = "Mme Dupré", summary = "Résumé"))
        assertEquals("Mme Dupré", serveur.texte("ANIMALS", ouverte.uuid, "ownerName"))
        assertEquals("Beagle", serveur.texte("ANIMALS", ouverte.uuid, "race"))
    }

    @Test
    fun modifierLIdentiteNeRenvoiePasLesConsultations() = runBlocking {
        val c = page()
        val animal = c.creerAnimal("Minou Cabinet")
        c.consultations.saveConsultation(ConsultationEv(idAnim = animal.uuid, observation = "v1"))
        val fiche = c.animal(animal.uuid)
        val id = fiche.consultations.single().uuid

        c.actualiserApres { consultations.saveConsultation(consultation(id).copy(observation = "v2 du vétérinaire")) }

        c.animaux.saveAnimal(fiche.copy(id = "C-7"))
        assertEquals("C-7", serveur.texte("ANIMALS", animal.uuid, "id"))
        assertEquals("v2 du vétérinaire", serveur.texte("CONSULTATIONS", id, "observation"))
        assertEquals(2L, serveur.ligne("CONSULTATIONS", CleSync.simple(id))!!.rowVersion)
    }

    @Test
    fun peseeSupprimeeAilleursNEstPasRecreee() = runBlocking {
        val c = page()
        val animal = AnimalEv(nom = "Rex")
        animal.weightHistory += WeightDate(refAnimal = animal.uuid, date = LocalDate(2026, 1, 1), value = 30.0)
        c.animaux.saveAnimal(animal)
        val fiche = c.animal(animal.uuid)
        serveur.supprimerAilleurs("WEIGHT", animal.weightHistory.single().uuid)
        c.magasin.rafraichir()
        c.animaux.saveAnimal(fiche.copy(nom = "Rex II"))
        assertTrue(serveur.vivantes("WEIGHT").isEmpty())
    }

    @Test
    fun consultationOuverteAvantUneEcritureAilleursEstFusionnee() = runBlocking {
        val c = page()
        val nouvelle =
            ConsultationEv(idAnim = c.creerAnimal("Mina").uuid, objectConsult = "Bilan", observation = "v1")
        c.consultations.saveConsultation(nouvelle)
        val id = nouvelle.uuid
        val ouverte = c.consultation(id)
        assertEquals(1L, ouverte.versionEnLigne)

        // Écrit ailleurs pendant que le formulaire est ouvert ; « Actualiser » relit l'espace.
        c.actualiserApres { consultations.saveConsultation(consultation(id).copy(observation = "v2 ailleurs")) }
        assertEquals("v2 ailleurs", c.consultation(id).observation)

        val saisie = ouverte.copy(objectConsult = "Contrôle web").also { it.versionEnLigne = ouverte.versionEnLigne }
        assertTrue(c.consultations.enregistrerConsultation(saisie))
        assertNull(UserErrors.current.value)
        assertEquals(3L, c.consultation(id).versionEnLigne)
        assertEquals("Contrôle web", serveur.texte("CONSULTATIONS", id, "objectConsult"))
        assertEquals("v2 ailleurs", serveur.texte("CONSULTATIONS", id, "observation"))
    }

    @Test
    fun colonnesInchangeesGardentLaValeurDuServeur() = runBlocking {
        val c = page()
        val animal = c.creerAnimal("Rex")
        // Ligne écrite par une autre application : listes de prescription vides en "" (pas "[]").
        val consultation = ConsultationEv(idAnim = animal.uuid, date = LocalDate(2026, 12, 1))
        val ligne = CodecsEnLigne.CONSULTATIONS.ligne(consultation.toEntity())
        val vide = "prescriptionSelectedConseilIdsJson" to JsonPrimitive("")
        serveur.ecrireDirectement("CONSULTATIONS", JsonObject(ligne + vide))
        c.magasin.rafraichir()

        c.consultations.saveConsultation(c.consultation(consultation.uuid).copy(observation = "Vu"))
        assertEquals("Vu", serveur.texte("CONSULTATIONS", consultation.uuid, "observation"))
        assertEquals("", serveur.texte("CONSULTATIONS", consultation.uuid, "prescriptionSelectedConseilIdsJson"))
    }

    @Test
    fun reponsePerdueNeCreePasDeDoublon() = runBlocking {
        val c = page()
        val fiche = c.creerAnimal("Rex")

        // Pesée : le serveur l'applique, la réponse est perdue ; l'utilisateur réessaie.
        fiche.weightHistory += WeightDate(refAnimal = fiche.uuid, date = LocalDate(2026, 12, 13), value = 31.0)
        panneSur = { it == "POST /workspaces/${serveur.espace}/sync" }
        panne = Panne.REPONSE_PERDUE
        assertFailsWith<ReseauException> { c.animaux.saveAnimal(fiche) }
        assertTrue(UserErrors.current.value!!.contains("injoignable"))
        assertEquals(1, serveur.vivantes("WEIGHT").size)
        UserErrors.dismiss()
        c.animaux.saveAnimal(fiche)
        assertEquals(1, serveur.vivantes("WEIGHT").size)
        assertEquals(1, c.animal(fiche.uuid).weightHistory.size)

        // Nouvelle consultation : même chose.
        val consultation = ConsultationEv(idAnim = fiche.uuid, objectConsult = "Contrôle")
        panne = Panne.REPONSE_PERDUE
        assertFailsWith<ReseauException> { c.consultations.saveConsultation(consultation) }
        UserErrors.dismiss()
        c.consultations.saveConsultation(consultation)
        assertEquals(1, serveur.vivantes("CONSULTATIONS").size)
    }

    @Test
    fun coupureDuNavigateurDevientUneErreurReseau() = runBlocking<Unit> {
        val c = serveur.conteneur(client())
        panne = Panne.AVANT_ENVOI
        assertFailsWith<ReseauException> { c.api.connecter("veto@test.invalid", "secret") }

        // Connexion coupée : le bouton redevient actif avec un message, et l'essai suivant passe.
        val session = c.session()
        panne = Panne.AVANT_ENVOI
        session.demarrer()
        assertNotNull(session.attendreEtat<EtatSessionWeb.Connexion>().erreur)
        panne = Panne.AVANT_ENVOI
        session.connecter("veto@test.invalid", "secret", "")
        session.attendreEtat<EtatSessionWeb.Connexion> { !it.enCours && it.erreur != null }
        session.ouvrirEspace()
    }

    @Test
    fun sessionPerdueRameneALaConnexion() = runBlocking {
        val c = serveur.conteneur(client())
        val session = c.session()
        session.ouvrirEspace()
        val fiche = c.creerAnimal("Rex")

        serveur.expirerSessions()
        fiche.weightHistory += WeightDate(refAnimal = fiche.uuid, date = LocalDate(2026, 12, 13), value = 30.0)
        assertFailsWith<ApiException> { c.animaux.saveAnimal(fiche) }
        assertNotNull(session.attendreEtat<EtatSessionWeb.Connexion>().erreur)
        assertNull(c.magasin.espace)
        assertTrue(c.magasin.lignes("ANIMALS").isEmpty())
        // Pas de dialogue « Connexion requise » en plus de l'écran de connexion.
        assertNull(UserErrors.current.value)
    }

    @Test
    fun deconnexionAfficheeSeulementSiLeServeurLAFaite() = runBlocking {
        val c = serveur.conteneur(client())
        val session = c.session()
        session.ouvrirEspace()
        c.creerAnimal("Rex")

        // Réseau coupé : la session reste ouverte sur le serveur, la page le dit et reste dans l'espace.
        panneSur = { it == "POST /auth/logout" }
        panne = Panne.AVANT_ENVOI
        session.deconnecter()
        attendre("échec signalé") { UserErrors.current.value != null }
        assertTrue(session.etat.value is EtatSessionWeb.EspaceOuvert)
        assertEquals(1, c.magasin.lignes("ANIMALS").size)
        assertEquals("csrf-1", c.api.profil().csrfToken) // la session du serveur est toujours valide

        // Réseau revenu : fermée sur le serveur, données oubliées.
        UserErrors.dismiss()
        session.deconnecter()
        session.attendreEtat<EtatSessionWeb.Connexion>()
        assertTrue(c.magasin.lignes("ANIMALS").isEmpty())
        val erreur = assertFailsWith<ApiException> { c.api.profil() }
        assertTrue(erreur.authentificationRequise)
        assertTrue("POST /auth/logout" in serveur.requetes)
    }

    @Test
    fun alimentOuvertAvantUneEcritureAilleursResteEnConflitApresRelecture() = runBlocking {
        val c = page()
        c.aliments.insertFood(AlimentEv(uuid = "p2", nom = "Pâtée", brand = "B0"))
        val ouvert = c.aliment("p2")

        // L'écran relit (rafraîchissement, liste, fiche) pendant que le formulaire reste ouvert.
        c.actualiserApres { aliments.updateFood(aliment("p2").copy(brand = "Marque ailleurs")) }
        c.aliments.forceRefresh()
        c.aliments.getAllFoods()
        c.aliments.getFoodById("p2")

        assertFailsWith<ConflitEnLigneException> { c.aliments.updateFood(ouvert.copy(nom = "Pâtée renommée")) }
        assertEquals("Marque ailleurs", serveur.texte("FOOD", "p2", "brand"))
        assertEquals("Pâtée", serveur.texte("FOOD", "p2", "name"))
        UserErrors.dismiss()

        // Refaite sur la version du serveur (relue et affichée après le conflit) : enregistrée.
        c.aliments.updateFood(c.aliment("p2").copy(nom = "Pâtée renommée"))
        assertEquals("Pâtée renommée", serveur.texte("FOOD", "p2", "name"))
        assertEquals("Marque ailleurs", serveur.texte("FOOD", "p2", "brand"))
    }

    @Test
    fun referentielOuvertPuisListeRelueResteEnConflit() = runBlocking {
        val c = page()
        val id = c.referentiels.saveReferenceEv(ReferenceEv(nom = "Adulte", description = "v1"))
        val ouvert = c.referentiels.getReferenceEvById(id)!!

        c.actualiserApres {
            referentiels.updateReferenceEv(referentiels.getReferenceEvById(id)!!.copy(description = "v2 ailleurs"))
        }
        c.referentiels.getAllReferenceEv()

        assertFailsWith<ConflitEnLigneException> { c.referentiels.updateReferenceEv(ouvert.copy(nom = "Adulte web")) }
        assertEquals("v2 ailleurs", serveur.texte("REFERENCE_EV", id, "description"))
        assertEquals("Adulte", serveur.texte("REFERENCE_EV", id, "nom"))
    }

    /** Animal et consultation dont la ration contient 100 g de « x » ; « y » et « z » existent aussi. */
    private suspend fun consultationAvecLigne(c: ConteneurWeb): Pair<AnimalEv, ConsultationEv> {
        for (id in listOf("x", "y", "z")) c.aliments.insertFood(AlimentEv(uuid = id, nom = "Aliment $id"))
        val animal = c.creerAnimal("Rex Ration")
        val consultation = ConsultationEv(idAnim = animal.uuid, date = LocalDate(2026, 12, 1), observation = "v1")
        val ration = Ration(idConsult = consultation.uuid, name = "Ration A")
        ration.ajouter("x", 100.0)
        consultation.rations += ration
        c.consultations.saveConsultation(consultation)
        return animal to consultation
    }

    private fun quantites(): Map<String?, Double?> = serveur.vivantes("ALIMENTS").associate {
        it.texte("refAlimUnif") to it.texte("quantity")?.toDouble()
    }

    private fun ConsultationEv.avecQuantite(id: String, quantite: Double): ConsultationEv = also { c ->
        val lignes = c.rations.single().alimentMutableList
        val i = lignes.indexOfFirst { it.refAlimUnif == id }
        lignes[i] = lignes[i].copy(quantite = quantite)
    }

    @Test
    fun lignesDeRationModifieesAilleursNeSontPasEcrasees() = runBlocking<Unit> {
        val c = page()
        val (animal, consultation) = consultationAvecLigne(c)
        val ouverte = c.consultation(consultation.uuid)

        // Ailleurs : x passe à 999, y est ajoutée.
        val autre = page()
        val chezAutre = autre.consultation(consultation.uuid).avecQuantite("x", 999.0)
        chezAutre.rations.single().ajouter("y", 50.0)
        autre.consultations.saveConsultation(chezAutre)
        assertEquals(mapOf<String?, Double?>("x" to 999.0, "y" to 50.0), quantites())

        // Ici, l'écran relit la liste des consultations ; le formulaire ouvert avant enregistre x = 120.
        c.magasin.rafraichir()
        c.consultations.getConsultationsForAnimal(animal.uuid)
        assertTrue(c.consultations.enregistrerConsultation(ouverte.avecQuantite("x", 120.0)))
        // Les deux rations sont gardées, aucune n'est un mélange.
        val rations = c.consultation(consultation.uuid).rations
            .associate { r -> r.name to r.alimentMutableList.associate { it.refAlimUnif to it.quantite } }
        val attendues = mapOf<String, Map<String?, Double>>(
            "Ration A" to mapOf("x" to 999.0, "y" to 50.0),
            "Ration A (autre version)" to mapOf("x" to 120.0)
        )
        assertEquals(attendues, rations)
        assertEquals(TypeConflit.RATION_DOUBLE, c.base.conflits.value.getValue(serveur.espace).single().type)
    }

    @Test
    fun conflitNEnregistreRienDuLot() = runBlocking {
        val c = page()
        c.aliments.insertFood(AlimentEv(uuid = "p3", nom = "Pâtée", brand = "B0"))
        val ouvert = c.aliment("p3")
        c.actualiserApres { aliments.updateFood(aliment("p3").copy(brand = "Marque ailleurs")) }

        val avant = serveur.envoisAtomiques
        val valeurs = serveur.vivantes("NUTRIENT_VALUES").size
        val saisie = ouvert.copy(
            nom = "Pâtée web",
            valMap = ouvert.valMap.toMutableMap().also { it[NutrientMain.PROTEINE] = NutrientQuantity(12.0, "g") }
        )
        val e = assertFailsWith<ConflitEnLigneException> { c.aliments.updateFood(saisie) }
        assertEquals(translate("web.enregistrement.conflit"), e.message)
        assertTrue(serveur.envoisAtomiques > avant)
        assertEquals("Pâtée", serveur.texte("FOOD", "p3", "name"))
        assertEquals("Marque ailleurs", serveur.texte("FOOD", "p3", "brand"))
        assertEquals(valeurs, serveur.vivantes("NUTRIENT_VALUES").size, "la valeur ajoutée n'est pas créée")
    }
}
