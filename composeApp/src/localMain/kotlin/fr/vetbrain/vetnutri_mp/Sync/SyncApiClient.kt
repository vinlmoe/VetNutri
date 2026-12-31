package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Enumer.TextConstant
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.clientHttp
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.URLBuilder
import io.ktor.http.content.TextContent
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path
import okio.SYSTEM
import okio.buffer
import okio.use

/** Client HTTP de la plateforme (OkHttp, Android, Darwin). */
fun creerClientHttpSync(): HttpClient = clientHttp { configurerClientSync() }

/**
 * Client de l'API pour les applications installées ([ClientApi] pour les routes communes).
 *
 * Session : cookie lu dans `Set-Cookie` et renvoyé à la main plutôt que par le module de cookies de
 * Ktor, pour le conserver dans [SessionStore] et parce que ce cookie `Secure` ne partirait pas vers
 * un serveur de développement en http. Jeton CSRF (exigé par toute écriture) : réponse de la
 * connexion ou `GET /auth/me`. Chaque requête prend un créneau de [regulateur].
 */
class SyncApiClient(
        private val http: HttpClient,
        adresseServeur: String,
        private val sessions: SessionStore,
        private val regulateur: RegulateurDebit = RegulateurDebit()
) : ClientApi(envoiAtomique = false) {
    val baseUrl: String = normaliserAdresseServeur(adresseServeur)

    private var session: SessionSync? = null
    private var sessionChargee = false

    private suspend fun sessionCourante(): SessionSync? {
        if (!sessionChargee) {
            session = sessions.lire()?.takeIf { it.serverUrl == baseUrl }
            sessionChargee = true
        }
        return session
    }

    /** Une session est-elle ouverte (peut-être expirée côté serveur) ? */
    suspend fun aUneSession(): Boolean = sessionCourante() != null

    /**
     * Connexion ; [codeTotp] si le serveur l'exige (`totp_required`). Session durable (30 jours sans
     * usage, 90 au plus) : le mot de passe n'est pas redemandé à chaque lancement.
     */
    suspend fun connecter(email: String, motDePasse: String, codeTotp: String? = null): ProfilApi {
        oublierSession()
        return garder(ouvrir("/auth/login", corpsConnexion(email, motDePasse, codeTotp, durable = true)))
    }

    /**
     * Connexions par le navigateur proposées par le serveur (compte VetNutri, Google, Apple) ; aucun s'il
     * est plus ancien.
     */
    suspend fun fournisseursExternes(): List<String> = fournisseurs()?.pourApplication().orEmpty()

    /**
     * Fin d'une connexion par Google ou Apple commencée dans le navigateur ([corps] : secret de
     * l'application), session durable comme [connecter]. Tant que le navigateur n'a pas fini :
     * ApiException `external_login_pending`.
     */
    suspend fun terminerConnexionExterne(corps: String): ProfilApi {
        // Pas de session envoyée : celle d'un autre compte resterait ouverte si la connexion échoue.
        val avant = sessionCourante()
        session = null
        val profil = try {
            ouvrir("/auth/external/complete", corps)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            // Session d'avant gardée tant que la connexion n'aboutit pas (attente, annulation).
            if (session == null && !(e is ApiException && e.authentificationRequise)) session = avant
            throw e
        }
        return garder(profil)
    }

    /**
     * Demande de connexion, avec le jeton d'appareil connu : le titulaire entre encore quand son
     * compte subit des essais de mot de passe venus d'ailleurs.
     */
    private suspend fun ouvrir(chemin: String, corps: String): ProfilApi {
        val appareil = sessions.lireAppareil(baseUrl)
        return decoder(
                ProfilApi.serializer(),
                avecReprises { requete(HttpMethod.Post, chemin, corps, csrf = false, appareil = appareil) }
        )
    }

    /** Garde la session que le serveur vient d'ouvrir, avec le jeton CSRF de [profil]. */
    private suspend fun garder(profil: ProfilApi): ProfilApi {
        val ouverte = session ?: throw SyncException(translate("sync.erreur.pasDeSession"))
        enregistrer(ouverte.copy(csrfToken = profil.csrfToken))
        return profil
    }

    /** Profil de la session en cours ; renouvelle le jeton CSRF. */
    suspend fun profil(): ProfilApi {
        val profil = appel(HttpMethod.Get, "/auth/me", null, ProfilApi.serializer())
        session?.let { enregistrer(it.copy(csrfToken = profil.csrfToken)) }
        return profil
    }

    /** Ferme la session sur le serveur (si possible) et l'oublie ici dans tous les cas. */
    suspend fun deconnecter() {
        try {
            if (sessionCourante() != null) texte(HttpMethod.Post, "/auth/logout", "{}")
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.d("SyncApi", "Déconnexion serveur impossible : ${e.message}")
        } finally {
            oublierSession()
        }
    }

    /** Télécharge l'instantané du catalogue dans [destination] (décompressé par le moteur HTTP). */
    suspend fun telechargerInstantane(destination: Path): Unit =
            withContext(AppDispatchers.IO) {
                val entetes = enTetes(csrf = false)
                executer {
                    http.prepareRequest(url("/catalog/snapshot")) {
                        method = HttpMethod.Get
                        poser(entetes)
                        timeout { requestTimeoutMillis = DELAI_INSTANTANE_MS }
                    }.execute { reponse ->
                        lireSession(reponse)
                        if (reponse.status.value !in 200..299) throw erreur(reponse, reponse.bodyAsText())
                        val canal = reponse.bodyAsChannel()
                        val tampon = ByteArray(64 * 1024)
                        FileSystem.SYSTEM.sink(destination).buffer().use { sortie ->
                            while (true) {
                                val lus = canal.readAvailable(tampon, 0, tampon.size)
                                if (lus < 0) break
                                if (lus > 0) sortie.write(tampon, 0, lus)
                            }
                        }
                    }
                }
            }

    private fun url(chemin: String) = "$baseUrl/api/v1$chemin"

    private suspend fun enTetes(csrf: Boolean): List<Pair<String, String>> {
        val liste = mutableListOf("Accept" to "application/json", "User-Agent" to AGENT)
        val courante = sessionCourante()
        if (courante != null) {
            liste += "Cookie" to "$COOKIE=${courante.token}"
            if (csrf) liste += "X-CSRF-Token" to (courante.csrfToken ?: profil().csrfToken)
        }
        return liste
    }

    private fun HttpRequestBuilder.poser(entetes: List<Pair<String, String>>) {
        entetes.forEach { (nom, valeur) -> header(nom, valeur) }
    }

    override suspend fun requete(methode: HttpMethod, chemin: String, corps: String?, csrf: Boolean): String =
            requete(methode, chemin, corps, csrf, appareil = null)

    /** [appareil] : jeton d'appareil connu, à la connexion seulement (aucun autre en-tête Cookie alors). */
    private suspend fun requete(
            methode: HttpMethod,
            chemin: String,
            corps: String?,
            csrf: Boolean,
            appareil: String?
    ): String {
        val entetes = enTetes(csrf) + listOfNotNull(appareil?.let { "Cookie" to "$COOKIE_APPAREIL=$it" })
        val reponse = executer {
            http.request(url(chemin)) {
                method = methode
                poser(entetes)
                if (corps != null) setBody(TextContent(corps, ContentType.Application.Json))
            }
        }
        lireSession(reponse)
        val texte = reponse.bodyAsText()
        if (reponse.status.value !in 200..299) {
            val erreur = erreur(reponse, texte)
            if (erreur.authentificationRequise) oublierSession()
            throw erreur
        }
        return texte
    }

    /** Exécute [bloc] à son tour ; toute panne du transport devient une [ReseauException]. */
    private suspend fun <T> executer(bloc: suspend () -> T): T = try {
        regulateur.attendre()
        bloc()
    } catch (e: SyncException) {
        throw e
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        throw ReseauException(translate("sync.erreur.injoignableAdresse"), e)
    }

    /** Cookie de session reçu : enregistré (ouvert ou renouvelé) ou oublié (effacé par le serveur). */
    private suspend fun lireSession(reponse: HttpResponse) {
        for (entete in reponse.headers.getAll("Set-Cookie").orEmpty()) {
            val premier = entete.substringBefore(';').trim()
            val valeur = premier.substringAfter('=')
            if (premier.startsWith("$COOKIE_APPAREIL=")) {
                if (valeur.isNotEmpty()) sessions.ecrireAppareil(baseUrl, valeur)
                continue
            }
            if (!premier.startsWith("$COOKIE=")) continue
            if (valeur.isEmpty()) oublierSession()
            else enregistrer(SessionSync(baseUrl, valeur, session?.takeIf { it.token == valeur }?.csrfToken))
        }
    }

    private suspend fun enregistrer(nouvelle: SessionSync) {
        session = nouvelle
        sessionChargee = true
        sessions.ecrire(nouvelle)
    }

    private suspend fun oublierSession() {
        session = null
        sessionChargee = true
        sessions.effacer()
    }

    companion object {
        const val COOKIE = ClientApi.COOKIE

        /** Jeton d'appareil connu, posé à une connexion réussie ([SessionStore.lireAppareil]). */
        const val COOKIE_APPAREIL = "__Host-vn_device"

        /** Le site refuse d'échanger des données avec une version plus ancienne que la sienne. */
        val AGENT = "VetNutriMP/${TextConstant.VERSION.value}"

        private const val DELAI_INSTANTANE_MS = 15 * 60_000L

        private val HOTES_LOCAUX = setOf("127.0.0.1", "localhost", "[::1]", "::1")

        /**
         * Adresse du serveur sans « / » final ni chemin `/api/v1`. HTTPS obligatoire (le cookie
         * `__Host-` l'exige), sauf `http://127.0.0.1`, `http://localhost` pour le développement.
         */
        fun normaliserAdresseServeur(adresse: String): String {
            var texte = adresse.trim().trimEnd('/')
            if (texte.endsWith("/api/v1")) texte = texte.removeSuffix("/api/v1")
            if (texte.isEmpty()) throw AdresseServeurException(translate("sync.erreur.adresseManquante"))
            val url = try {
                URLBuilder(texte).build()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                throw AdresseServeurException(translate("sync.erreur.adresseInvalide"))
            }
            val schema = url.protocol.name.lowercase()
            if (!texte.lowercase().startsWith("$schema://") || url.host.isBlank()) {
                throw AdresseServeurException(translate("sync.erreur.adresseHttps"))
            }
            when (schema) {
                "https" -> Unit
                "http" -> if (url.host !in HOTES_LOCAUX) {
                    throw AdresseServeurException(translate("sync.erreur.adresseHttpsSeulement"))
                }
                else -> throw AdresseServeurException(translate("sync.erreur.adresseHttps"))
            }
            if (url.parameters.names().isNotEmpty() || url.fragment.isNotEmpty() || url.user != null) {
                throw AdresseServeurException(translate("sync.erreur.adresseInvalide"))
            }
            return texte
        }
    }
}
