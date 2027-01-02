package fr.vetbrain.vetnutri_mp.Sync

import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob

/** Appareil d'un espace : base Room en mémoire, client de l'API et moteur de synchronisation. */
class Appareil(serveur: FauxServeur, private val dossier: String) : AutoCloseable {
    val base = BaseDeTest()
    val store get() = base.store
    lateinit var api: SyncApiClient
        private set
    lateinit var moteur: SyncEngine
        private set
    private lateinit var espace: String

    init {
        brancher(serveur)
    }

    /** Nouveau client sur [serveur], le même ou celui d'un autre espace ; le moteur écrit dans [magasin]. */
    fun brancher(serveur: FauxServeur, magasin: SyncLocalStore = store) {
        espace = serveur.espace
        api = SyncApiClient(serveur.client(), "http://127.0.0.1:8080", MemoireSessionStore())
        moteur = SyncEngine(magasin, api, dossier)
    }

    suspend fun associer() {
        api.connecter("veto@test.invalid", "secret")
        store.modifierEtat { it.copy(serverUrl = api.baseUrl, workspaceId = espace, trackingEnabled = true) }
    }

    suspend fun associerEtEnvoyer(): BilanSync {
        associer()
        return moteur.envoiInitial()
    }

    suspend fun synchroniser() = moteur.synchroniser()
    suspend fun executer(sql: String) = base.executer(sql)
    suspend fun nom(animal: String) = base.valeur("SELECT nom FROM ANIMALS WHERE uuid = ?", animal)
    suspend fun compter(table: String) = base.valeur("SELECT COUNT(*) FROM `$table`") as Long
    suspend fun calcium(aliment: String) = base.calcium(aliment)

    /** Plus rien à envoyer, refus compris. */
    suspend fun verifierRienEnAttente(message: String? = null) =
        assertEquals(emptyList(), store.attente(inclureBloquees = true), message)

    override fun close() = base.close()
}

/** Appareils d'un même [serveur], fermés ensemble par [close]. */
class Appareils(private val serveur: FauxServeur) : AutoCloseable {
    val dossier: String = Files.createTempDirectory("vetnutri-appareils").toString()
    private val ouverts = mutableListOf<Appareil>()

    fun nouveau() = Appareil(serveur, dossier).also { ouverts += it }

    /** Un animal et sa ration d'un aliment personnel, envoyés par le premier appareil et reçus par le second. */
    suspend fun deuxSynchronises(): Pair<Appareil, Appareil> {
        val a = nouveau()
        a.base.aliment("perso-1", "Croquettes maison")
        a.base.animalAvecRation("an-1", "co-1", "ra-1", "perso-1")
        a.associerEtEnvoyer()
        return a to nouveau().also { it.associerEtEnvoyer() }
    }

    override fun close() {
        ouverts.forEach { it.close() }
        File(dossier).deleteRecursively()
    }
}

/** Application installée branchée sur [serveur] : base Room en mémoire et [SyncManager]. */
class ApplicationEnEssai(private val serveur: FauxServeur, antiRebondMs: Long = 60_000) : AutoCloseable {
    val base = BaseDeTest()
    private val scope = CoroutineScope(SupervisorJob())
    private val dossier = Files.createTempDirectory("vetnutri-application").toString()
    val manager = nouveauManager(antiRebondMs)

    fun nouveauManager(antiRebondMs: Long = 60_000, ecartReceptionsMs: Long = ECART_RECEPTIONS_MS) = SyncManager(
        base.store, MemoireSessionStore(), serveur::client, scope,
        antiRebondMs = antiRebondMs, ecartReceptionsMs = ecartReceptionsMs, dossierTemporaire = dossier
    )

    /** Connexion au serveur, puis choix de l'espace ; le premier envoi reste à faire. */
    suspend fun associer(manager: SyncManager = this.manager) {
        assertNull(manager.definirServeur("http://127.0.0.1:8080"))
        assertTrue(manager.connecter("veto@test.invalid", "secret") is ResultatConnexion.Connecte)
        assertNull(manager.choisirEspace(serveur.espace))
    }

    suspend fun associerEtEnvoyer(manager: SyncManager = this.manager) {
        associer(manager)
        manager.envoyerDonneesLocales().join()
        assertNull(manager.etat.value.derniereErreur)
    }

    override fun close() {
        manager.arreter()
        base.fermerApres(scope)
        File(dossier).deleteRecursively()
    }
}

/** Session gardée en mémoire seulement. */
class MemoireSessionStore(private var session: SessionSync? = null) : SessionStore {
    override suspend fun lire(): SessionSync? = session
    override suspend fun ecrire(session: SessionSync) { this.session = session }
    override suspend fun effacer() { session = null }

    private val appareils = HashMap<String, String>()
    override suspend fun lireAppareil(serverUrl: String): String? = appareils[serverUrl]
    override suspend fun ecrireAppareil(serverUrl: String, jeton: String) { appareils[serverUrl] = jeton }
}
