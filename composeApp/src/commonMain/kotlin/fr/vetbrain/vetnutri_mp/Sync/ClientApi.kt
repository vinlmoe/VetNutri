package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Compte.ReponseFournisseurs
import fr.vetbrain.vetnutri_mp.EnLigne.TransportEspace
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.delay
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Routes de l'API (`/api/v1`) communes aux applications installées et à la version web
 * ([fr.vetbrain.vetnutri_mp.EnLigne.ClientApiEnLigne]) ; chaque client garde sa session et son
 * transport ([requete]).
 *
 * [envoiAtomique] : les envois sont tout ou rien (une saisie web n'est jamais enregistrée à moitié).
 */
abstract class ClientApi(private val envoiAtomique: Boolean) : AppelApi, TransportEspace {

    override suspend fun etat(espace: String): EtatServeur? =
            // Un espace devenu inaccessible répond 404 aussi : la lecture suivante le dira.
            nullSiAbsente {
                appel(HttpMethod.Get, cheminEspace(espace, "/sync/state"), null, EtatServeur.serializer())
            }

    override suspend fun recevoir(espace: String, depuis: Long, limite: Int): ReponseReception = appel(
            HttpMethod.Get, cheminEspace(espace, "/sync?since=$depuis&limit=$limite"), null,
            ReponseReception.serializer()
    )

    override suspend fun envoyer(
            espace: String, changements: List<ChangementEnvoye>, revisionDeBase: Long?
    ): ReponseEnvoi = appel(
            HttpMethod.Post, cheminEspace(espace, "/sync"),
            json.encodeToString(CorpsEnvoi.serializer(), CorpsEnvoi(changements, envoiAtomique, revisionDeBase)),
            ReponseEnvoi.serializer()
    )

    override suspend fun fichesVisibles(espace: String, empreinte: String?): ReponseVisible = appel(
            HttpMethod.Get,
            cheminEspace(espace, "/catalog/visible") + empreinte?.let { "?since=" + segment(it) }.orEmpty(),
            null, ReponseVisible.serializer()
    )

    override suspend fun nouvelleVersion(
            espace: String, table: String, rowId: String, contenu: JsonObject
    ): ReponseNouvelleVersion = appel(
            HttpMethod.Post,
            cheminEspace(espace, "/catalog/${segment(table)}/${segment(rowId)}/new-version"),
            buildJsonObject { put("content", contenu) }.toString(),
            ReponseNouvelleVersion.serializer()
    )

    /** Version publiée de la base partagée ; null : aucune. */
    suspend fun versionCatalogue(): VersionCatalogue? =
            nullSiAbsente { appel(HttpMethod.Get, "/catalog/version", null, VersionCatalogue.serializer()) }

    /** Espaces du compte, avec son rôle dans chacun. */
    suspend fun espaces(): List<EspaceApi> =
            appel(HttpMethod.Get, "/workspaces", null, ReponseEspaces.serializer()).workspaces

    /** Nouvelle proposition (révision d'une fiche partagée ou fiche personnelle à partager). */
    suspend fun proposer(corps: JsonObject): PropositionApi =
            appel(HttpMethod.Post, "/catalog/proposals", corps.toString(), ReponseProposition.serializer()).proposal

    /** Propositions du compte, les plus récentes d'abord. */
    suspend fun mesPropositions(limite: Int = 100): List<PropositionApi> =
            appel(
                    HttpMethod.Get, "/catalog/proposals?mine=1&limit=$limite", null, ReponsePropositions.serializer()
            ).proposals

    /** « Dupliquer dans ma base » : la copie arrive ensuite par la réception. */
    suspend fun dupliquer(espace: String, table: String, rowId: String): ReponseDuplication = appel(
            HttpMethod.Post, cheminEspace(espace, "/catalog/duplicate"),
            buildJsonObject { put("table", table); put("rowId", rowId) }.toString(),
            ReponseDuplication.serializer()
    )

    override suspend fun appelJson(methode: String, chemin: String, corps: String?): String =
            texte(HttpMethod.parse(methode), chemin, corps)

    /** Connexions par le navigateur proposées par le serveur ; null s'il est plus ancien. */
    protected suspend fun fournisseurs(): ReponseFournisseurs? =
            nullSiAbsente { appel(HttpMethod.Get, "/auth/external/providers", null, ReponseFournisseurs.serializer()) }

    /** Corps de `POST /auth/login` ; [durable] : session gardée entre deux lancements. */
    protected fun corpsConnexion(email: String, motDePasse: String, codeTotp: String?, durable: Boolean): String =
            buildJsonObject {
        put("email", email.trim())
        put("password", motDePasse)
        if (!codeTotp.isNullOrBlank()) put("totp", codeTotp.trim())
        if (durable) put("remember", true)
    }.toString()

    /** Une requête, sans reprise : texte de la réponse 2xx, [ApiException] ou [ReseauException] sinon. */
    protected abstract suspend fun requete(methode: HttpMethod, chemin: String, corps: String?, csrf: Boolean): String

    /** Réponse brute de l'API, plafond de requêtes compris ([avecReprises]). */
    protected suspend fun texte(
            methode: HttpMethod, chemin: String, corps: String?, csrf: Boolean = methode != HttpMethod.Get
    ): String = avecReprises { requete(methode, chemin, corps, csrf) }

    /** Réponse de l'API lue par [lecteur]. */
    protected suspend fun <T> appel(
            methode: HttpMethod,
            chemin: String,
            corps: String?,
            lecteur: KSerializer<T>,
            csrf: Boolean = methode != HttpMethod.Get
    ): T = decoder(lecteur, texte(methode, chemin, corps, csrf))

    protected fun <T> decoder(lecteur: KSerializer<T>, texte: String): T = try {
        json.decodeFromString(lecteur, texte)
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        throw SyncException(translate("sync.erreur.reponse"), e)
    }

    /**
     * Plafond de requêtes atteint (429 `rate_limited`) : la requête, que le serveur n'a pas
     * traitée, repart après le délai qu'il annonce, [RegulateurDebit.REPRISES] fois au plus.
     */
    protected suspend fun <T> avecReprises(bloc: suspend () -> T): T {
        var reprises = 0
        while (true) {
            try {
                return bloc()
            } catch (e: ApiException) {
                if (!e.debitDepasse || reprises++ >= RegulateurDebit.REPRISES) throw e
                delay(RegulateurDebit.attenteApresRefus(e))
            }
        }
    }

    /** Null si la route ou la ressource manque (404 : serveur plus ancien, rien de publié). */
    protected suspend fun <T> nullSiAbsente(bloc: suspend () -> T): T? = try {
        bloc()
    } catch (e: ApiException) {
        if (e.status == 404) null else throw e
    }

    protected fun segment(valeur: String): String = valeur.encodeURLPathPart()

    /** Refus du serveur, d'après le statut et le corps [texte] de la réponse. */
    protected fun erreur(reponse: HttpResponse, texte: String): ApiException {
        val corps = try {
            json.decodeFromString(ErreurServeur.serializer(), texte)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            ErreurServeur() // corps vide ou page d'un serveur intermédiaire : le statut suffit
        }
        val statut = reponse.status.value
        return ApiException(
                statut, corps.error.ifBlank { "http_$statut" }, messageDuServeur(corps.error, corps.message, statut),
                reponse.headers["Retry-After"]?.trim()?.toIntOrNull(), texte
        )
    }

    @Serializable
    private data class ErreurServeur(val error: String = "", val message: String = "")

    companion object {
        /** Cookie de session posé par le serveur. */
        const val COOKIE = "__Host-vn_session"

        internal val json = Json { ignoreUnknownKeys = true; explicitNulls = true; encodeDefaults = false }
    }
}
