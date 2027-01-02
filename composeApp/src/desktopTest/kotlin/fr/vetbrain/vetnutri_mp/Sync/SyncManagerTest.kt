package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Utils.attendre
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** Parcours de l'interface (serveur, connexion, espace, envoi initial), anti-rebond, passage unique. */
class SyncManagerTest {

    private val serveur = FauxServeur()
    private val application = ApplicationEnEssai(serveur, ANTI_REBOND)
    private val base = application.base
    private val manager = application.manager

    @AfterTest
    fun fermer() = application.close()

    private fun nomAuServeur() = serveur.vivantes("ANIMALS").single().texte("nom")

    /** Un aliment créé sur un autre poste. */
    private suspend fun creerAlimentAilleurs() = BaseDeTest().use { autre ->
        autre.aliment("riz", "Riz")
        serveur.ecrireDirectement("FOOD", autre.store.lireLigne("FOOD", CleSync.simple("riz"))!!)
    }

    @Test
    fun parcoursCompletEtAntiRebond() = runBlocking<Unit> {
        base.inserer("ANIMALS", "uuid" to "an-1", "nom" to "Rex")
        assertNotNull(manager.definirServeur("http://exemple.test"), "http refusé hors de cet ordinateur")
        assertNull(manager.definirServeur("http://127.0.0.1:8080"))
        assertTrue(manager.connecter("admin@test.invalid", "secret") is ResultatConnexion.CodeRequis)
        assertTrue(manager.connecter("veto@test.invalid", "mauvais") is ResultatConnexion.Erreur)
        assertTrue(manager.connecter("veto@test.invalid", "secret") is ResultatConnexion.Connecte)
        assertEquals("ws-1", manager.etat.value.espacesDisponibles.single().id)
        assertNotNull(manager.choisirEspace("inconnu"))
        assertNull(manager.choisirEspace("ws-1"))
        assertTrue(manager.etat.value.associe)

        manager.envoyerDonneesLocales().join()
        val etat = manager.etat.value
        assertNull(etat.derniereErreur)
        assertTrue(etat.envoiInitialFait)
        assertEquals(1, serveur.vivantes("ANIMALS").size)
        assertEquals(0, etat.modificationsEnAttente)

        // Un passage à la fois : un second appel retourne le passage en cours, retenu ici à l'envoi pour qu'il le soit.
        base.executer("UPDATE ANIMALS SET nom = 'Rex Ier' WHERE uuid = 'an-1'")
        val secondAppel = CountDownLatch(1)
        serveur.avantEnvoi = { secondAppel.await(20, TimeUnit.SECONDS) }
        val premier = manager.synchroniserMaintenant()
        val second = manager.synchroniserMaintenant()
        secondAppel.countDown()
        assertSame(premier, second)
        premier.join()
        assertEquals("Rex Ier", nomAuServeur())

        // Modification locale : synchronisée après l'anti-rebond, sans action de l'utilisateur.
        manager.demarrer()
        base.executer("UPDATE ANIMALS SET nom = 'Rex II' WHERE uuid = 'an-1'")
        attendre("modification envoyée après l'anti-rebond") { nomAuServeur() == "Rex II" }
        attendre("état relu") { !manager.etat.value.enCours && manager.etat.value.modificationsEnAttente == 0 }
        // enCours retombe avant la toute fin du passage : sans l'attendre, le prochain appel rendrait celui-ci.
        manager.synchroniserMaintenant().join()

        // Session expirée : reconnexion demandée, les modifications restent en attente.
        serveur.expirerSessions()
        base.executer("UPDATE ANIMALS SET nom = 'Rex III' WHERE uuid = 'an-1'")
        manager.synchroniserMaintenant().join()
        assertTrue(manager.etat.value.reconnexionRequise)
        assertEquals(1, manager.etat.value.modificationsEnAttente)
        assertTrue(manager.connecter("veto@test.invalid", "secret") is ResultatConnexion.Connecte)
        attendre("synchronisé après reconnexion") { nomAuServeur() == "Rex III" }

        // Dissociation : plus de suivi.
        manager.dissocier()
        base.executer("UPDATE ANIMALS SET nom = 'Hors ligne' WHERE uuid = 'an-1'")
        assertTrue(base.attente().isEmpty())
        assertFalse(manager.etat.value.associe)
    }

    @Test
    fun receptionReguliereEspacee() = runBlocking<Unit> {
        val regulier = application.nouveauManager(ecartReceptionsMs = 1_000)
        regulier.recevoirModifications()
        assertTrue(serveur.requetes.isEmpty(), "sans compte, rien n'est demandé au serveur")

        base.inserer("ANIMALS", "uuid" to "an-1", "nom" to "Rex")
        application.associer(regulier)
        regulier.recevoirModifications()
        assertFalse(regulier.etat.value.enCours, "le premier envoi attend la confirmation de l'utilisateur")
        regulier.envoyerDonneesLocales().join()

        serveur.modifierAilleurs("ANIMALS", "an-1", "nom" to "Rex II")
        val numero = regulier.receptions.value.numero
        regulier.recevoirModifications()
        assertFalse(regulier.etat.value.enCours)
        assertEquals("Rex", base.valeur("SELECT nom FROM ANIMALS"), "pas de second passage juste après le premier")

        attendre("modification reçue") {
            regulier.recevoirModifications()
            base.valeur("SELECT nom FROM ANIMALS") == "Rex II"
        }
        attendre("écrans prévenus") { regulier.receptions.value.numero == numero + 1 && !regulier.etat.value.enCours }
        assertFalse(regulier.receptions.value.catalogue)
        regulier.arreter()
    }

    @Test
    fun receptionReguliereNeSignaleQueLesNouveautes() = runBlocking<Unit> {
        val regulier = application.nouveauManager(ecartReceptionsMs = 0)
        application.associerEtEnvoyer(regulier)
        val numero = regulier.receptions.value.numero
        val demandes = serveur.requetes.size
        regulier.recevoirModifications()
        attendre("passage fini") { serveur.requetes.size > demandes && !regulier.etat.value.enCours }
        assertEquals(numero, regulier.receptions.value.numero, "rien de nouveau : les écrans ne sont pas rechargés")

        creerAlimentAilleurs()
        regulier.recevoirModifications()
        attendre("aliment reçu") { regulier.receptions.value.numero == numero + 1 }
        assertTrue(regulier.receptions.value.catalogue, "les listes d'aliments sont à relire")
        regulier.arreter()
    }

    /** L'heure de la réception suivante dépend de ce que le serveur dit des autres postes. */
    @Test
    fun prochaineReceptionSelonLesAutresPostes() = runBlocking<Unit> {
        suspend fun attenteApres(passage: suspend () -> Unit): Long {
            val debut = System.currentTimeMillis()
            passage()
            return (manager.prochaineReception.value - debut) / 60_000
        }
        assertEquals(0L, manager.prochaineReception.value)
        application.associer()
        assertEquals(10, attenteApres { manager.envoyerDonneesLocales().join() })
        serveur.autrePosteActif = true
        assertEquals(1, attenteApres { manager.synchroniserMaintenant().join() })
        assertEquals(2, attenteApres { manager.synchroniserMaintenant().join() })
        creerAlimentAilleurs()
        assertEquals(1, attenteApres { manager.synchroniserMaintenant().join() })
        serveur.autrePosteActif = false
        assertEquals(10, attenteApres { manager.synchroniserMaintenant().join() })
        serveur.expirerSessions()
        assertEquals(1, attenteApres { manager.synchroniserMaintenant().join() }, "échec : nouvel essai dans 1 min")
    }

    @Test
    fun conflitTranchePuisEnvoye() = runBlocking<Unit> {
        base.aliment("croquettes", "Croquettes")
        base.animalAvecRation("an-1", "co-1", "ra-1", "croquettes")
        application.associerEtEnvoyer()

        // Observation et ration modifiées des deux côtés.
        serveur.auteur = "u-2"
        serveur.modifierAilleurs("CONSULTATIONS", "co-1", "observation" to "De Claire")
        serveur.modifierAilleurs("ALIMENTS", "ra-1-l1", "quantity" to 60.0)
        serveur.auteur = "u-1"
        base.executer("UPDATE CONSULTATIONS SET observation = 'De moi' WHERE uuid = 'co-1'")
        base.executer("UPDATE ALIMENTS SET quantity = 80 WHERE uuid = 'ra-1-l1'")
        manager.synchroniserMaintenant().join()
        assertNull(manager.etat.value.derniereErreur)
        assertEquals(2, manager.etat.value.conflitsADecider)

        val conflits = manager.conflitsAffiches()
        val champ = conflits.single { it.conflit.type == TypeConflit.MODIFICATION }
        assertEquals("Dr Claire Petit", champ.conflit.auteur)
        assertTrue(champ.libelle.endsWith("· Rex"), champ.libelle)
        val detail = manager.detailConflit(champ.conflit)
        val difference = detail.champs.single().differences.single()
        assertEquals("De Claire" to "De moi", difference.actuelle to difference.ecartee)
        val numero = manager.receptions.value.numero
        assertNull(manager.trancherConflit(champ.conflit, ChoixConflit.REPRENDRE, detail.champs.single().colonnes))
        assertEquals("De moi", base.valeur("SELECT observation FROM CONSULTATIONS"))
        assertEquals(1, manager.etat.value.conflitsADecider)
        assertTrue(manager.receptions.value.numero > numero, "la fiche affichée est relue")

        val double = conflits.single { it.conflit.type == TypeConflit.RATION_DOUBLE }
        val quantite = manager.detailConflit(double.conflit).composition.single()
        assertEquals("60 g" to "80 g", quantite.actuelle to quantite.ecartee)
        assertNull(manager.trancherConflit(double.conflit, ChoixConflit.REPRENDRE, emptySet()))
        assertEquals(80.0, base.valeur("SELECT quantity FROM ALIMENTS"))
        assertEquals(1L, base.valeur("SELECT COUNT(*) FROM RATIONS"))
        assertEquals(0, manager.etat.value.conflitsADecider)

        // Le choix part comme une modification ordinaire.
        manager.synchroniserMaintenant().join()
        assertEquals("De moi", serveur.vivantes("CONSULTATIONS").single().texte("observation"))
        assertEquals(1, serveur.vivantes("RATIONS").size)
        assertEquals(80.0, serveur.vivantes("ALIMENTS").single().texte("quantity")!!.toDouble())
        assertEquals(0, manager.etat.value.conflitsADecider)
        assertTrue(base.attente().isEmpty())
    }

    @Test
    fun annulerGardeLesModificationsEnAttente() = runBlocking<Unit> {
        repeat(50) { base.inserer("ANIMALS", "uuid" to "an-$it", "nom" to "Animal $it") }
        application.associer()
        val job = manager.envoyerDonneesLocales()
        manager.annuler()
        job.join()
        assertTrue(job.isCancelled)
        assertFalse(manager.etat.value.enCours)
        // Reprise : rien n'est perdu.
        manager.envoyerDonneesLocales().join()
        assertEquals(50, serveur.vivantes("ANIMALS").size)
        assertTrue(base.attente().isEmpty())
    }

    @Test
    fun passagesDeNaturesDifferentesEtAntiRebondApresDissociation() = runBlocking<Unit> {
        base.inserer("ANIMALS", "uuid" to "an-1", "nom" to "Rex")
        application.associerEtEnvoyer()
        manager.demarrer()

        // Modification puis dissociation avant la fin de l'anti-rebond : le passage prévu ne s'exécute pas sur un
        // appareil qui n'est plus associé. Rien à attendre d'autre que l'heure où il aurait eu lieu.
        base.executer("UPDATE ANIMALS SET nom = 'Rex II' WHERE uuid = 'an-1'")
        manager.dissocier()
        delay(2 * ANTI_REBOND)
        assertNull(manager.etat.value.derniereErreur)

        // Nouvelle association : un envoi initial demandé pendant un passage ordinaire n'est pas
        // confondu avec lui ; il attend sa fin puis s'exécute.
        assertTrue(manager.connecter("veto@test.invalid", "secret") is ResultatConnexion.Connecte)
        assertNull(manager.choisirEspace("ws-1"))
        val envoi = manager.envoyerDonneesLocales()
        val passage = manager.synchroniserMaintenant()
        assertNotSame(envoi, passage)
        envoi.join()
        passage.join()
        delay(2 * ANTI_REBOND)
        assertNull(manager.etat.value.derniereErreur)
        assertTrue(manager.etat.value.envoiInitialFait)
        attendre("modification envoyée") { nomAuServeur() == "Rex II" }
    }

    private companion object {
        /** Assez long pour agir avant le passage qu'il retarde (ms). */
        const val ANTI_REBOND = 300L
    }
}
