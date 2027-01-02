package fr.vetbrain.vetnutri_mp.Sync

import java.io.File
import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject

/**
 * Cas limites du moteur de synchronisation : lignes reçues dans un ordre qui casse les clés
 * étrangères (gardées dans SYNC_INBOX), serveur restauré d'une sauvegarde, suppression reçue alors
 * que des lignes rattachées sont modifiées ici, doublons d'index unique, conversion interrompue,
 * changement d'espace, rôle sans droit d'écriture, droits du fichier de session.
 */
class SyncEngineRobustesseTest {

    private val serveur = FauxServeur()
    private val appareils = Appareils(serveur)

    @AfterTest
    fun fermer() = appareils.close()

    /** Lignes (animal, consultation) au format de l'API, lues d'une base Room. */
    private suspend fun animalEtConsultation(animal: String, consultation: String): Pair<JsonObject, JsonObject> =
            BaseDeTest().use { source ->
                source.inserer("ANIMALS", "uuid" to animal, "nom" to "Médor")
                source.inserer("CONSULTATIONS", "uuid" to consultation, "idAnim" to animal, "weight" to 8.0)
                source.store.lireLigne("ANIMALS", CleSync.simple(animal))!! to
                    source.store.lireLigne("CONSULTATIONS", CleSync.simple(consultation))!!
            }

    @Test
    fun ligneRecueAvantSonParentEstGardeePuisAppliquee() = runBlocking<Unit> {
        val a = appareils.nouveau()
        a.associerEtEnvoyer()
        val (animal, consultation) = animalEtConsultation("an-x", "co-x")

        // Consultation reçue sans son animal (écrit plus tard sur le serveur) : gardée, la
        // réception continue et la révision avance.
        serveur.ecrireDirectement("CONSULTATIONS", consultation)
        a.moteur.recevoir(serveur.espace)
        assertEquals(1, a.store.compterRecuesEnInstance())
        assertEquals(0L, a.compter("CONSULTATIONS"))
        assertEquals(serveur.revision, a.store.lireEtat().lastRevision)

        // Le parent arrive à un passage suivant : la ligne gardée est appliquée.
        serveur.ecrireDirectement("ANIMALS", animal)
        a.moteur.recevoir(serveur.espace)
        assertEquals(0, a.store.compterRecuesEnInstance())
        assertEquals(1L, a.compter("CONSULTATIONS"))
        assertEquals(1L, a.store.meta("CONSULTATIONS", """["co-x"]""")!!.rowVersion)
        a.verifierRienEnAttente("les lignes reçues ne repartent pas")
    }

    @Test
    fun parentModifieApresSesEnfantsArriveDansLeBonOrdre() = runBlocking<Unit> {
        val a = appareils.nouveau()
        a.associerEtEnvoyer()
        a.base.inserer("ANIMALS", "uuid" to "an-y", "nom" to "Avant")
        a.base.inserer("CONSULTATIONS", "uuid" to "co-y", "idAnim" to "an-y", "weight" to 4.0)
        a.synchroniser()
        // L'animal, modifié ensuite, a une révision plus récente que sa consultation.
        a.executer("UPDATE ANIMALS SET nom = 'Après' WHERE uuid = 'an-y'")
        a.synchroniser()
        val revisionDeLaConsultation = serveur.ligne("CONSULTATIONS", """["co-y"]""")!!.revision
        assertTrue(serveur.ligne("ANIMALS", """["an-y"]""")!!.revision > revisionDeLaConsultation)

        val b = appareils.nouveau()
        b.associerEtEnvoyer()
        assertEquals("Après", b.nom("an-y"))
        assertEquals(1L, b.compter("CONSULTATIONS"))
        assertEquals(0, b.store.compterRecuesEnInstance())
        b.verifierRienEnAttente()
    }

    @Test
    fun serveurRestaureLaVersionPlusRecenteDeLAppareilEstRenvoyee() = runBlocking<Unit> {
        val (a, _) = appareils.deuxSynchronises()
        val sauvegarde = serveur.sauvegarder()
        a.executer("UPDATE ANIMALS SET nom = 'Après la sauvegarde' WHERE uuid = 'an-1'")
        a.synchroniser()
        assertEquals(2L, a.store.meta("ANIMALS", """["an-1"]""")!!.rowVersion)

        // Le serveur revient à la sauvegarde : il ne connaît plus que la version 1 (« Rex »).
        serveur.restaurer(sauvegarde)
        a.synchroniser()
        assertEquals("Après la sauvegarde", a.nom("an-1"), "la version plus récente de l'appareil n'est pas écrasée")
        assertEquals("Après la sauvegarde", serveur.texte("ANIMALS", "an-1", "nom"))
        a.verifierRienEnAttente()
        assertTrue(a.store.conflits().any { it.type == TypeConflit.MODIFICATION && it.gardee == "local" })
        // Passage suivant : l'écho de la version renvoyée ne change rien.
        a.synchroniser()
        assertEquals("Après la sauvegarde", a.nom("an-1"))
        assertEquals(serveur.revision, a.store.lireEtat().lastRevision)
        a.verifierRienEnAttente()
    }

    @Test
    fun suppressionRecueNEffacePasDesLignesRattacheesModifiees() = runBlocking<Unit> {
        val (a, b) = appareils.deuxSynchronises()
        b.executer("UPDATE CONSULTATIONS SET weight = 13.5 WHERE uuid = 'co-1'")
        a.executer("DELETE FROM ANIMALS WHERE uuid = 'an-1'")
        a.synchroniser()
        assertTrue(serveur.ligne("CONSULTATIONS", """["co-1"]""")!!.deleted)

        // Réception seule (avant tout envoi) : l'animal et sa consultation modifiée restent.
        b.moteur.recevoir(serveur.espace)
        assertEquals("Rex", b.nom("an-1"))
        assertEquals(13.5, b.base.valeur("SELECT weight FROM CONSULTATIONS WHERE uuid = 'co-1'"))
        assertTrue(b.store.conflits().any { it.type == TypeConflit.SUPPRESSION && it.table == "ANIMALS" })
        assertTrue(b.base.attente().contains("ANIMALS upsert" to """["an-1"]"""))

        // Envoi : le serveur les restaure, puis l'autre appareil les reçoit.
        b.synchroniser()
        assertFalse(serveur.ligne("ANIMALS", """["an-1"]""")!!.deleted)
        assertFalse(serveur.ligne("CONSULTATIONS", """["co-1"]""")!!.deleted)
        b.verifierRienEnAttente()
        a.synchroniser()
        assertEquals("Rex", a.nom("an-1"))
        assertEquals(13.5, a.base.valeur("SELECT weight FROM CONSULTATIONS WHERE uuid = 'co-1'"))
    }

    @Test
    fun doublonDIndexUniqueLaLigneDuServeurEstGardee() = runBlocking<Unit> {
        val (a, b) = appareils.deuxSynchronises()
        // Les deux appareils créent le même mot-clé (index unique sur le libellé).
        a.base.inserer("CONSULTATION_KEYWORDS", "uuid" to "a-m1", "label" to "Obésité")
        b.base.inserer("CONSULTATION_KEYWORDS", "uuid" to "b-m1", "label" to "Obésité")
        a.synchroniser()
        b.synchroniser()

        assertEquals(listOf("a-m1"), b.base.lignes("SELECT uuid FROM CONSULTATION_KEYWORDS").map { it["uuid"] })
        assertEquals(0, b.store.compterRecuesEnInstance())
        b.verifierRienEnAttente()
        val doublon = b.store.conflits().single { it.type == TypeConflit.DOUBLON }
        assertTrue(doublon.ligneEcartee!!.contains("b-m1"), "la ligne locale écartée est gardée")
        assertNull(serveur.ligne("CONSULTATION_KEYWORDS", """["b-m1"]"""))
    }

    /** Store qui tombe en panne à la première transaction qui suit une conversion. */
    private class StoreInterrompu(private val interne: SyncLocalStore) : SyncLocalStore by interne {
        private var arme = false
        var panne = false

        override suspend fun <R> appliquer(bloc: suspend EcritureLocale.() -> R): R {
            if (arme && !panne) {
                panne = true
                error("Panne simulée pendant l'application de l'instantané")
            }
            val r = interne.appliquer(bloc)
            if (!panne && interne.conflits().any { it.type == TypeConflit.CONVERSION }) arme = true
            return r
        }
    }

    @Test
    fun conversionInterrompueNestPasRefaite() = runBlocking<Unit> {
        serveur.publierAlimentStandard()
        val a = appareils.nouveau()
        a.base.aliment("std-1", "Aliment standard", calcium = 2.5, date = "2026-01-01")
        a.base.animalAvecRation("an-1", "co-1", "ra-1", "std-1")
        a.associer()
        val interrompu = StoreInterrompu(a.base.store)
        a.brancher(serveur, interrompu)
        a.api.connecter("veto@test.invalid", "secret")
        assertFailsWith<IllegalStateException> { a.moteur.envoiInitial() }
        assertTrue(interrompu.panne)
        assertEquals(1.0, a.calcium("std-1"), "l'original est remis à sa version partagée avec la conversion")

        // Nouvel essai : la fiche n'est pas convertie une seconde fois.
        a.brancher(serveur)
        a.api.connecter("veto@test.invalid", "secret")
        a.moteur.envoiInitial()
        assertEquals(2L, a.compter("FOOD"))
        assertEquals(1, a.store.conflits().count { it.type == TypeConflit.CONVERSION })
        val copie = a.base.valeur("SELECT refAlimUnif FROM ALIMENTS WHERE uuid = 'ra-1-l1'") as String
        assertEquals(2.5, a.calcium(copie))
        assertEquals(1.0, a.calcium("std-1"))
        a.verifierRienEnAttente()
    }

    @Test
    fun changementDEspaceNEnvoiePasLesDonneesDeLAncien() = runBlocking<Unit> {
        val a = appareils.nouveau()
        a.base.inserer("ANIMALS", "uuid" to "an-1", "nom" to "Synchronisé")
        a.associerEtEnvoyer()
        a.base.inserer("ANIMALS", "uuid" to "an-p", "nom" to "Pas encore envoyé")
        assertEquals(1, a.store.attente().size)

        // L'appareil quitte ws-1 pour ws-2.
        a.store.reinitialiser(garderServeur = true)
        a.base.inserer("ANIMALS", "uuid" to "an-n", "nom" to "Créé hors espace")
        val ws2 = FauxServeur("ws-2")
        a.brancher(ws2)
        a.associerEtEnvoyer()
        assertEquals(listOf("an-n"), ws2.vivantes("ANIMALS").map { it.texte("uuid") })
        assertEquals(TablesSynchronisees.PORTEE_ANCIEN_ESPACE, a.store.meta("ANIMALS", """["an-1"]""")!!.portee)
        assertEquals(TablesSynchronisees.PORTEE_ANCIEN_ESPACE, a.store.meta("ANIMALS", """["an-p"]""")!!.portee)
        assertEquals(2, a.store.compterDonneesAnciensEspaces())
        // Une modification d'une ligne de l'ancien espace ne part pas vers le nouveau.
        a.executer("UPDATE ANIMALS SET nom = 'Modifié dans ws-2' WHERE uuid = 'an-1'")
        a.synchroniser()
        assertNull(ws2.ligne("ANIMALS", """["an-1"]"""))
        a.verifierRienEnAttente()

        // Retour dans ws-1 : ses lignes redeviennent les siennes et la ligne en attente part.
        a.store.reinitialiser(garderServeur = true)
        a.brancher(serveur)
        a.associerEtEnvoyer()
        assertNotNull(serveur.ligne("ANIMALS", """["an-p"]"""))
        assertEquals("Modifié dans ws-2", serveur.texte("ANIMALS", "an-1", "nom"))
        assertNull(serveur.ligne("ANIMALS", """["an-n"]"""), "la ligne de ws-2 ne part pas vers ws-1")
        assertEquals(TablesSynchronisees.PORTEE_ESPACE, a.store.meta("ANIMALS", """["an-1"]""")!!.portee)
        assertEquals(1, a.store.compterDonneesAnciensEspaces())

        // Retrait des données des anciens espaces.
        assertEquals(1, a.store.supprimerDonneesAnciensEspaces())
        assertNull(a.nom("an-n"))
        assertEquals("Modifié dans ws-2", a.nom("an-1"))
        assertEquals(0, a.store.compterDonneesAnciensEspaces())
        a.verifierRienEnAttente()
    }

    @Test
    fun roleSansDroitDEcritureLesModificationsSontEcartees() = runBlocking<Unit> {
        val (a, _) = appareils.deuxSynchronises()
        serveur.tablesInterdites += "ANIMALS"
        a.executer("UPDATE ANIMALS SET nom = 'Refusé' WHERE uuid = 'an-1'")
        a.base.inserer("ANIMALS", "uuid" to "an-z", "nom" to "Nouveau")
        val bilan = a.synchroniser()
        assertEquals(0, bilan.refusees, "pas de refus bloqué qui reviendrait à chaque passage")
        assertEquals("Rex", a.nom("an-1"), "remis dans son état serveur")
        assertNull(a.nom("an-z"), "jamais sur le serveur : retiré de l'appareil")
        a.verifierRienEnAttente()
        val ecartees = a.store.conflits().filter { it.type == TypeConflit.LECTURE_SEULE }
        assertEquals(2, ecartees.size)
        assertTrue(ecartees.any { it.ligneEcartee!!.contains("Refusé") })
        assertTrue(ecartees.any { it.ligneEcartee!!.contains("Nouveau") })
    }

    @Test
    fun ligneOrphelineEnAttenteEstRetireeAuLieuDEtreRefuseeAChaquePassage() = runBlocking<Unit> {
        val (a, _) = appareils.deuxSynchronises()
        // Variable de ration dont la ration n'existe pas (reste d'une suppression sans cascade).
        a.executer("PRAGMA foreign_keys = OFF")
        a.base.inserer("RATION_SUPPLEMENTAL_VARIABLES", "idRation" to "ra-disparue", "value" to 50.0)
        a.executer("PRAGMA foreign_keys = ON")
        assertEquals(1, a.store.attente().count { it.table == "RATION_SUPPLEMENTAL_VARIABLES" })

        val bilan = a.synchroniser()
        assertEquals(0, bilan.refusees)
        assertEquals(0L, a.compter("RATION_SUPPLEMENTAL_VARIABLES"), "ligne orpheline retirée de l'appareil")
        a.verifierRienEnAttente("plus rien à envoyer ni de refus")
        assertEquals(1L, a.compter("RATIONS"), "les lignes rattachées à un parent présent restent")
    }

    @Test
    fun fichierDeSessionLisibleParLeSeulProprietaire() = runBlocking<Unit> {
        val chemin = File(appareils.dossier, "session/sync_session.json")
        val sessions = FichierSessionStore(chemin.absolutePath)
        sessions.ecrire(SessionSync("https://exemple.test", "jeton-secret", "csrf"))
        sessions.ecrire(SessionSync("https://exemple.test", "jeton-2", "csrf"))
        assertEquals("jeton-2", sessions.lire()!!.token)
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            for ((fichier, droits) in listOf(chemin to "rw-------", chemin.parentFile to "rwx------")) {
                assertEquals(droits, PosixFilePermissions.toString(Files.getPosixFilePermissions(fichier.toPath())))
            }
        }
        assertFalse(File(chemin.absolutePath + ".tmp").exists())
        sessions.effacer()
        assertNull(sessions.lire())
    }
}
