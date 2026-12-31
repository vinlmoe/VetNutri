package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Compte.EtatConditions
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/*
 * Modèles de l'API (server/README.md), communs aux applications installées et à la version web, et
 * erreurs de la synchronisation. Les noms des propriétés sont ceux des champs JSON.
 */

/** Compte de l'utilisateur connecté. */
@Serializable
data class CompteApi(
        val id: String,
        val email: String,
        val displayName: String? = null,
        val status: String? = null,
        val role: String? = null,
        val totpEnabled: Boolean = false
)

/** Espace (personnel, cabinet, école) et rôle du compte dans cet espace. */
@Serializable
data class EspaceApi(
        val id: String,
        val type: String,
        val name: String,
        val role: String? = null,
        /** Clinique ou école fermée par un responsable : tout est effacé à cette date. */
        val closingAt: String? = null,
        /** Double authentification exigée des membres à partir de cette date ; null : non. */
        val totpRequiredFrom: String? = null
)

/** Compte de la session en cours, ses espaces et le jeton CSRF exigé par toute écriture. */
@Serializable
data class ProfilApi(
        val user: CompteApi,
        val status: String? = null,
        val role: String? = null,
        val workspaces: List<EspaceApi> = emptyList(),
        val csrfToken: String,
        /** Conditions d'utilisation acceptées par le compte (serveur 3.4.0 et suivants). */
        val terms: EtatConditions? = null
)

/** Colonnes serveur d'une fiche versionnée : version, dépréciée, identifiant de la fiche qui la remplace. */
@Serializable
data class InfosServeur(val version: Int? = null, val deprecated: Boolean? = null, val remplacePar: String? = null)

/** Ligne reçue (réception, conflit, fiches de groupe). */
@Serializable
data class ChangementRecu(
        val table: String,
        val row: JsonObject,
        val deleted: Boolean = false,
        val rowVersion: Long? = null,
        val revision: Long? = null,
        val updatedAt: String? = null,
        val server: InfosServeur? = null,
        val movedToShared: Int? = null,
        val access: String? = null,
        /** Compte qui a écrit la ligne en dernier ; null : inconnu (serveur ancien, compte supprimé). */
        val updatedBy: String? = null,
        /** Nom de ce compte (absent de la ligne du serveur : posé à la réception, voir [signer]). */
        val auteur: String? = null
) {
    /** La ligne avec le nom de son auteur, d'après les noms joints à la réponse. */
    fun signer(auteurs: Map<String, String>): ChangementRecu = auteurs[updatedBy]?.let { copy(auteur = it) } ?: this
}

/** Page de réception : lignes changées depuis la révision demandée ; [nextSince] : départ de la page suivante. */
@Serializable
data class ReponseReception(
        val revision: Long,
        val changes: List<ChangementRecu> = emptyList(),
        val hasMore: Boolean = false,
        val nextSince: Long,
        /** Noms des comptes cités par [ChangementRecu.updatedBy]. */
        val authors: Map<String, String> = emptyMap()
)

/** Modification envoyée : [baseRowVersion] null pour une création (toujours écrit, même null). */
@Serializable
data class ChangementEnvoye(
        val table: String,
        val row: JsonObject,
        val baseRowVersion: Long?,
        val deleted: Boolean = false
)

/** Refus d'une ligne envoyée. */
@Serializable
data class ErreurApi(val code: String = "", val message: String = "")

/** Sort de la ligne [index] de l'envoi ; [serverRow] : version du serveur en cas de conflit. */
@Serializable
data class ResultatEnvoi(
        val index: Int,
        val status: String,
        val rowVersion: Long? = null,
        val unchanged: Boolean = false,
        val deleted: Boolean = false,
        val error: ErreurApi? = null,
        val serverRow: ChangementRecu? = null
)

/** Réponse à un envoi : révision atteinte et sort de chaque ligne. */
@Serializable
data class ReponseEnvoi(
        val revision: Long,
        val results: List<ResultatEnvoi> = emptyList(),
        /** Noms des auteurs des lignes du serveur en conflit. */
        val authors: Map<String, String> = emptyMap()
)

/** Version publiée de la base partagée ; [sha256] : empreinte de son instantané. */
@Serializable
data class VersionCatalogue(val version: Int, val publishedAt: String? = null, val sha256: String)

/**
 * « Quoi de neuf ? » (`GET …/sync/state`) : une seule petite réponse, à comparer avec ce que l'appareil
 * a déjà, pour ne demander ensuite que ce qui a changé.
 */
@Serializable
data class EtatServeur(
        /** Dernière révision de l'espace. */
        val revision: Long,
        /** Base partagée publiée ; null : aucune. */
        val catalog: VersionCatalogue? = null,
        /** Empreinte des fiches de groupe ([ReponseVisible.fingerprint]). */
        val groups: String,
        /** Un autre poste a travaillé dans l'espace il y a moins d'un quart d'heure. */
        val othersActive: Boolean = false
)

/** Fiche d'un groupe que l'espace peut lire. */
@Serializable
data class FicheVisible(
        val table: String,
        val rowId: String,
        val ownerWorkspaceId: String? = null,
        val access: String? = null,
        val listed: Boolean = false
)

/** Fiches de groupe visibles ; [unchanged] : rien de neuf depuis l'empreinte présentée. */
@Serializable
data class ReponseVisible(
        val unchanged: Boolean = false,
        val fingerprint: String,
        val fiches: List<FicheVisible> = emptyList(),
        val changes: List<ChangementRecu> = emptyList()
)

/** Fiche [id] créée par le serveur à la place de [replaces]. */
@Serializable
data class ReponseNouvelleVersion(
        val id: String,
        val replaces: String? = null,
        val version: Int? = null,
        val revision: Long? = null
)

/** Proposition pour la base partagée (`GET /catalog/proposals?mine=1`), sans le contenu. */
@Serializable
data class PropositionApi(
        val id: String,
        val kind: String,
        val status: String,
        val workspaceId: String? = null,
        val targetTable: String,
        val targetId: String? = null,
        val resultId: String? = null,
        val label: String? = null,
        val justification: String? = null,
        val source: String? = null,
        val response: String? = null,
        val decidedAt: String? = null,
        val catalogVersion: Int? = null,
        val published: Boolean = false,
        val createdAt: String? = null,
        val updatedAt: String? = null,
        val rowVersion: Long = 0
)

/** Copie personnelle d'une fiche partagée ou de groupe (`…/catalog/duplicate`). */
@Serializable
data class ReponseDuplication(
        val id: String,
        val table: String? = null,
        val source: String? = null,
        val revision: Long? = null
)

@Serializable
internal data class ReponseProposition(val proposal: PropositionApi)

@Serializable
internal data class ReponsePropositions(val proposals: List<PropositionApi> = emptyList())

@Serializable
internal data class ReponseEspaces(val workspaces: List<EspaceApi> = emptyList())

/** Corps de `POST …/sync`. */
@Serializable
internal data class CorpsEnvoi(
        val changes: List<ChangementEnvoye>,
        /**
         * Tout ou rien (version web) : une modification refusée annule tout le lot (les autres
         * reviennent `not_applied`). Faux (applications installées) : non transmis.
         */
        val atomic: Boolean = false,
        /**
         * Révision jusqu'où l'appareil a tout reçu : si l'espace a avancé depuis, le serveur n'écrit
         * rien (409 [ApiException.REVISION_PERIMEE]) et l'appareil reçoit avant de renvoyer. Null : non
         * transmis (un serveur ancien ignore ce champ).
         */
        val baseRevision: Long? = null
)

/** Erreur de synchronisation, message destiné à l'utilisateur. */
open class SyncException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Réponse d'erreur de l'API (`{"error", "message"}`). */
class ApiException(
        val status: Int,
        val code: String,
        message: String,
        val retryAfterSeconds: Int? = null,
        /** Corps JSON de la réponse d'erreur (champs propres à l'erreur : `registration_required`…). */
        val corps: String? = null
) : SyncException(message) {
    /** Session absente ou expirée : il faut se reconnecter. */
    val authentificationRequise: Boolean
        get() = status == 401 && code !in setOf("invalid_credentials", "totp_required", "invalid_totp")

    /**
     * Plafond du nombre de requêtes atteint (`rate_limited`) : la requête n'a rien fait, elle se
     * renvoie telle quelle après [retryAfterSeconds]. À ne pas confondre avec les autres 429
     * (trop d'essais de connexion ou d'inscription), qui ne se réessaient pas seuls.
     */
    val debitDepasse: Boolean
        get() = status == 429 && code == "rate_limited"

    /**
     * Application plus ancienne que le site (`app_update_required`) : version qu'il demande pour se
     * synchroniser. Rien n'a été fait ; null pour toute autre erreur.
     */
    val versionDemandee: String?
        get() = if (code != "app_update_required") null else runCatching {
            Json.parseToJsonElement(corps.orEmpty()).jsonObject["requiredVersion"]?.jsonPrimitive?.contentOrNull
        }.getOrNull().orEmpty()

    companion object {
        /** L'espace a avancé depuis la révision de base de l'envoi : rien n'est écrit. */
        const val REVISION_PERIMEE = "sync_stale_revision"

        /** Révision que le serveur ne connaît pas (restauré d'une sauvegarde) : tout est à relire. */
        const val REVISION_INCONNUE = "sync_reset_required"

        /** Fiche versionnée déjà citée : elle ne se modifie pas en place, il faut une nouvelle version. */
        const val FICHE_CITEE = "versioned_row_in_use"
    }
}

/** Serveur injoignable (pas de réseau, délai dépassé, adresse fausse). */
class ReseauException(message: String, cause: Throwable? = null) : SyncException(message, cause)

/** Adresse du serveur refusée. */
class AdresseServeurException(message: String) : SyncException(message)

/** Configuration commune du client HTTP de synchronisation (appelée par chaque plateforme). */
fun HttpClientConfig<*>.configurerClientSync() {
    // Cookie et X-CSRF-Token sont posés à la main : une redirection les enverrait ailleurs.
    followRedirects = false
    expectSuccess = false
    install(HttpTimeout) {
        connectTimeoutMillis = 15_000
        socketTimeoutMillis = 60_000
        requestTimeoutMillis = 120_000
    }
}
