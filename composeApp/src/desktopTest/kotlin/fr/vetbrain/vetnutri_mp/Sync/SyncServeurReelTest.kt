package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Utils.AppLog
import java.io.File
import java.nio.file.Files
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.measureTimedValue
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue

/**
 * Essai de bout en bout contre un vrai serveur (facultatif, ignoré sans `VETNUTRI_E2E_URL`) :
 * deux bases Room associées au même espace, catalogue partagé complet, envoi initial, une
 * modification dans chaque sens, puis la même consultation et la même ration modifiées des deux côtés.
 *
 * Variables : `VETNUTRI_E2E_URL` (ex. http://127.0.0.1:8080), `VETNUTRI_E2E_EMAIL`,
 * `VETNUTRI_E2E_PASSWORD` d'un compte validé sans double authentification (serveur de test,
 * voir server/README.md). Chaque exécution crée des fiches neuves dans l'espace personnel.
 */
class SyncServeurReelTest {

    /** Appareil associé à l'espace personnel du compte. */
    private class Poste(url: String, private val dossier: String) : AutoCloseable {
        val base = BaseDeTest()
        val api = SyncApiClient(creerClientHttpSync(), url, MemoireSessionStore())
        lateinit var espace: String

        suspend fun associer(email: String, motDePasse: String) {
            espace = api.connecter(email, motDePasse).workspaces.first { it.type == "personal" }.id
            base.store.modifierEtat { it.copy(serverUrl = api.baseUrl, workspaceId = espace, trackingEnabled = true) }
        }

        suspend fun envoiInitial() = SyncEngine(base.store, api, dossier).envoiInitial()

        suspend fun synchroniser() = SyncEngine(base.store, api, dossier).synchroniser()

        suspend fun nom(animal: String) = base.valeur("SELECT nom FROM ANIMALS WHERE uuid = ?", animal)

        override fun close() = base.close()
    }

    /** Résultat et durée d'une étape, notés au journal. */
    private suspend fun <T> mesurer(etape: String, action: suspend () -> T): T {
        val (resultat, duree) = measureTimedValue { action() }
        AppLog.w("SyncE2E", "$etape : $resultat en $duree")
        return resultat
    }

    @Test
    fun deuxAppareilsContreLeServeur() = runBlocking<Unit> {
        val url = System.getenv("VETNUTRI_E2E_URL").orEmpty()
        assumeTrue("VETNUTRI_E2E_URL non défini : essai ignoré", url.isNotBlank())
        val email = System.getenv("VETNUTRI_E2E_EMAIL") ?: error("VETNUTRI_E2E_EMAIL manquant")
        val motDePasse = System.getenv("VETNUTRI_E2E_PASSWORD") ?: error("VETNUTRI_E2E_PASSWORD manquant")
        val dossier = Files.createTempDirectory("vetnutri-sync-e2e").toString()
        try {
            Poste(url, dossier).use { a ->
                Poste(url, dossier).use { b ->
                    for (poste in listOf(a, b)) poste.associer(email, motDePasse)
                    parcours(a, b)
                    for (poste in listOf(a, b)) poste.api.deconnecter()
                }
            }
        } finally {
            File(dossier).deleteRecursively()
        }
    }

    private suspend fun parcours(a: Poste, b: Poste) {
        val suffixe = UUID.randomUUID().toString().take(8)
        val animal = "e2e-an-$suffixe"
        val aliment = "e2e-food-$suffixe"
        val consultation = "e2e-co-$suffixe"
        val ration = "e2e-ra-$suffixe"
        a.base.aliment(aliment, "Ration ménagère E2E $suffixe", calcium = 1.2)
        a.base.animalAvecRation(animal, consultation, ration, aliment)

        mesurer("Envoi initial A") { a.envoiInitial() }
        assertTrue(a.base.store.attente(inclureBloquees = true).isEmpty(), "A : tout est envoyé")
        mesurer("Envoi initial B") { b.envoiInitial() }
        assertEquals("Rex", b.nom(animal))
        assertEquals(1.2, b.base.calcium(aliment))
        assertEquals(aliment, b.base.valeur("SELECT refAlimUnif FROM ALIMENTS WHERE refRation = ?", ration))

        b.base.executer("UPDATE ANIMALS SET nom = 'Rex E2E' WHERE uuid = ?", listOf(animal))
        assertEquals(1, b.synchroniser().envoyees)
        mesurer("Passage A sans changement de catalogue") { a.synchroniser() }
        assertEquals("Rex E2E", a.nom(animal))

        modifierDesDeuxCotes(a, b, consultation, ration)

        // Fiche personnelle citée modifiée : nouvelle version créée par le serveur.
        a.base.executer(
            "UPDATE NUTRIENT_VALUES SET value = 1.4 WHERE refAliment = ? AND nutrientLabel = 'Calcium'", listOf(aliment)
        )
        assertEquals(1, mesurer("Fiche citée modifiée") { a.synchroniser() }.nouvellesVersions)
        assertEquals(1.2, a.base.calcium(aliment))

        // Rien de neuf : l'état du serveur suffit, et il dit que l'autre appareil est au travail.
        a.synchroniser()
        assertEquals(BilanSync(autrePosteActif = true), a.synchroniser())
        val etat = a.api.etat(a.espace)!!
        assertEquals(a.base.store.lireEtat().lastRevision, etat.revision)
        assertEquals(a.base.store.lireEtat().visibleFingerprint, etat.groups)
        assertEquals(a.api.versionCatalogue(), etat.catalog)

        // Suppression de l'animal (cascade) vue par B.
        a.base.executer("DELETE FROM ANIMALS WHERE uuid = ?", listOf(animal))
        a.synchroniser()
        b.synchroniser()
        assertEquals(0L, b.base.valeur("SELECT COUNT(*) FROM RATIONS WHERE uuid = ?", ration))
        assertEquals(0L, b.base.valeur("SELECT COUNT(*) FROM ANIMALS WHERE uuid = ?", animal))
    }

    /**
     * Même consultation et même ration modifiées sur les deux appareils : champs réunis, le même
     * champ et la ration sont à trancher sur l'appareil arrivé en second, qui sait par qui.
     */
    private suspend fun modifierDesDeuxCotes(a: Poste, b: Poste, consultation: String, ration: String) {
        suspend fun modifier(poste: Poste, champs: String, quantite: Int) {
            poste.base.executer("UPDATE CONSULTATIONS SET $champs WHERE uuid = ?", listOf(consultation))
            poste.base.executer("UPDATE ALIMENTS SET quantity = $quantite WHERE refRation = ?", listOf(ration))
        }
        modifier(a, "observation = 'Vu par A'", 90)
        modifier(b, "observation = 'Vu par B', cRendu = 'Compte rendu de B'", 120)
        val revisionAvant = b.base.store.lireEtat().lastRevision
        a.synchroniser()
        val ligne = b.base.store.lireLigne("CONSULTATIONS", CleSync.simple(consultation))!!
        val refus = assertFailsWith<ApiException> {
            b.api.envoyer(b.espace, listOf(ChangementEnvoye("CONSULTATIONS", ligne, 1L)), revisionAvant)
        }
        assertEquals("sync_stale_revision", refus.code)
        b.synchroniser()
        a.synchroniser()
        for (base in listOf(a.base, b.base)) {
            val fiche =
                base.lignes("SELECT observation, cRendu FROM CONSULTATIONS WHERE uuid = ?", consultation).single()
            assertEquals(mapOf<String, Any?>("observation" to "Vu par A", "cRendu" to "Compte rendu de B"), fiche)
            val quantites = base.lignes(
                "SELECT a.quantity FROM ALIMENTS a JOIN RATIONS r ON r.uuid = a.refRation WHERE r.idConsult = ?",
                consultation
            )
            assertEquals(setOf<Any?>(90.0, 120.0), quantites.map { it["quantity"] }.toSet())
            assertEquals(2, quantites.size)
        }
        assertTrue(a.base.store.conflits().none { it.aDecider }, "A avait déjà enregistré")
        val conflits = b.base.store.conflits().filter { it.aDecider }
        assertEquals(setOf(TypeConflit.MODIFICATION, TypeConflit.RATION_DOUBLE), conflits.map { it.type }.toSet())
        assertEquals(listOf("observation"), conflits.single { it.type == TypeConflit.MODIFICATION }.champs)
        assertTrue(conflits.all { !it.auteur.isNullOrBlank() && it.dateAuteur != null }, "auteur et date : $conflits")
    }
}
