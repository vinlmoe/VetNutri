package fr.vetbrain.vetnutri_mp.Sync

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * La même fiche modifiée sur plusieurs appareils : rien n'est perdu en silence, une ration n'est
 * jamais un mélange que personne n'a composé, et deux appareils finissent toujours dans le même état.
 */
class SyncEditionsMultiplesTest {

    private val serveur = FauxServeur()
    private val appareils = Appareils(serveur)

    @AfterTest
    fun fermer() = appareils.close()

    /** Réécrit toutes les lignes de la fiche, comme un enregistrement de l'application. */
    private suspend fun Appareil.enregistrerSansRienChanger() {
        executer("UPDATE ANIMALS SET nom = nom")
        executer("UPDATE CONSULTATIONS SET weight = weight")
        executer("UPDATE RATIONS SET name = name")
        executer("UPDATE ALIMENTS SET quantity = quantity")
    }

    /** Rations de la consultation : nom → aliments et quantités. */
    private suspend fun Appareil.rations(): Map<String, Map<String, Double>> =
        base.lignes("SELECT uuid, name FROM RATIONS ORDER BY name").associate { r ->
            r["name"] as String to
                base.lignes("SELECT refAlimUnif, quantity FROM ALIMENTS WHERE refRation = ?", r["uuid"])
                    .associate { it["refAlimUnif"] as String to it["quantity"] as Double }
        }

    private suspend fun Appareil.quantiteEn(ration: String, aliment: String, quantite: Double) = base.executer(
        "UPDATE ALIMENTS SET quantity = ? WHERE refRation = ? AND refAlimUnif = ?", listOf(quantite, ration, aliment)
    )

    private suspend fun deuxAppareils(): Pair<Appareil, Appareil> {
        val a = appareils.nouveau()
        a.base.aliment("croquettes", "Croquettes")
        a.base.aliment("huile", "Huile")
        a.base.aliment("riz", "Riz")
        a.base.animalAvecRation("an-1", "co-1", "ra-1", "croquettes")
        a.base.ligneDeRation("ra-1-l2", "ra-1", "huile", 5.0)
        a.associerEtEnvoyer()
        val b = appareils.nouveau()
        b.associerEtEnvoyer()
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 100.0, "huile" to 5.0)), b.rations())
        serveur.envois.clear()
        return a to b
    }

    private suspend fun assertIdentiques(a: Appareil, b: Appareil) {
        repeat(2) { a.synchroniser(); b.synchroniser() }
        val tables = listOf(
            "ANIMALS", "CONSULTATIONS", "RATIONS", "ALIMENTS", "RATION_SUPPLEMENTAL_VARIABLES", "SUPPLEMENTAL_VARIABLES"
        )
        for (table in tables) {
            suspend fun lignes(x: Appareil) = x.base.lignes("SELECT * FROM `$table`").toSet()
            assertEquals(lignes(a), lignes(b), "les deux appareils ont le même contenu de $table")
            assertEquals(serveur.vivantes(table).size, lignes(a).size, "le serveur aussi ($table)")
        }
        for (x in listOf(a, b)) {
            x.verifierRienEnAttente("plus rien à envoyer")
            assertEquals(0, x.store.compterRecuesEnInstance(), "plus rien en instance")
        }
    }

    @Test
    fun enregistrerSansRienChangerNEnvoieRien() = runBlocking<Unit> {
        val (a, _) = deuxAppareils()
        a.enregistrerSansRienChanger()
        assertTrue(a.store.attente().size >= 5)
        assertEquals(0, a.synchroniser().envoyees)
        assertTrue(serveur.envois.isEmpty(), "aucun envoi")
        a.verifierRienEnAttente()
    }

    @Test
    fun seuleLaLigneModifieePart() = runBlocking<Unit> {
        val (a, _) = deuxAppareils()
        a.enregistrerSansRienChanger()
        a.quantiteEn("ra-1", "croquettes", 250.0)
        a.synchroniser()
        assertEquals(listOf(listOf("ALIMENTS" to """["ra-1-l1"]""")), serveur.envois)
    }

    /** A passe les croquettes à 250 g, B (pas encore à jour) ajoute une observation. */
    @Test
    fun observationAilleursNeRemetPasLAncienneQuantite() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.quantiteEn("ra-1", "croquettes", 250.0)
        a.synchroniser()
        b.enregistrerSansRienChanger()
        b.executer("UPDATE CONSULTATIONS SET observation = 'Vue par B'")
        b.synchroniser()
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 250.0, "huile" to 5.0)), b.rations())
        assertEquals("Vue par B", serveur.texte("CONSULTATIONS", "co-1", "observation"))
        assertIdentiques(a, b)
        assertTrue(a.store.conflits().isEmpty() && b.store.conflits().isEmpty(), "rien à trancher")
    }

    @Test
    fun champsDifferentsDeLaMemeConsultationSontTousGardes() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.executer("UPDATE CONSULTATIONS SET weight = 13.0")
        b.executer("UPDATE CONSULTATIONS SET observation = 'Selles molles'")
        assertIdentiques(a, b)
        assertEquals(13.0, serveur.texte("CONSULTATIONS", "co-1", "weight")!!.toDouble())
        assertEquals("Selles molles", serveur.texte("CONSULTATIONS", "co-1", "observation"))
        assertTrue(b.store.conflits().isEmpty())
    }

    @Test
    fun memeChampEstRenduAvecLesDeuxVersions() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.executer("UPDATE CONSULTATIONS SET weight = 13.0")
        a.synchroniser()
        b.executer("UPDATE CONSULTATIONS SET weight = 14.0, observation = 'Pesé à jeun'")
        b.synchroniser()
        val conflit = b.store.conflits().single()
        assertEquals(listOf("weight"), conflit.champs)
        assertTrue(conflit.ligneEcartee!!.contains("14"))
        assertEquals(13.0, b.base.valeur("SELECT weight FROM CONSULTATIONS"))
        val observation = b.base.valeur("SELECT observation FROM CONSULTATIONS")
        assertEquals("Pesé à jeun", observation, "le reste de la saisie est gardé")
        assertIdentiques(a, b)
        assertTrue(a.store.conflits().isEmpty(), "seul le second appareil a quelque chose à trancher")
    }

    /** A change les croquettes, B l'huile. */
    @Test
    fun rationComposeeDesDeuxCotesEstGardeeEnDouble() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.quantiteEn("ra-1", "croquettes", 80.0)
        serveur.auteur = "u-2"
        a.synchroniser()
        serveur.auteur = "u-1"
        b.quantiteEn("ra-1", "huile", 12.0)
        b.synchroniser()
        val attendu = mapOf(
                "Ration A" to mapOf("croquettes" to 80.0, "huile" to 5.0),
                nomAutreVersion("Ration A") to mapOf("croquettes" to 100.0, "huile" to 12.0)
        )
        assertEquals(attendu, b.rations())
        val conflit = b.store.conflits().single()
        assertEquals(TypeConflit.RATION_DOUBLE, conflit.type)
        assertEquals("""["ra-1"]""", conflit.cle)
        assertEquals("Dr Claire Petit", conflit.auteur)
        assertTrue(conflit.aDecider)
        assertNotNull(b.store.lireLigne("RATIONS", conflit.copie!!))
        assertIdentiques(a, b)
        assertEquals(attendu, a.rations())
        assertEquals(1, b.store.conflits().size, "pas de nouvelle copie aux passages suivants")
    }

    /** A ajoute un aliment, B change une quantité, chacun sur son écran. */
    @Test
    fun alimentAjouteAilleursNEstPasPerdu() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.base.ligneDeRation("ra-1-l3", "ra-1", "riz", 40.0)
        a.synchroniser()
        b.executer("DELETE FROM ALIMENTS WHERE refAlimUnif = 'huile'")
        assertIdentiques(a, b)
        assertEquals(mapOf(
                "Ration A" to mapOf("croquettes" to 100.0, "huile" to 5.0, "riz" to 40.0),
                nomAutreVersion("Ration A") to mapOf("croquettes" to 100.0)
        ), a.rations())
    }

    @Test
    fun memeModificationDesDeuxCotesNeDemandeRien() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        for ((x, ligne) in listOf(a to "ligne-a", b to "ligne-b")) {
            x.quantiteEn("ra-1", "croquettes", 250.0)
            x.base.ligneDeRation(ligne, "ra-1", "riz", 40.0) // même aliment, autre identifiant
        }
        assertIdentiques(a, b)
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 250.0, "huile" to 5.0, "riz" to 40.0)), b.rations())
        assertTrue(a.store.conflits().isEmpty() && b.store.conflits().isEmpty())
    }

    /** Envois au même moment : chaque ligne est à sa bonne version, mais la ration serait mélangée. */
    @Test
    fun envoisSimultanesNeMelangentPasLaRation() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        b.quantiteEn("ra-1", "huile", 12.0)
        // Entre la réception et l'envoi de B, A modifie les croquettes.
        serveur.avantEnvoi = { serveur.modifierAilleurs("ALIMENTS", "ra-1-l1", "quantity" to 80.0) }
        b.synchroniser()
        assertEquals(mapOf(
                "Ration A" to mapOf("croquettes" to 80.0, "huile" to 5.0),
                nomAutreVersion("Ration A") to mapOf("croquettes" to 100.0, "huile" to 12.0)
        ), b.rations())
        assertIdentiques(a, b)
    }

    /** Serveur pas encore mis à jour (révision de base ignorée) : la version de chaque ligne protège encore. */
    @Test
    fun serveurAncienResteUtilisable() = runBlocking<Unit> {
        serveur.connaitRevisionDeBase = false
        val (a, b) = deuxAppareils()
        a.executer("UPDATE CONSULTATIONS SET weight = 13.0")
        b.executer("UPDATE CONSULTATIONS SET observation = 'Selles molles'")
        a.synchroniser()
        serveur.avantEnvoi = {
            serveur.modifierAilleurs("CONSULTATIONS", "co-1", "coefficientAjustement" to 1.2)
        }
        b.synchroniser()
        assertIdentiques(a, b)
        assertEquals("Selles molles", serveur.texte("CONSULTATIONS", "co-1", "observation"))
        assertEquals(1.2, serveur.texte("CONSULTATIONS", "co-1", "coefficientAjustement")!!.toDouble())
        assertTrue(b.store.conflits().isEmpty())
    }

    @Test
    fun rationSupprimeeIciEtModifieeAilleursEstRemise() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.quantiteEn("ra-1", "croquettes", 80.0)
        a.synchroniser()
        b.executer("DELETE FROM RATIONS")
        b.synchroniser()
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 80.0, "huile" to 5.0)), b.rations())
        assertEquals(TypeConflit.SUPPRESSION, b.store.conflits().single().type)
        assertIdentiques(a, b)
    }

    @Test
    fun consultationSupprimeeIciEtModifieeAilleursGardeSesRations() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.executer("UPDATE CONSULTATIONS SET observation = 'De A'")
        a.synchroniser()
        b.executer("DELETE FROM CONSULTATIONS")
        b.synchroniser()
        assertEquals("De A", b.base.valeur("SELECT observation FROM CONSULTATIONS"))
        assertEquals(1, b.rations().size)
        assertEquals("CONSULTATIONS", b.store.conflits().single().table)
        assertIdentiques(a, b)
        assertEquals(1.5, a.base.valeur("SELECT value FROM SUPPLEMENTAL_VARIABLES"))
    }

    /** B supprime l'animal pendant que A modifie une ration de sa consultation. */
    @Test
    fun animalSupprimeIciEtRationModifieeAilleursToutEstRemis() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.quantiteEn("ra-1", "croquettes", 80.0)
        a.synchroniser()
        b.executer("DELETE FROM ANIMALS")
        b.synchroniser()
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 80.0, "huile" to 5.0)), b.rations())
        assertEquals(1.5, b.base.valeur("SELECT value FROM SUPPLEMENTAL_VARIABLES"))
        val conflit = b.store.conflits().single()
        assertEquals("ANIMALS", conflit.table)
        assertEquals("server", conflit.gardee)
        assertIdentiques(a, b)
        assertFalse(serveur.ligne("ANIMALS", """["an-1"]""")!!.deleted)
    }

    @Test
    fun consultationAjouteeAilleursAUnAnimalSupprimeIci() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.base.inserer("CONSULTATIONS", "uuid" to "co-2", "idAnim" to "an-1", "weight" to 9.0)
        a.synchroniser()
        b.executer("DELETE FROM ANIMALS")
        assertIdentiques(a, b)
        assertEquals(2, b.base.lignes("SELECT uuid FROM CONSULTATIONS").size)
        assertEquals(1, b.rations().size)
    }

    @Test
    fun suppressionNonModifieeAilleursEstEnvoyee() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.executer("UPDATE CONSULTATIONS SET observation = 'Autre chose'")
        a.synchroniser()
        b.executer("DELETE FROM RATIONS")
        assertIdentiques(a, b)
        assertTrue(a.rations().isEmpty())
        assertTrue(b.store.conflits().isEmpty())
    }

    /** A supprime la consultation ; B a seulement retiré un aliment de sa ration. */
    @Test
    fun consultationSupprimeeAilleursEtRationModifieeIci() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.executer("DELETE FROM CONSULTATIONS")
        a.synchroniser()
        b.executer("DELETE FROM ALIMENTS WHERE refAlimUnif = 'huile'")
        b.synchroniser()
        assertEquals(mapOf("Ration A" to mapOf("croquettes" to 100.0)), b.rations())
        assertEquals("CONSULTATIONS", b.store.conflits().single().table, "un seul signalement pour toute la fiche")
        assertIdentiques(a, b)
        assertEquals(1.5, a.base.valeur("SELECT value FROM SUPPLEMENTAL_VARIABLES"), "la fiche revient entière")
    }

    @Test
    fun supprimeeDesDeuxCotes() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.executer("DELETE FROM CONSULTATIONS")
        a.synchroniser()
        b.quantiteEn("ra-1", "huile", 12.0)
        b.executer("DELETE FROM CONSULTATIONS")
        assertIdentiques(a, b)
        assertTrue(b.store.conflits().isEmpty())
        assertEquals(0, serveur.vivantes("CONSULTATIONS").size)
    }

    @Test
    fun reponsePerdueNeFaitPasUnConflitAvecSoiMeme() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        b.quantiteEn("ra-1", "croquettes", 250.0)
        b.executer("UPDATE ANIMALS SET nom = 'Rex II'")
        b.base.inserer("RATIONS", "uuid" to "ra-2", "idConsult" to "co-1", "name" to "Ration B")
        b.base.ligneDeRation("ra-2-l1", "ra-2", "riz", 60.0)
        serveur.perdreReponseEnvoi = true
        assertFailsWith<Exception> { b.synchroniser() }
        assertTrue(b.store.attente().isNotEmpty(), "rien n'est confirmé")
        // L'utilisateur continue sa saisie avant le passage suivant.
        b.quantiteEn("ra-1", "croquettes", 260.0)
        b.quantiteEn("ra-2", "riz", 70.0)
        b.executer("UPDATE ANIMALS SET nom = 'Rex III'")
        assertIdentiques(a, b)
        assertTrue(b.store.conflits().isEmpty(), "ses propres lignes ne sont pas celles d'un autre")
        assertEquals(
            mapOf(
                "Ration A" to mapOf("croquettes" to 260.0, "huile" to 5.0),
                "Ration B" to mapOf("riz" to 70.0)
            ),
            a.rations()
        )
        assertEquals("Rex III", a.nom("an-1"))
    }

    /** Lignes d'une ration modifiée ici reçues avant une coupure : elles attendent le passage suivant. */
    @Test
    fun rationEnInstanceSurvitAUneInterruption() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        a.quantiteEn("ra-1", "croquettes", 80.0)
        a.synchroniser()
        b.quantiteEn("ra-1", "huile", 12.0)
        // Assez de lignes pour deux pages ; la coupure suit la première.
        val animal = serveur.ligne("ANIMALS", """["an-1"]""")!!.row
        repeat(600) { serveur.ecrireDirectement("ANIMALS", JsonObject(animal + ("uuid" to JsonPrimitive("lot-$it")))) }
        val coupure = SyncEngine(StoreCoupe(b.store), b.api, appareils.dossier)
        assertFailsWith<IllegalStateException> { coupure.synchroniser() }
        assertTrue(b.store.compterRecuesEnInstance() > 0)
        val dIci = mapOf("Ration A" to mapOf("croquettes" to 100.0, "huile" to 12.0))
        assertEquals(dIci, b.rations(), "la ration d'ici est intacte")
        assertIdentiques(a, b)
        assertEquals(2, b.rations().size)
    }

    /** Magasin qui tombe en panne une fois la première page de réception enregistrée. */
    private class StoreCoupe(private val interne: SyncLocalStore) : SyncLocalStore by interne {
        private var coupe = false

        override suspend fun modifierEtat(transformation: (EtatSyncLocal) -> EtatSyncLocal): EtatSyncLocal {
            val avant = interne.lireEtat().lastRevision
            val apres = interne.modifierEtat(transformation)
            if (apres.lastRevision != avant && !coupe) {
                coupe = true
                error("Coupure simulée")
            }
            return apres
        }
    }

    @Test
    fun troisAppareilsQuiSeCroisentConvergent() = runBlocking<Unit> {
        val (a, b) = deuxAppareils()
        val c = appareils.nouveau()
        c.associerEtEnvoyer()
        a.quantiteEn("ra-1", "croquettes", 80.0)
        b.quantiteEn("ra-1", "huile", 12.0)
        c.executer("UPDATE RATIONS SET name = 'Ration du soir'")
        c.executer("UPDATE CONSULTATIONS SET observation = 'Par C'")
        b.executer("UPDATE CONSULTATIONS SET weight = 15.0")
        repeat(3) { listOf(c, a, b).forEach { it.synchroniser() } }
        assertIdentiques(a, b)
        assertIdentiques(b, c)
        assertEquals("Par C", a.base.valeur("SELECT observation FROM CONSULTATIONS"))
        assertEquals(15.0, a.base.valeur("SELECT weight FROM CONSULTATIONS"))
        assertEquals(2, a.rations().size)
        val duSoir = mapOf("croquettes" to 80.0, "huile" to 5.0)
        assertEquals(duSoir, a.rations()["Ration du soir"], "un nom changé ailleurs n'est pas une autre composition")
        assertFalse("Ration A" in a.rations())
    }
}
