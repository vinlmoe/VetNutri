package fr.vetbrain.vetnutri_mp.Sync

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** État local de la synchronisation (ligne SYNC_STATE). */
data class EtatSyncLocal(
        val serverUrl: String? = null,
        val accountId: String? = null,
        val accountEmail: String? = null,
        val accountName: String? = null,
        val workspaceId: String? = null,
        val workspaceName: String? = null,
        val workspaceType: String? = null,
        val workspaceRole: String? = null,
        val trackingEnabled: Boolean = false,
        val initialUploadDone: Boolean = false,
        val lastRevision: Long = 0,
        val catalogVersion: Int? = null,
        val catalogSha256: String? = null,
        val catalogForceReload: Boolean = false,
        val visibleFingerprint: String? = null,
        val lastSyncAt: Long? = null,
        val lastError: String? = null
)

/** Opérations d'une modification locale. */
object OperationSync {
    const val UPSERT = "upsert"
    const val DELETE = "delete"
}

/** Modification locale en attente (ligne SYNC_PENDING). */
data class ModificationLocale(
        val table: String,
        val cle: String,
        val op: String,
        val changedAt: Long,
        val blockedCode: String? = null,
        val blockedMessage: String? = null,
        val attempts: Int = 0
) {
    val suppression: Boolean get() = op == OperationSync.DELETE
    val ligne: CleLigne get() = CleLigne(table, cle)
}

/** Ce que l'appareil sait d'une ligne côté serveur (ligne SYNC_ROW_META). */
data class MetaLigne(
        val table: String,
        val cle: String,
        val portee: String,
        val rowVersion: Long? = null,
        val serverVersion: Int? = null,
        val deprecated: Boolean? = null,
        val remplacePar: String? = null,
        val serverRowJson: String? = null,
        /** Espace d'origine d'une ligne d'un ancien espace (portées `former_*`). */
        val workspaceId: String? = null
)

/** Ligne reçue qui n'a pas pu être appliquée, réessayée plus tard (ligne SYNC_INBOX). */
data class RecueEnInstance(
        val table: String,
        val cle: String,
        val changeJson: String,
        val revision: Long?,
        val erreur: String?
)

/** Version écartée d'une ligne (ligne SYNC_CONFLICTS), consultable par l'utilisateur. */
data class ConflitSync(
        val id: Long,
        val table: String,
        val cle: String,
        val type: String,
        val gardee: String,
        val ligneEcartee: String?,
        val suppressionEcartee: Boolean,
        val detail: String?,
        val createdAt: Long,
        /** Consulté, ou tranché par l'utilisateur. */
        val vu: Boolean,
        /** Colonnes modifiées des deux côtés : la version gardée est en place, l'autre dans [ligneEcartee]. */
        val champs: List<String> = emptyList(),
        /** Auteur et date de la version du serveur ; null : inconnus. */
        val auteur: String? = null,
        val dateAuteur: Long? = null,
        /** Clé de la seconde ration ([TypeConflit.RATION_DOUBLE]), qui garde la version de cet appareil. */
        val copie: String? = null
) {
    /** L'utilisateur doit choisir : ce conflit reste signalé tant qu'il n'a pas répondu. */
    val aDecider: Boolean get() = !vu && (champs.isNotEmpty() || copie != null)
}

/** Types de conflits enregistrés dans SYNC_CONFLICTS. */
object TypeConflit {
    /** Mêmes champs modifiés ici et sur le serveur : ceux du serveur sont gardés, l'utilisateur choisit. */
    const val MODIFICATION = "modification"
    /** Ration (ou recette) composée des deux côtés : les deux sont gardées, l'utilisateur choisit. */
    const val RATION_DOUBLE = "ration_double"
    /** Ligne supprimée d'un côté, modifiée de l'autre : la modification est gardée. */
    const val SUPPRESSION = "suppression"
    /** Ligne déjà présente sur le serveur à l'envoi initial : la version du serveur est gardée. */
    const val ENVOI_INITIAL = "envoi_initial"
    /** Fiche partagée ou de groupe modifiée localement : modification non envoyée. */
    const val LECTURE_SEULE = "lecture_seule"
    /** Fiche standard modifiée localement, convertie en fiche personnelle. */
    const val CONVERSION = "conversion"
    /** Fiche personnelle citée modifiée : nouvelle version créée sur le serveur. */
    const val NOUVELLE_VERSION = "nouvelle_version"
    /** Ligne locale qui a la même valeur unique qu'une ligne reçue : la version du serveur est gardée. */
    const val DOUBLON = "doublon"
}

/** Clé d'identité d'une ligne : tableau JSON des valeurs (même texte que `json_array` de SQLite). */
object CleSync {
    /** Clé formée des [valeurs] des colonnes de la clé, dans leur ordre. */
    fun texte(valeurs: List<Any?>): String = JsonArray(valeurs.map { v ->
        when (v) {
            null -> JsonNull
            is Long -> JsonPrimitive(v)
            is Int -> JsonPrimitive(v.toLong())
            is Double -> JsonPrimitive(v)
            is Boolean -> JsonPrimitive(if (v) 1L else 0L)
            else -> JsonPrimitive(v.toString())
        }
    }).toString()

    /** Clé d'une ligne identifiée par une seule colonne (`uuid`, `id`). */
    fun simple(valeur: String): String = texte(listOf(valeur))

    /** Clé d'identité d'une ligne au format de l'API. */
    fun deLigne(def: TableSync, ligne: JsonObject): String = texte(def.cle.map { nom ->
        val p = ligne[nom] as? JsonPrimitive
        when {
            p == null || p is JsonNull -> null
            p.isString -> p.content
            else -> p.content.toLongOrNull() ?: p.content.toDoubleOrNull()?.toLong() ?: p.content
        }
    })

    /** Comme ci-dessus, pour une ligne de la table synchronisée [table]. */
    fun deLigne(table: String, ligne: JsonObject): String = deLigne(TablesSynchronisees.requise(table), ligne)

    /** Valeurs d'une clé, dans l'ordre des colonnes. */
    fun valeurs(cle: String): List<Any?> = (Json.parseToJsonElement(cle) as JsonArray).map { e ->
        val p = e as? JsonPrimitive ?: return@map null
        when {
            p is JsonNull -> null
            p.isString -> p.content
            else -> p.content.toLongOrNull() ?: p.content.toDoubleOrNull()
        }
    }
}

/**
 * Accès du moteur à la base locale. Implémentation Room : `DataBase/RoomSyncLocalStore`.
 * Les lignes sont échangées au format de l'API (objet JSON, colonnes Room).
 */
interface SyncLocalStore {
    suspend fun lireEtat(): EtatSyncLocal
    suspend fun modifierEtat(transformation: (EtatSyncLocal) -> EtatSyncLocal): EtatSyncLocal

    /** Modifications en attente (non bloquées sauf [inclureBloquees]). */
    suspend fun attente(inclureBloquees: Boolean = false): List<ModificationLocale>

    /** Nombre de modifications à envoyer, puis nombre de modifications refusées. */
    suspend fun compterAttente(): Pair<Int, Int>

    /** Met de côté une modification refusée par le serveur, si elle n'a pas changé depuis sa lecture ; false sinon. */
    suspend fun bloquer(modification: ModificationLocale, code: String, message: String): Boolean

    /** Remet les modifications refusées dans la file. Retourne leur nombre. */
    suspend fun debloquerTout(): Int

    /** Retire une modification envoyée si elle n'a pas changé depuis sa lecture. */
    suspend fun retirerAttenteSiInchangee(modification: ModificationLocale): Boolean

    /** Retire les modifications en attente des fiches partagées ou de groupe (lecture seule). */
    suspend fun nettoyerAttentePartagee(): Int

    /**
     * Marque toutes les lignes non partagées et non de groupe comme à envoyer (envoi initial), sauf
     * celles d'un ancien espace (et leurs lignes rattachées).
     */
    suspend fun marquerToutEnAttente(): Int

    /**
     * Modifications en attente de lignes qui n'existent plus localement : retirées (jamais
     * envoyées) ou changées en suppression (connues du serveur). Retourne le nombre traité.
     */
    suspend fun nettoyerAttenteOrpheline(): Int

    /** Nouvelle association à [espace] : les lignes de cet ancien espace redeviennent les siennes. */
    suspend fun reprendreAncienEspace(espace: String): Int

    /** Lignes d'anciens espaces gardées sur l'appareil (plus synchronisées). */
    suspend fun compterDonneesAnciensEspaces(): Int

    /** Retire de l'appareil les lignes des anciens espaces (sauf celles encore citées). */
    suspend fun supprimerDonneesAnciensEspaces(): Int

    /** Lignes du lot qui part vers le serveur (null : suppression) ; remplace le lot précédent (SYNC_SENT). */
    suspend fun noterEnvoi(lignes: Map<CleLigne, JsonObject?>)

    /** Réponse reçue, ou réception complète depuis : plus aucun envoi en suspens. */
    suspend fun oublierEnvoi()

    /** Lignes reçues en attente d'application (SYNC_INBOX). */
    suspend fun compterRecuesEnInstance(): Int

    suspend fun lireLigne(table: String, cle: String): JsonObject?
    suspend fun meta(table: String, cle: String): MetaLigne?

    /** Métas des lignes de [table] de cette [portee]. */
    suspend fun metas(portee: String, table: String): List<MetaLigne>
    suspend fun conflits(): List<ConflitSync>

    /** Conflit tranché par l'utilisateur. */
    suspend fun marquerConflitTraite(id: Long)

    /** Nombre de lignes de [table] (table synchronisée), pour l'aperçu de l'envoi initial. */
    suspend fun compterLignes(table: String): Int

    /** Conflits d'information consultés ; ceux à trancher ([ConflitSync.aDecider]) restent signalés. */
    suspend fun marquerConflitsVus()

    /** Fiche [table]/[uuid] citée par une ligne d'espace (ration, recette, consultation). */
    suspend fun estCitee(table: String, uuid: String): Boolean

    /** Lignes de [table] dont [colonne] = [valeur] (lignes enfants d'une fiche). */
    suspend fun lireEnfants(table: String, colonne: String, valeur: String): List<JsonObject>

    /**
     * Applique des changements dans une transaction, triggers de suivi suspendus (sauf écritures
     * notées explicitement par [EcritureLocale.marquerAttente]).
     */
    suspend fun <R> appliquer(bloc: suspend EcritureLocale.() -> R): R

    /** Écritures demandées par l'utilisateur, dans une transaction : suivies et envoyées comme les siennes. */
    suspend fun <R> modifier(bloc: suspend EcritureLocale.() -> R): R

    /** Émet à chaque changement de SYNC_PENDING (modification locale notée par les triggers). */
    fun changementsAttente(): Flow<Unit>

    /**
     * Quitte l'espace (dissociation, changement d'espace) : file d'attente et lignes reçues en
     * instance effacées, état remis à zéro ; les lignes de l'espace et ses fiches de groupe gardent
     * une méta `former_*` avec l'identifiant de l'espace (jamais envoyées vers un autre espace).
     */
    suspend fun reinitialiser(garderServeur: Boolean)
}

/** Lignes montrées dans un conflit ([ResolutionConflits]). */
interface LignesLisibles {
    suspend fun lire(table: String, cle: String): JsonObject?
    suspend fun lireEnfants(table: String, colonne: String, valeur: String): List<JsonObject>
}

/** Lignes que le choix d'une version dans un conflit modifie ([ResolutionConflits]). */
interface LignesModifiables : LignesLisibles {

    /** Insère ou met à jour la ligne (par sa clé) ; retourne sa clé. */
    suspend fun ecrire(table: String, ligne: JsonObject): String

    /** Supprime la ligne (cascade des clés étrangères comprise) ; false si absente. */
    suspend fun supprimer(table: String, cle: String): Boolean
}

/** Écritures possibles pendant [SyncLocalStore.appliquer]. */
interface EcritureLocale : LignesModifiables {
    /**
     * Auteur, date et version du changement reçu que les écritures suivantes appliquent (null :
     * inconnus). Une fiche ouverte pendant la réception en a besoin à son enregistrement.
     */
    fun provenance(auteur: String?, date: Long?, version: Long?)

    /** Supprime les lignes de [table] dont [colonne] = [valeur]. */
    suspend fun supprimerOu(table: String, colonne: String, valeur: String): Int

    /**
     * Remplace [ancienne] par [nouvelle] dans [colonne] de [table] ([dansTexte] : occurrence dans
     * un texte JSON). Retourne les clés modifiées.
     */
    suspend fun remplacerReference(
            table: String,
            colonne: String,
            ancienne: String,
            nouvelle: String,
            dansTexte: Boolean = false
    ): List<String>

    suspend fun ecrireMeta(meta: MetaLigne)
    suspend fun supprimerMeta(table: String, cle: String)
    suspend fun meta(table: String, cle: String): MetaLigne?
    suspend fun marquerAttente(table: String, cle: String, op: String, changedAt: Long)
    suspend fun retirerAttente(table: String, cle: String)
    suspend fun attente(table: String, cle: String): ModificationLocale?

    /** Suppressions en attente (même refusées), dans l'ordre topologique (parents d'abord). */
    suspend fun suppressionsEnAttente(): List<ModificationLocale>

    /**
     * Vrai si [ligne] ([supprimee] : sa suppression) est ce que cet appareil a envoyé sans recevoir
     * de réponse : elle vient d'ici.
     */
    suspend fun envoyeeSansReponse(table: String, cle: String, ligne: JsonObject, supprimee: Boolean): Boolean

    suspend fun noterConflit(
            table: String,
            cle: String,
            type: String,
            gardee: String,
            ligneEcartee: JsonObject?,
            suppressionEcartee: Boolean,
            detail: String?,
            champs: List<String> = emptyList(),
            auteur: String? = null,
            dateAuteur: Long? = null,
            copie: String? = null
    )

    /**
     * Exécute [bloc] dans un point de reprise : s'il échoue, ses écritures sont annulées (le reste
     * de la transaction continue) et l'exception est relancée.
     */
    suspend fun <R> essayer(bloc: suspend EcritureLocale.() -> R): R

    /** Clés des lignes locales de [table] (autres que [ligne]) qui ont la même valeur d'un index unique. */
    suspend fun doublons(table: String, ligne: JsonObject): List<String>

    /** Fiche [table]/[uuid] citée par une ligne locale. */
    suspend fun estCitee(table: String, uuid: String): Boolean

    suspend fun mettreEnInstance(table: String, cle: String, changeJson: String, revision: Long?, erreur: String?)
    suspend fun retirerInstance(table: String, cle: String)
    suspend fun enInstance(): List<RecueEnInstance>
}
