package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.ClientApi
import fr.vetbrain.vetnutri_mp.Sync.ProfilApi
import fr.vetbrain.vetnutri_mp.Sync.ReseauException
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Client de l'API pour la version web, entièrement en ligne. [adresseServeur] : origine du site,
 * sans `/api/v1`.
 *
 * Le navigateur garde et renvoie lui-même le cookie de session (`Set-Cookie` n'y est pas lisible) ;
 * hors navigateur (tests), il est renvoyé à la main. Le jeton CSRF, exigé par toute écriture, vient
 * de la connexion ou de `GET /auth/me`. Rien n'est gardé après la page.
 */
class ClientApiEnLigne(private val http: HttpClient, adresseServeur: String) :
        ClientApi(envoiAtomique = true), SourceValeursNutritives {

    private val base = adresseServeur.trimEnd('/')
    private var jetonCsrf: String? = null
    private var cookie: String? = null

    private val _sessionPerdue = MutableStateFlow(false)

    /**
     * Vrai quand le serveur a répondu « connexion requise » (401) à une requête autre que la
     * connexion (session expirée, fermée dans un autre onglet) ; repasse à faux à la connexion
     * suivante. Une page dans un espace revient alors à l'écran de connexion.
     */
    val sessionPerdue: StateFlow<Boolean> = _sessionPerdue.asStateFlow()

    /** Connexion ; [codeTotp] si le serveur l'exige (`totp_required`). */
    suspend fun connecter(email: String, motDePasse: String, codeTotp: String? = null): ProfilApi =
            appel(
                    HttpMethod.Post, CHEMIN_CONNEXION, corpsConnexion(email, motDePasse, codeTotp, durable = false),
                    ProfilApi.serializer(), csrf = false
            ).also { ouverte(it) }

    /** Fournisseurs d'identité proposés par le serveur (Google, Apple) ; aucun s'il est plus ancien. */
    suspend fun fournisseursExternes(): List<String> = fournisseurs()?.providers.orEmpty()

    /**
     * Fin d'une connexion par Google ou Apple ([corps] :
     * [fr.vetbrain.vetnutri_mp.Compte.ConnexionExterne.corpsFin]) : ouvre la session comme [connecter].
     */
    suspend fun terminerConnexionExterne(corps: String): ProfilApi =
            appel(HttpMethod.Post, "/auth/external/complete", corps, ProfilApi.serializer(), csrf = false)
                    .also { ouverte(it) }

    /** Origine du site (pages publiées : conditions d'utilisation, confidentialité). */
    val origine: String get() = base

    /**
     * Inscription (`POST /auth/register`, sans session ni jeton CSRF). [acceptation] : case des
     * conditions d'utilisation cochée, pour la version [versionConditions] affichée. Renvoie le
     * message du serveur (même réponse que l'adresse ait déjà un compte ou non).
     */
    suspend fun inscrire(
            email: String,
            motDePasse: String,
            nom: String,
            profession: String,
            numeroOrdre: String?,
            cleInvitation: String?,
            acceptation: Boolean,
            versionConditions: String,
            ecole: String? = null,
            defi: String? = null,
            solution: String? = null
    ): String {
        val corps = buildJsonObject {
            put("email", email.trim())
            put("password", motDePasse)
            put("displayName", nom.trim())
            put("profession", profession)
            numeroOrdre.ouNullSiVide()?.let { put("ordinalNumber", it) }
            ecole.ouNullSiVide()?.let { put("school", it) }
            cleInvitation.ouNullSiVide()?.let { put("invitationKey", it) }
            put("acceptTerms", acceptation)
            put("termsVersion", versionConditions)
            if (defi != null && solution != null) {
                put("challenge", defi)
                put("solution", solution)
            }
        }
        return appel(
                HttpMethod.Post, "/auth/register", corps.toString(), ReponseInscription.serializer(), csrf = false
        ).message
    }

    /**
     * Défi anti-robot de l'inscription (`POST /auth/register/challenge`), à résoudre par
     * [fr.vetbrain.vetnutri_mp.Utils.PreuveDeTravail] avant [inscrire]. Null quand le serveur n'en
     * demande pas (désactivé, ou serveur plus ancien sans cette route).
     */
    suspend fun defiInscription(): DefiInscription? = nullSiAbsente {
        appel(HttpMethod.Post, "/auth/register/challenge", "{}", DefiInscription.serializer(), csrf = false)
    }?.takeIf { it.required && it.challenge.isNotEmpty() }

    /** Profil de la session en cours (reprise après un rechargement de la page). */
    suspend fun profil(): ProfilApi =
            appel(HttpMethod.Get, "/auth/me", null, ProfilApi.serializer()).also { ouverte(it) }

    private fun ouverte(profil: ProfilApi) {
        jetonCsrf = profil.csrfToken
        _sessionPerdue.value = false
    }

    /**
     * Ferme la session sur le serveur : vrai si elle est fermée (2xx, ou 401 : déjà fermée). Faux
     * sinon : le cookie, que la page ne peut pas effacer, reste valide dans le navigateur, et la
     * page ne doit pas se présenter comme déconnectée.
     */
    suspend fun deconnecter(): Boolean {
        val fermee = try {
            texte(HttpMethod.Post, "/auth/logout", "{}")
            true
        } catch (e: ApiException) {
            if (e.status == 403) jetonCsrf = null // jeton refusé : relu par /auth/me au prochain essai
            e.authentificationRequise.also { fermee ->
                if (!fermee) AppLog.w("ClientApiEnLigne", "Déconnexion refusée par le serveur : ${e.message}")
            }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w("ClientApiEnLigne", "Déconnexion impossible : ${e.message}")
            false
        }
        if (fermee) {
            jetonCsrf = null
            cookie = null
        }
        return fermee
    }

    /**
     * Instantané de la base partagée, en texte (tests ; le navigateur le lit lui-même). [allege] :
     * sans les valeurs nutritionnelles, lues ensuite à la demande ; un serveur qui n'a pas ce
     * fichier (404) fait retomber sur l'instantané complet.
     */
    suspend fun instantaneTexte(allege: Boolean = false): String {
        if (allege) {
            try {
                return texte(HttpMethod.Get, "/catalog/snapshot?light=1", null)
            } catch (e: ApiException) {
                if (e.status != 404 || e.code != "light_snapshot_unavailable") throw e
            }
        }
        return texte(HttpMethod.Get, "/catalog/snapshot", null)
    }

    override suspend fun pourAliments(aliments: List<String>): Map<String, List<Pair<String, Double>>> {
        if (aliments.isEmpty()) return emptyMap()
        val corps = buildJsonObject { put("foods", JsonArray(aliments.map { JsonPrimitive(it) })) }.toString()
        val reponse = json.parseToJsonElement(texte(HttpMethod.Post, "/catalog/nutrient-values", corps)).jsonObject
        val libelles = (reponse["labels"] as? JsonArray).orEmpty().map {
            (it as? JsonPrimitive)?.contentOrNull.orEmpty()
        }
        val valeurs = reponse["values"] as? JsonObject ?: return emptyMap()
        return valeurs.mapValues { (_, paires) ->
            (paires as? JsonArray).orEmpty().mapNotNull { paire ->
                val p = paire as? JsonArray ?: return@mapNotNull null
                val libelle = (p.getOrNull(0) as? JsonPrimitive)?.intOrNull?.let { libelles.getOrNull(it) }
                        ?: return@mapNotNull null
                libelle to ((p.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: 0.0)
            }
        }
    }

    override suspend fun pourLibelle(libelle: String): Map<String, Double> {
        val texte = texte(HttpMethod.Get, "/catalog/nutrient-values?label=" + libelle.encodeURLParameter(), null)
        val valeurs = json.parseToJsonElement(texte).jsonObject["values"] as? JsonObject ?: return emptyMap()
        return valeurs.mapValues { (_, v) -> (v as? JsonPrimitive)?.doubleOrNull ?: 0.0 }
    }

    override suspend fun requete(
            methode: HttpMethod, chemin: String, corps: String?, csrf: Boolean
    ): String = withContext(AppDispatchers.IO) {
        if (csrf && jetonCsrf == null) profil()
        // Transport : dans le navigateur, le moteur Ktor signale l'échec de fetch par un
        // kotlin.Error (« Fail to fetch »), pas par une Exception : tout est attrapé ici.
        val (reponse, texte) = try {
            val r = http.request("$base/api/v1$chemin") {
                method = methode
                header("Accept", "application/json")
                cookie?.let { header("Cookie", "$COOKIE=$it") }
                if (csrf) jetonCsrf?.let { header("X-CSRF-Token", it) }
                if (corps != null) setBody(TextContent(corps, ContentType.Application.Json))
            }
            r to r.bodyAsText()
        } catch (e: Throwable) {
            e.rethrowIfCancellation()
            throw ReseauException(translate("sync.erreur.injoignable"), e)
        }
        lireCookie(reponse)
        if (reponse.status.value !in 200..299) {
            val erreur = erreur(reponse, texte)
            if (erreur.authentificationRequise) {
                // Session expirée ou fermée ailleurs (un 401 de la connexion est un refus des identifiants).
                if (chemin != CHEMIN_CONNEXION) _sessionPerdue.value = true
                jetonCsrf = null
            }
            throw erreur
        }
        texte
    }

    private fun lireCookie(reponse: HttpResponse) {
        for (entete in reponse.headers.getAll("Set-Cookie").orEmpty()) {
            val premier = entete.substringBefore(';').trim()
            if (!premier.startsWith("$COOKIE=")) continue
            cookie = premier.substringAfter('=').ifEmpty { null }
        }
    }

    /** Défi anti-robot : [difficulty] bits à zéro, à présenter au plus tôt [minDelay] s après sa remise. */
    @Serializable
    data class DefiInscription(
            val required: Boolean = false,
            val challenge: String = "",
            val difficulty: Int = 0,
            val minDelay: Int = 0,
            val expiresIn: Int = 0
    )

    @Serializable
    private data class ReponseInscription(val status: String = "", val message: String = "")

    private companion object {
        const val CHEMIN_CONNEXION = "/auth/login"
    }
}
