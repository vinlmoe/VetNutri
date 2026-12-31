package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM

/**
 * Session ouverte sur un serveur : valeur du cookie `__Host-vn_session` et jeton CSRF associé.
 * Le serveur la ferme après 30 min d'inactivité et 12 h au plus : la garder ne sert qu'à éviter de
 * redemander le mot de passe à chaque démarrage dans cet intervalle. Le mot de passe n'est jamais
 * conservé.
 */
@Serializable
data class SessionSync(val serverUrl: String, val token: String, val csrfToken: String? = null)

/** Conservation de la session entre deux lancements. */
interface SessionStore {
    suspend fun lire(): SessionSync?
    suspend fun ecrire(session: SessionSync)
    suspend fun effacer()

    /**
     * Jeton d'appareil connu (cookie `__Host-vn_device`) reçu de [serverUrl] à une connexion
     * réussie. Il ne donne aucun accès : présenté avec le bon mot de passe, il laisse entrer le
     * titulaire quand son compte subit des essais de mot de passe. Gardé après la déconnexion.
     */
    suspend fun lireAppareil(serverUrl: String): String? = null
    suspend fun ecrireAppareil(serverUrl: String, jeton: String) {}
}

/** Jeton d'appareil connu d'un serveur. */
@Serializable
data class AppareilSync(val serverUrl: String, val token: String)

/**
 * Session dans un fichier privé de l'application ([EmplacementSessionSync] : dossier sans
 * sauvegarde automatique sur Android et iOS, droits du seul propriétaire sur desktop), hors des
 * préférences et de la base (que les sauvegardes copient). Limite : le fichier n'est pas chiffré
 * par un trousseau du système ; la session expire de toute façon côté serveur (30 min
 * d'inactivité, 12 h au plus) et la déconnexion l'efface.
 */
class FichierSessionStore(private val chemin: String = EmplacementSessionSync.chemin()) : SessionStore {
    private val verrou = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    private val cheminAppareil = "$chemin.appareil"

    override suspend fun lire(): SessionSync? = verrou.withLock { lireFichier(chemin, SessionSync.serializer()) }

    override suspend fun ecrire(session: SessionSync) = verrou.withLock {
        ecrireFichier(chemin, json.encodeToString(SessionSync.serializer(), session))
    }

    override suspend fun lireAppareil(serverUrl: String): String? = verrou.withLock {
        lireFichier(cheminAppareil, AppareilSync.serializer())?.takeIf { it.serverUrl == serverUrl }?.token
    }

    override suspend fun ecrireAppareil(serverUrl: String, jeton: String) = verrou.withLock {
        ecrireFichier(cheminAppareil, json.encodeToString(AppareilSync.serializer(), AppareilSync(serverUrl, jeton)))
    }

    /** Contenu du fichier ; null s'il manque ou ne se lit pas. */
    private suspend fun <T> lireFichier(chemin: String, serializer: KSerializer<T>): T? =
            withContext(AppDispatchers.IO) {
        val path = chemin.toPath()
        lireOuNull("SessionSync", "Fichier de session illisible, ignoré") {
            if (FileSystem.SYSTEM.exists(path))
                json.decodeFromString(serializer, FileSystem.SYSTEM.read(path) { readUtf8() })
            else null
        }
    }

    private suspend fun ecrireFichier(chemin: String, contenu: String) {
        withContext(AppDispatchers.IO) {
            val path = chemin.toPath()
            path.parent?.let { FileSystem.SYSTEM.createDirectories(it) }
            val temporaire = "$chemin.tmp".toPath()
            // Fichier créé vide avec les droits du seul propriétaire AVANT d'y écrire le jeton :
            // aucune fenêtre pendant laquelle il serait lisible par d'autres comptes du poste.
            FileSystem.SYSTEM.delete(temporaire, mustExist = false)
            EmplacementSessionSync.creerFichierPrive(temporaire.toString())
            FileSystem.SYSTEM.write(temporaire) { writeUtf8(contenu) }
            FileSystem.SYSTEM.atomicMove(temporaire, path)
        }
    }

    override suspend fun effacer() = verrou.withLock {
        withContext(AppDispatchers.IO) { FileSystem.SYSTEM.delete(chemin.toPath(), mustExist = false) }
    }
}

/** Emplacement du fichier de session, propre à chaque plateforme. */
expect object EmplacementSessionSync {
    /** Chemin absolu du fichier de session. */
    fun chemin(): String

    /**
     * Crée le fichier vide (il ne doit pas exister), lisible et modifiable par son seul propriétaire
     * quand la plateforme le permet (le dossier parent aussi, sur desktop). Les écritures suivantes
     * gardent ces droits.
     */
    fun creerFichierPrive(chemin: String)
}
