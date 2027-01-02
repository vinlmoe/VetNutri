package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.ViewModel.SyncViewModel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Moteur de synchronisation contre le faux serveur : deux « appareils » (deux bases Room) qui
 * convergent, conflits, conversion des aliments standard modifiés, nouvelle version d'une fiche
 * citée, pagination et réinitialisation (409), refus bloqués.
 */
class SyncEngineTest {

    private val serveur = FauxServeur()
    private val appareils = Appareils(serveur)

    @AfterTest
    fun fermer() = appareils.close()

    @Test
    fun deuxAppareilsConvergent() = runBlocking<Unit> {
        val (a, b) = appareils.deuxSynchronises()
        a.verifierRienEnAttente("tout est envoyé")
        assertEquals(1, serveur.vivantes("ANIMALS").size)
        assertEquals(2, serveur.vivantes("NUTRIENT_VALUES").size)
        assertEquals("Rex", b.nom("an-1"))
        assertEquals(1.0, b.calcium("perso-1"))
        assertEquals("perso-1", b.base.valeur("SELECT refAlimUnif FROM ALIMENTS WHERE refRation = 'ra-1'"))
        assertEquals(1.5, b.base.valeur("SELECT value FROM SUPPLEMENTAL_VARIABLES WHERE idConsult = 'co-1'"))
        b.verifierRienEnAttente("les lignes reçues ne repartent pas")

        // Modification sur B, vue par A.
        b.executer("UPDATE ANIMALS SET nom = 'Rex II' WHERE uuid = 'an-1'")
        assertEquals(1, b.synchroniser().envoyees)
        a.synchroniser()
        assertEquals("Rex II", a.nom("an-1"))

        // Suppression sur A (cascade locale), vue par B.
        a.executer("DELETE FROM RATIONS WHERE uuid = 'ra-1'")
        a.synchroniser()
        assertTrue(serveur.ligne("RATIONS", """["ra-1"]""")!!.deleted)
        assertTrue(serveur.ligne("ALIMENTS", """["ra-1-l1"]""")!!.deleted)
        b.synchroniser()
        assertEquals(0L, b.compter("RATIONS"))
        assertEquals(0L, b.compter("ALIMENTS"))
        assertEquals(1L, b.compter("CONSULTATIONS"))

        // Un passage sans modification n'envoie rien.
        val revision = serveur.revision
        val bilan = a.synchroniser()
        assertEquals(0, bilan.envoyees)
        assertEquals(revision, serveur.revision)
    }

    /** Même champ modifié des deux côtés : le serveur est gardé, quelle que soit l'heure de chacun. */
    @Test
    fun memeChampModifieDesDeuxCotesEstATrancherSansRegarderLaDate() = runBlocking<Unit> {
        val (a, b) = appareils.deuxSynchronises()
        for (decalage in listOf(-3_600_000L, 3_600_000L)) {
            serveur.horloge = System.currentTimeMillis() + decalage
            serveur.auteur = "u-2"
            a.executer("UPDATE ANIMALS SET nom = 'Nom A$decalage' WHERE uuid = 'an-1'")
            a.synchroniser()
            serveur.auteur = "u-1"
            b.executer("UPDATE ANIMALS SET nom = 'Nom B$decalage' WHERE uuid = 'an-1'")
            val bilan = b.synchroniser()
            assertEquals(1, bilan.conflits)
            assertEquals("Nom A$decalage", b.nom("an-1"))
            assertEquals("Nom A$decalage", serveur.texte("ANIMALS", "an-1", "nom"))
            val conflit = b.store.conflits().maxBy { it.id }
            assertEquals(TypeConflit.MODIFICATION, conflit.type)
            assertEquals("server", conflit.gardee)
            assertEquals(listOf("nom"), conflit.champs)
            assertTrue(conflit.aDecider)
            assertEquals("Dr Claire Petit", conflit.auteur)
            assertNotNull(conflit.dateAuteur)
            assertTrue(conflit.ligneEcartee!!.contains("Nom B$decalage"), "la version de l'appareil est gardée")
            b.verifierRienEnAttente()
        }
        // « Marquer comme vus » ne fait pas disparaître un choix à faire.
        b.store.marquerConflitsVus()
        assertEquals(2, b.store.conflits().count { it.aDecider })
        b.store.marquerConflitTraite(b.store.conflits().first().id)
        assertEquals(1, b.store.conflits().count { it.aDecider })
    }

    @Test
    fun modificationGagneContreSuppression() = runBlocking<Unit> {
        val (a, b) = appareils.deuxSynchronises()
        a.base.inserer("ANIMALS", "uuid" to "an-2", "nom" to "Félix")
        a.base.inserer("ANIMALS", "uuid" to "an-3", "nom" to "Tom")
        a.synchroniser()
        b.synchroniser()
        assertEquals("Félix", b.nom("an-2"))

        // Supprimée sur B, modifiée sur le serveur : remise en place sur B.
        a.executer("UPDATE ANIMALS SET nom = 'Félix modifié' WHERE uuid = 'an-2'")
        a.synchroniser()
        b.executer("DELETE FROM ANIMALS WHERE uuid = 'an-2'")
        b.synchroniser()
        assertEquals("Félix modifié", b.nom("an-2"))
        assertFalse(serveur.ligne("ANIMALS", """["an-2"]""")!!.deleted)

        // Supprimée sur le serveur, modifiée sur B : restaurée sur le serveur, puis sur A.
        a.executer("DELETE FROM ANIMALS WHERE uuid = 'an-3'")
        a.synchroniser()
        assertTrue(serveur.ligne("ANIMALS", """["an-3"]""")!!.deleted)
        b.executer("UPDATE ANIMALS SET nom = 'Tom modifié' WHERE uuid = 'an-3'")
        b.synchroniser()
        assertFalse(serveur.ligne("ANIMALS", """["an-3"]""")!!.deleted)
        a.synchroniser()
        assertEquals("Tom modifié", a.nom("an-3"))
        assertEquals(2, b.store.conflits().count { it.type == TypeConflit.SUPPRESSION })
    }

    @Test
    fun envoiInitialLaVersionDuServeurGagne() = runBlocking<Unit> {
        val a = appareils.nouveau()
        a.base.inserer("ANIMALS", "uuid" to "commun", "nom" to "Version serveur")
        a.associerEtEnvoyer()
        val b = appareils.nouveau()
        b.base.inserer("ANIMALS", "uuid" to "commun", "nom" to "Version appareil")
        b.associerEtEnvoyer()
        assertEquals("Version serveur", b.nom("commun"))
        val conflit = b.store.conflits().single()
        assertEquals(TypeConflit.ENVOI_INITIAL, conflit.type)
        assertEquals(listOf("nom"), conflit.champs)
        assertTrue(conflit.ligneEcartee!!.contains("Version appareil"))
    }

    @Test
    fun alimentStandardModifieConvertiALEnvoiInitial() = runBlocking<Unit> {
        serveur.publierAlimentStandard()
        val a = appareils.nouveau()
        a.base.aliment("std-1", "Aliment standard", calcium = 2.5, date = "2026-01-01")
        a.base.animalAvecRation("an-1", "co-1", "ra-1", "std-1")
        assertEquals(1, a.associerEtEnvoyer().conversions)
        val copie = a.base.valeur("SELECT refAlimUnif FROM ALIMENTS WHERE uuid = 'ra-1-l1'") as String
        assertNotEquals("std-1", copie)
        assertEquals(2.5, a.calcium(copie), "la copie garde la modification")
        assertEquals(1.0, a.calcium("std-1"), "la fiche standard est remise dans l'état du catalogue")
        assertEquals(TypeConflit.CONVERSION, a.store.conflits().single().type)
        // La copie est une fiche personnelle de l'espace ; la fiche partagée n'est pas envoyée.
        assertNotNull(serveur.ligne("FOOD", CleSync.simple(copie)))
        assertNull(serveur.ligne("FOOD", """["std-1"]"""))
        assertEquals(copie, serveur.texte("ALIMENTS", "ra-1-l1", "refAlimUnif"))
        assertEquals(1, a.base.store.metas(TablesSynchronisees.PORTEE_PARTAGEE, "FOOD").size)
        assertEquals(1, serveur.telechargementsInstantane)

        // Catalogue inchangé : pas de nouveau téléchargement.
        a.synchroniser()
        assertEquals(1, serveur.telechargementsInstantane)

        // Fiche partagée modifiée après l'association : convertie au passage suivant.
        a.executer("UPDATE NUTRIENT_VALUES SET value = 9.0 WHERE refAliment = 'std-1' AND nutrientLabel = 'Calcium'")
        assertEquals(1, a.synchroniser().conversions)
        assertEquals(1.0, a.calcium("std-1"))
        assertEquals(1L, a.base.valeur("SELECT COUNT(*) FROM NUTRIENT_VALUES WHERE value = 9.0"))
        a.verifierRienEnAttente()
    }

    @Test
    fun fichePersonnelleCiteeModifieeDevientNouvelleVersion() = runBlocking<Unit> {
        val (a, b) = appareils.deuxSynchronises()
        a.executer("UPDATE NUTRIENT_VALUES SET value = 2.0 WHERE refAliment = 'perso-1' AND nutrientLabel = 'Calcium'")
        val bilan = a.synchroniser()
        assertEquals(1, bilan.nouvellesVersions)
        assertEquals(1.0, a.calcium("perso-1"), "la fiche citée reste dans son état serveur")
        assertEquals(2.0, a.calcium("nv-1"), "la nouvelle version porte la modification")
        assertEquals(2L, a.base.valeur("SELECT version FROM FOOD WHERE uuid = 'nv-1'"))
        assertEquals("perso-1", a.base.valeur("SELECT refAlimUnif FROM ALIMENTS WHERE uuid = 'ra-1-l1'"))
        val conflit = a.store.conflits().single()
        assertEquals(TypeConflit.NOUVELLE_VERSION, conflit.type)
        assertEquals("nv-1", conflit.detail)
        a.verifierRienEnAttente()
        b.synchroniser()
        assertEquals(2.0, b.calcium("nv-1"))
        assertEquals(1.0, b.calcium("perso-1"))
    }

    /** Un passage ne demande que ce qui a changé ; rien de neuf : une seule petite demande. */
    @Test
    fun passageSansNouveauteEnUneSeuleDemande() = runBlocking<Unit> {
        serveur.publierAlimentStandard()
        val (a, _) = appareils.deuxSynchronises()
        a.synchroniser()
        suspend fun demandes(): List<String> {
            val avant = serveur.requetes.size
            a.synchroniser()
            return serveur.requetes.drop(avant).map { it.replace("/workspaces/ws-1", "") }
        }
        val etat = "GET /sync/state"
        assertEquals(listOf(etat), demandes())
        assertNull(a.store.lireEtat().lastError)

        serveur.ecrireDirectement("ANIMALS", animal("ailleurs", "Ailleurs"))
        assertEquals(listOf(etat, "GET /sync"), demandes())
        assertEquals("Ailleurs", a.nom("ailleurs"))

        serveur.empreinteGroupe = "fp-1"
        assertEquals(listOf(etat, "GET /catalog/visible"), demandes())
        serveur.versionCatalogue++
        assertEquals(listOf(etat, "GET /catalog/snapshot"), demandes())

        // Modification d'ici : l'envoi, puis ce que le serveur en a fait.
        a.executer("UPDATE ANIMALS SET nom = 'Ici' WHERE uuid = 'ailleurs'")
        assertEquals(listOf(etat, "POST /sync", "GET /sync"), demandes())
        assertEquals(listOf(etat), demandes())

        serveur.autrePosteActif = true
        assertEquals(true, a.synchroniser().autrePosteActif)
        // Serveur restauré d'une sauvegarde : sa révision est plus ancienne, tout est relu.
        a.store.modifierEtat { it.copy(lastRevision = serveur.revision + 50) }
        assertEquals(listOf(etat, "GET /sync", "GET /sync"), demandes())

        // Serveur plus ancien, qui ne connaît pas cette demande : passage complet, comme avant.
        serveur.connaitEtat = false
        assertEquals(listOf(etat, "GET /catalog/version", "GET /catalog/visible", "GET /sync"), demandes())
        assertNull(a.synchroniser().autrePosteActif)
    }

    @Test
    fun receptionPagineeEtReinitialisation() = runBlocking<Unit> {
        val a = appareils.nouveau()
        a.associerEtEnvoyer()
        repeat(1200) { i -> serveur.ecrireDirectement("ANIMALS", animal("lot-$i", "Animal $i")) }
        assertEquals(1200, a.moteur.recevoir(serveur.espace))
        assertEquals(1200L, a.compter("ANIMALS"))
        assertEquals(serveur.revision, a.store.lireEtat().lastRevision)
        assertTrue(serveur.requetes.count { it.startsWith("GET /workspaces/ws-1/sync") } >= 3)

        // Serveur restauré d'une sauvegarde : révision inconnue (409), réception complète, et les
        // lignes qu'il a perdues repartent de l'appareil.
        serveur.lignes.remove("ANIMALS" to """["lot-7"]""")
        a.store.modifierEtat { it.copy(lastRevision = serveur.revision + 50) }
        a.moteur.recevoir(serveur.espace)
        assertEquals(serveur.revision, a.store.lireEtat().lastRevision)
        assertEquals(listOf("ANIMALS upsert" to """["lot-7"]"""), a.base.attente())
        a.synchroniser()
        assertNotNull(serveur.ligne("ANIMALS", """["lot-7"]"""))
    }

    @Test
    fun refusBloqueJusquaNouvelEssai() = runBlocking<Unit> {
        val (a, _) = appareils.deuxSynchronises()
        serveur.tablesInvalides += "MULTI_RATION_EXPLORATIONS"
        a.base.inserer("MULTI_RATION_EXPLORATIONS", "uuid" to "ex-1", "nom" to "Essai")
        val bilan = a.synchroniser()
        assertEquals(1, bilan.refusees)
        val refus = a.store.attente(inclureBloquees = true).single()
        assertEquals("validation_error", refus.blockedCode)
        assertTrue(a.store.attente().isEmpty(), "un refus n'est pas renvoyé à chaque passage")
        a.synchroniser()

        // Donnée acceptée de nouveau : nouvel essai demandé par l'utilisateur.
        serveur.tablesInvalides.clear()
        a.store.debloquerTout()
        a.synchroniser()
        assertNotNull(serveur.ligne("MULTI_RATION_EXPLORATIONS", """["ex-1"]"""))
        a.verifierRienEnAttente()
    }

    @Test
    fun ligneRecueRemplaceUneModificationRefusee() = runBlocking<Unit> {
        val (a, b) = appareils.deuxSynchronises()
        serveur.tablesInvalides += "ANIMALS"
        b.executer("UPDATE ANIMALS SET nom = 'Refusé' WHERE uuid = 'an-1'")
        b.synchroniser()
        assertEquals("validation_error", b.store.attente(inclureBloquees = true).single().blockedCode)
        serveur.tablesInvalides.clear()
        a.executer("UPDATE ANIMALS SET nom = 'Accepté' WHERE uuid = 'an-1'")
        a.synchroniser()
        b.synchroniser()
        assertEquals("Accepté", b.nom("an-1"))
        b.verifierRienEnAttente()
        assertTrue(b.store.conflits().single().ligneEcartee!!.contains("Refusé"))
    }

    @Test
    fun ligneRecueNEcrasePasUneModificationEnAttente() = runBlocking<Unit> {
        val (a, b) = appareils.deuxSynchronises()
        a.executer("UPDATE ANIMALS SET race = 'Beagle' WHERE uuid = 'an-1'")
        a.synchroniser()
        b.executer("UPDATE ANIMALS SET nom = 'Local' WHERE uuid = 'an-1'")
        b.moteur.recevoir(serveur.espace)
        assertEquals("Local", b.nom("an-1"))
        assertEquals("Beagle", b.base.valeur("SELECT race FROM ANIMALS WHERE uuid = 'an-1'"))
        b.synchroniser()
        assertEquals("Local", serveur.texte("ANIMALS", "an-1", "nom"))
        assertEquals("Beagle", serveur.texte("ANIMALS", "an-1", "race"))
        assertTrue(b.store.conflits().isEmpty())
    }

    @Test
    fun appareilConnuPresenteALaConnexionSuivante() = runBlocking<Unit> {
        val sessions = MemoireSessionStore()
        val api = SyncApiClient(serveur.client(), "http://127.0.0.1:8080", sessions)
        api.connecter("veto@test.invalid", "secret")
        api.deconnecter()
        assertNull(sessions.lire(), "la session est oubliée")
        // Le jeton d'appareil survit à la déconnexion et à un nouveau client (relance).
        val relance = SyncApiClient(serveur.client(), "http://127.0.0.1:8080", sessions)
        relance.connecter("veto@test.invalid", "secret")
        relance.profil()
        assertEquals(listOf(null, "appareil-1"), serveur.appareilsPresentes)
        // Un autre serveur ne le reçoit pas.
        assertNull(sessions.lireAppareil("https://autre.test"))
    }

    @Test
    fun connexionEtAdresses() = runBlocking<Unit> {
        val api = SyncApiClient(serveur.client(), "http://localhost:8080/api/v1", MemoireSessionStore())
        assertEquals("http://localhost:8080", api.baseUrl)
        assertFailsWith<AdresseServeurException> { SyncApiClient.normaliserAdresseServeur("http://exemple.test") }
        assertEquals("https://exemple.test", SyncApiClient.normaliserAdresseServeur("https://exemple.test/"))
        val refus = assertFailsWith<ApiException> { api.connecter("veto@test.invalid", "mauvais") }
        assertEquals("invalid_credentials", refus.code)
        for ((code, erreur) in listOf(null to "totp_required", "000000" to "invalid_totp")) {
            val e = assertFailsWith<ApiException> { api.connecter("admin@test.invalid", "secret", code) }
            assertEquals(erreur, e.code)
        }
        // Code de secours (lettres, tiret) tel que le champ de l'application le transmet.
        for (code in listOf("123456", SyncViewModel.normaliserCodeDoubleAuthentification(" abcde-fghij "))) {
            assertEquals("Dr Test", api.connecter("admin@test.invalid", "secret", code).user.displayName)
        }
        assertTrue(api.aUneSession())
        assertEquals("ws-1", api.espaces().single().id)
        api.deconnecter()
        assertFalse(api.aUneSession())
        val expiree = assertFailsWith<ApiException> { api.espaces() }
        assertTrue(expiree.authentificationRequise)
    }

    private fun animal(uuid: String, nom: String): JsonObject = buildJsonObject {
        put("uuid", uuid)
        put("nom", nom)
        for (colonne in listOf("dead", "sexId", "exam")) put(colonne, 0)
    }
}
