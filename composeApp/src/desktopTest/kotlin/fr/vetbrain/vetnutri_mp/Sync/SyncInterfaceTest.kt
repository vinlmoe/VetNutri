package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Utils.attendre
import fr.vetbrain.vetnutri_mp.ViewModel.FicheSyncViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SyncViewModel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Ce que l'interface utilise de la synchronisation : statut des fiches (lecture seule), copies,
 * propositions, nouvelles versions dans les rations, changement d'espace, et le parcours de
 * l'écran Paramètres (SyncViewModel : premier envoi confirmé ou refusé).
 */
class SyncInterfaceTest {

    private val serveur = FauxServeur()
    private val application = ApplicationEnEssai(serveur)
    private val base = application.base
    private val manager = application.manager

    @AfterTest
    fun fermer() = application.close()

    /** « std-1 » (version 3), partagé et déjà sur l'appareil, et « perso-1 », cité par une ration. */
    private suspend fun preparerFiches() {
        serveur.publierAlimentStandard(version = 3)
        base.aliment("std-1", "Aliment standard", calcium = 1.0)
        base.aliment("perso-1", "Croquettes maison")
        base.animalAvecRation("an-1", "co-1", "ra-1", "perso-1")
    }

    private suspend fun proposer(id: String, revision: Boolean, justification: String, source: String? = null) =
        manager.proposer("FOOD", id, revision, justification, source)

    /** Lignes jointes à une demande, par table. */
    private fun lignesJointes(proposition: JsonObject): Map<String, List<JsonObject>> =
        proposition["content"]!!.jsonObject["rows"]!!.jsonObject
            .mapValues { (_, lignes) -> lignes.jsonArray.map { it.jsonObject } }

    @Test
    fun statutDesFichesEtCopie() = runBlocking<Unit> {
        preparerFiches()
        assertNull(manager.statutFiche("FOOD", "std-1"), "sans espace : aucune restriction")
        assertFalse(manager.catalogueGereParLeServeur())

        val apercu = manager.apercuEnvoiInitial()
        assertEquals(1, apercu.lignesParTable["ANIMALS"])
        assertEquals(2, apercu.lignesParTable["FOOD"])
        assertNull(apercu.lignesParTable["RECETTES"], "tables vides absentes")

        application.associerEtEnvoyer()
        assertTrue(manager.catalogueGereParLeServeur())
        val partagee = manager.statutFiche("FOOD", "std-1")!!
        assertEquals(PorteeFiche.PARTAGEE, partagee.portee)
        assertTrue(partagee.lectureSeule)
        assertEquals(3, partagee.version)
        val perso = manager.statutFiche("FOOD", "perso-1")!!
        assertEquals(PorteeFiche.PERSONNELLE, perso.portee)
        assertFalse(perso.lectureSeule)
        assertEquals(PorteeFiche.LOCALE, manager.statutFiche("FOOD", "pas-encore-envoye")!!.portee)

        // Dupliquer dans ma base : la copie arrive par la réception, en fiche personnelle.
        val copie = manager.dupliquer("FOOD", "std-1")
        assertTrue(copie.ok, copie.message)
        val idCopie = copie.identifiant!!
        attendre("copie reçue") {
            base.store.lireLigne("FOOD", CleSync.simple(idCopie)) != null && !manager.etat.value.enCours
        }
        assertEquals(PorteeFiche.PERSONNELLE, manager.statutFiche("FOOD", idCopie)!!.portee)
        assertEquals(1.0, base.calcium(idCopie))
        assertFalse(manager.dupliquer("FOOD", "inconnu").ok)
    }

    @Test
    fun demandeDeRevision() = runBlocking<Unit> {
        preparerFiches()
        application.associerEtEnvoyer()

        // Justification obligatoire, contenu actuel de la fiche joint.
        assertFalse(proposer("std-1", revision = true, justification = " ").ok)
        assertTrue(proposer("std-1", revision = true, justification = "Calcium faux", source = "Fabricant").ok)
        val revision = serveur.propositionsRecues.single()
        assertEquals("revision", revision.texte("kind"))
        assertEquals("std-1", revision["content"]!!.jsonObject.texte("rowId"))
        assertEquals(2, lignesJointes(revision)["NUTRIENT_VALUES"]!!.size)
        assertEquals(0, lignesJointes(revision)["ESPECES_ALIMENTS"]!!.size, "tables de la famille toutes présentes")
        assertEquals("Fabricant", revision.texte("source"))

        // Corrections saisies dans l'écran de l'aliment : elles partent avec la demande, résumées avant l'envoi.
        val ouverte = manager.lireFiche("FOOD", "std-1")!!.filterKeys { it == "FOOD" || it == "NUTRIENT_VALUES" }
        val saisie = ouverte + ("NUTRIENT_VALUES" to ouverte["NUTRIENT_VALUES"]!!.map { ligne ->
            if (ligne.texte("nutrientLabel") != "Calcium") ligne
            else JsonObject(ligne + ("value" to JsonPrimitive(1.4)))
        })
        val fiche = base.suivre(FicheSyncViewModel(manager, "FOOD", "std-1", Dispatchers.Unconfined))
        attendre("statut de la fiche") { fiche.statut.value?.portee == PorteeFiche.PARTAGEE }
        fiche.preparerRevision(ouverte, saisie).join()
        val preparee = fiche.revision.value!!
        assertEquals("value", preparee.changements.single().colonne, "le résumé ne montre que la correction saisie")
        fiche.proposer("Calcium mesuré à 1,4", null)
        attendre("demande envoyée") { serveur.propositionsRecues.size == 2 && !fiche.enCours.value }
        assertNull(fiche.revision.value)
        val corrigee = lignesJointes(serveur.propositionsRecues.last())
        val calcium = corrigee["NUTRIENT_VALUES"]!!.single { it.texte("nutrientLabel") == "Calcium" }
        assertEquals(1.4, calcium.texte("value")!!.toDouble(), "la valeur saisie remonte")
        assertEquals(2, corrigee["NUTRIENT_VALUES"]!!.size)
        assertEquals(0, corrigee["ESPECES_ALIMENTS"]!!.size, "le reste de la fiche enregistrée est joint")
    }

    /** Fiche personnelle : le contenu proposé est lu sur le serveur. */
    @Test
    fun partageDUneFichePersonnelle() = runBlocking<Unit> {
        preparerFiches()
        application.associerEtEnvoyer()
        assertTrue(proposer("std-1", revision = true, justification = "Calcium faux").ok)
        assertTrue(proposer("perso-1", revision = false, justification = "Utile à tous").ok)
        val creation = serveur.propositionsRecues.last()
        assertEquals("creation", creation.texte("kind"))
        assertEquals(serveur.espace, creation.texte("workspaceId"))
        assertNull(creation["content"])
        // Modification pas encore envoyée : refusée tant qu'elle n'est pas synchronisée.
        base.executer("UPDATE FOOD SET nameDef = 'Croquettes maison 2' WHERE uuid = 'perso-1'")
        assertFalse(proposer("perso-1", revision = false, justification = "Utile").ok)

        val mes = manager.mesPropositions()
        assertNull(mes.erreur)
        assertEquals(listOf("creation", "revision"), mes.propositions.map { it.kind })
    }

    @Test
    fun nouvelleVersionProposeeDansLesRations() = runBlocking<Unit> {
        base.aliment("perso-1", "Croquettes maison")
        base.animalAvecRation("an-1", "co-1", "ra-1", "perso-1")
        application.associerEtEnvoyer()
        assertTrue(manager.remplacements("FOOD", listOf("perso-1")).isEmpty())
        // Fiche citée modifiée : nouvelle version sur le serveur, l'ancienne est remplacée.
        base.executer("UPDATE NUTRIENT_VALUES SET value = 2.0 WHERE nutrientLabel = 'Calcium'")
        manager.synchroniserMaintenant().join()
        assertEquals(mapOf("perso-1" to "nv-1"), manager.remplacements("FOOD", listOf("perso-1", "nv-1")))
        val statut = manager.statutFiche("FOOD", "perso-1")!!
        assertTrue(statut.depreciee)
        assertEquals("nv-1", statut.remplacePar)
        assertEquals("Aliments — Croquettes maison", manager.conflitsAffiches().single().libelle)
    }

    @Test
    fun changerDEspaceGardeLeCompteEtReprendLePremierEnvoi() = runBlocking<Unit> {
        serveur.autresEspaces =
            listOf("""{"id": "ws-2", "type": "cabinet", "name": "Cabinet", "role": "veterinaire"}""")
        base.inserer("ANIMALS", "uuid" to "an-1", "nom" to "Rex")
        application.associerEtEnvoyer()
        assertNotNull(manager.choisirEspace("ws-2"), "choisirEspace refuse un autre espace")
        base.executer("UPDATE ANIMALS SET nom = 'Rex II' WHERE uuid = 'an-1'")
        assertEquals(1, base.store.compterAttente().first)
        assertNull(manager.changerEspace("ws-2"))
        val etat = manager.etat.value
        assertEquals("ws-2", etat.espace?.id)
        assertFalse(etat.envoiInitialFait)
        assertEquals("u-1", etat.compte?.id, "compte gardé")
        assertEquals(0, base.store.compterAttente().first, "file de l'ancien espace effacée")
    }

    @Test
    fun ecranParametresPremierEnvoiConfirmeOuRefuse() = runBlocking<Unit> {
        base.inserer("ANIMALS", "uuid" to "an-1", "nom" to "Rex")
        val vm = base.suivre(SyncViewModel(manager, Dispatchers.Default))
        vm.enregistrerServeur("http://127.0.0.1:8080").join()
        vm.connecter("veto@test.invalid", "secret", null).join()
        assertTrue(vm.etat.value.sessionOuverte, vm.ecran.value.erreur)

        // Ne pas envoyer : rien ne change, l'appareil reste local.
        vm.demanderEspace(serveur.espace).join()
        val demande = vm.ecran.value.envoiDemande!!
        assertEquals(1, demande.apercu.lignesParTable["ANIMALS"])
        assertFalse(demande.changementEspace)
        vm.annulerEnvoi()
        assertNull(vm.ecran.value.envoiDemande)
        assertFalse(vm.etat.value.associe)

        // Envoyer : association et premier envoi.
        vm.demanderEspace(serveur.espace).join()
        vm.confirmerEnvoi().join()
        attendre("premier envoi fait") { vm.etat.value.envoiInitialFait && !vm.etat.value.enCours }
        assertEquals(1, serveur.vivantes("ANIMALS").size)

        // Un autre espace demande une confirmation explicite.
        serveur.autresEspaces = listOf("""{"id": "ws-2", "type": "ecole", "name": "École", "role": "etudiant"}""")
        vm.rechargerEspaces().join()
        vm.demanderEspace("ws-2").join()
        assertEquals("ws-2", vm.ecran.value.changementDemande?.id)
        vm.annulerChangement()
        assertNull(vm.ecran.value.changementDemande)
        assertEquals(serveur.espace, vm.etat.value.espace?.id)
    }

    @Test
    fun ficheEnLectureSeuleVueParSonViewModel() = runBlocking<Unit> {
        preparerFiches()
        application.associerEtEnvoyer()
        val fiche = base.suivre(FicheSyncViewModel(manager, "FOOD", "std-1", Dispatchers.Default))
        attendre("statut lu") { fiche.statut.value != null }
        assertTrue(fiche.lectureSeule)
        fiche.dupliquer()
        attendre("copie demandée") { fiche.message.value != null }
        assertTrue(fiche.message.value!!.startsWith("Copie créée"), fiche.message.value)
    }

    @Test
    fun libellesDesLignes() {
        fun ligne(json: String) = Json.parseToJsonElement(json).jsonObject
        assertEquals("Rex", LibellesSync.libelle("ANIMALS", ligne("""{"uuid": "a", "nom": "Rex"}""")))
        assertEquals("Croquettes", LibellesSync.libelle("FOOD", ligne("""{"nameDef": "Croquettes", "name": "x"}""")))
        assertNull(LibellesSync.libelle("ALIMENTS", null))
    }
}
