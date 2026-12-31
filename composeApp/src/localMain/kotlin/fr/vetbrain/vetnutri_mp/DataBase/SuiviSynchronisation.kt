package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import fr.vetbrain.vetnutri_mp.Sync.TableSync
import fr.vetbrain.vetnutri_mp.Sync.TablesSynchronisees

/**
 * Suivi local des modifications pour la synchronisation, sans toucher aux DAO : des triggers
 * SQLite AFTER INSERT / UPDATE / DELETE sur chaque table synchronisée notent la clé de la ligne
 * modifiée dans SYNC_PENDING (une ligne par clé : la dernière opération l'emporte).
 *
 * Ils ne font rien quand aucun espace n'est choisi (`SYNC_STATE.trackingEnabled = 0` : sans compte,
 * rien ne s'accumule ; l'envoi initial marque tout) ni pendant l'application des changements reçus
 * du serveur (`SYNC_STATE.applyingRemote = 1`, levé et baissé dans la même transaction).
 *
 * Les suppressions en cascade des clés étrangères déclenchent les triggers des lignes enfants.
 * Dans le corps d'un trigger, la clause ON CONFLICT de l'instruction qui l'a déclenché remplace
 * celle du trigger (un `INSERT OR ABORT` de Room ferait échouer un `INSERT OR REPLACE` interne) :
 * la ligne en attente est donc supprimée puis insérée, sans conflit possible.
 *
 * Créés par la migration 43→44 et à la création d'une base neuve ([callback], qui les vérifie aussi à
 * chaque ouverture : `IF NOT EXISTS`).
 */
object SuiviSynchronisation {

    /** Callback Room : tables locales et triggers à la création, triggers vérifiés à l'ouverture. */
    val callback: RoomDatabase.Callback = object : RoomDatabase.Callback() {
        override fun onCreate(connection: SQLiteConnection) {
            creerTablesLocales(connection)
            creerTriggers(connection)
        }

        override fun onOpen(connection: SQLiteConnection) {
            creerTriggers(connection)
        }
    }

    /** Condition commune des triggers : suivi actif et aucun changement reçu en cours d'application. */
    private const val CONDITION =
            "(SELECT trackingEnabled = 1 AND applyingRemote = 0 FROM SYNC_STATE WHERE id = 1)"

    /** Début de l'ajout d'une ligne dans la file ; suivent les valeurs. */
    internal const val INSERT_ATTENTE =
            "INSERT INTO SYNC_PENDING (tableName, rowKey, op, changedAt, blockedCode, blockedMessage, attempts)"

    /** Horodatage en millisecondes (UTC). */
    private const val MAINTENANT = "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)"

    /** Colonnes de SYNC_CONFLICTS du schéma 44. */
    private const val COLONNES_CONFLITS_44 =
            "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`tableName` TEXT NOT NULL, `rowKey` TEXT NOT NULL, `kind` TEXT NOT NULL, `kept` TEXT NOT NULL, " +
                    "`discardedRowJson` TEXT, `discardedDeleted` INTEGER NOT NULL, `detail` TEXT, " +
                    "`createdAt` INTEGER NOT NULL, `seen` INTEGER NOT NULL"

    /** Colonnes ajoutées par le schéma 45 : choix de l'utilisateur, auteur de l'autre version. */
    private val COLONNES_CONFLITS_45 =
            listOf("fields" to "TEXT", "author" to "TEXT", "authoredAt" to "INTEGER", "otherRowKey" to "TEXT")

    /** Table des envois sans réponse, ajoutée par le schéma 45. */
    private const val SQL_ENVOIS =
            "CREATE TABLE IF NOT EXISTS `SYNC_SENT` (`tableName` TEXT NOT NULL, `rowKey` TEXT NOT NULL, " +
                    "`rowJson` TEXT, PRIMARY KEY(`tableName`, `rowKey`))"

    /**
     * Tables locales, exactement comme Room les crée (schéma exporté courant) : la migration doit
     * produire le schéma que Room valide à l'ouverture.
     */
    val SQL_TABLES_LOCALES: List<String> = listOf(
            "CREATE TABLE IF NOT EXISTS `SYNC_STATE` (`id` INTEGER NOT NULL, `serverUrl` TEXT, `accountId` TEXT, " +
                    "`accountEmail` TEXT, `accountName` TEXT, `workspaceId` TEXT, `workspaceName` TEXT, " +
                    "`workspaceType` TEXT, `workspaceRole` TEXT, `trackingEnabled` INTEGER NOT NULL, " +
                    "`applyingRemote` INTEGER NOT NULL, `initialUploadDone` INTEGER NOT NULL, " +
                    "`lastRevision` INTEGER NOT NULL, `catalogVersion` INTEGER, `catalogSha256` TEXT, " +
                    "`catalogForceReload` INTEGER NOT NULL, `visibleFingerprint` TEXT, `lastSyncAt` INTEGER, " +
                    "`lastError` TEXT, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `SYNC_PENDING` (`tableName` TEXT NOT NULL, `rowKey` TEXT NOT NULL, " +
                    "`op` TEXT NOT NULL, `changedAt` INTEGER NOT NULL, `blockedCode` TEXT, `blockedMessage` TEXT, " +
                    "`attempts` INTEGER NOT NULL, PRIMARY KEY(`tableName`, `rowKey`))",
            "CREATE TABLE IF NOT EXISTS `SYNC_ROW_META` (`tableName` TEXT NOT NULL, `rowKey` TEXT NOT NULL, " +
                    "`scope` TEXT NOT NULL, `rowVersion` INTEGER, `serverVersion` INTEGER, `deprecated` INTEGER, " +
                    "`remplacePar` TEXT, `serverRowJson` TEXT, `workspaceId` TEXT, PRIMARY KEY(`tableName`, `rowKey`))",
            "CREATE INDEX IF NOT EXISTS `index_SYNC_ROW_META_scope_tableName` " +
                    "ON `SYNC_ROW_META` (`scope`, `tableName`)",
            "CREATE TABLE IF NOT EXISTS `SYNC_CONFLICTS` ($COLONNES_CONFLITS_44, " +
                    COLONNES_CONFLITS_45.joinToString(", ") { (nom, type) -> "`$nom` $type" } + ")",
            "CREATE INDEX IF NOT EXISTS `index_SYNC_CONFLICTS_tableName_rowKey` " +
                    "ON `SYNC_CONFLICTS` (`tableName`, `rowKey`)",
            "CREATE TABLE IF NOT EXISTS `SYNC_INBOX` (`tableName` TEXT NOT NULL, `rowKey` TEXT NOT NULL, " +
                    "`changeJson` TEXT NOT NULL, `revision` INTEGER, `error` TEXT, `attempts` INTEGER NOT NULL, " +
                    "`receivedAt` INTEGER NOT NULL, PRIMARY KEY(`tableName`, `rowKey`))",
            SQL_ENVOIS
    )

    /** Ligne unique de SYNC_STATE : suivi inactif (aucun compte). */
    const val SQL_ETAT_INITIAL =
            "INSERT OR IGNORE INTO SYNC_STATE (id, trackingEnabled, applyingRemote, initialUploadDone, " +
                    "lastRevision, catalogForceReload) VALUES (1, 0, 0, 0, 0, 0)"

    /** Crée les tables SYNC_* et la ligne unique de SYNC_STATE. */
    fun creerTablesLocales(connection: SQLiteConnection) {
        SQL_TABLES_LOCALES.forEach { connection.execSQL(it) }
        connection.execSQL(SQL_ETAT_INITIAL)
    }

    /** Migration 43→44 : SYNC_CONFLICTS telle qu'elle était au schéma 44, puis les autres tables. */
    fun creerTablesLocales44(connection: SQLiteConnection) {
        connection.execSQL("CREATE TABLE IF NOT EXISTS `SYNC_CONFLICTS` ($COLONNES_CONFLITS_44)")
        creerTablesLocales(connection)
    }

    /** Migration 44→45 : colonnes de SYNC_CONFLICTS pour le choix de l'utilisateur, envois sans réponse. */
    fun migrer44Vers45(connection: SQLiteConnection) {
        COLONNES_CONFLITS_45.forEach { (nom, type) ->
            connection.execSQL("ALTER TABLE `SYNC_CONFLICTS` ADD COLUMN `$nom` $type")
        }
        connection.execSQL(SQL_ENVOIS)
    }

    /** Crée les triggers de suivi absents. */
    fun creerTriggers(connection: SQLiteConnection) {
        sqlTriggers().forEach { connection.execSQL(it) }
    }

    /** Noms des triggers de suivi (trois par table synchronisée). */
    fun nomsTriggers(): List<String> =
            TablesSynchronisees.tables.flatMap { t -> listOf("ai", "au", "ad").map { "sync_${t.nom}_$it" } }

    /** Instructions de création des triggers de toutes les tables synchronisées. */
    fun sqlTriggers(): List<String> = TablesSynchronisees.tables.flatMap { sqlTriggers(it) }

    private fun cleJson(table: TableSync, ligne: String): String =
            "json_array(" + table.cle.joinToString(", ") { "$ligne.`$it`" } + ")"

    private fun noter(table: TableSync, cle: String, op: String): String =
            "DELETE FROM SYNC_PENDING WHERE tableName = '${table.nom}' AND rowKey = $cle; " +
                    "$INSERT_ATTENTE VALUES ('${table.nom}', $cle, '$op', $MAINTENANT, NULL, NULL, 0);"

    private fun sqlTriggers(table: TableSync): List<String> {
        val nom = table.nom
        val nouvelle = cleJson(table, "NEW")
        val ancienne = cleJson(table, "OLD")
        return listOf(
                "CREATE TRIGGER IF NOT EXISTS `sync_${nom}_ai` AFTER INSERT ON `$nom` WHEN $CONDITION BEGIN " +
                        noter(table, nouvelle, "upsert") + " END",
                // Clé modifiée (rare) : l'ancienne clé est supprimée côté serveur.
                "CREATE TRIGGER IF NOT EXISTS `sync_${nom}_au` AFTER UPDATE ON `$nom` WHEN $CONDITION BEGIN " +
                        "DELETE FROM SYNC_PENDING WHERE tableName = '$nom' AND rowKey = $ancienne " +
                        "AND $ancienne <> $nouvelle; " +
                        "$INSERT_ATTENTE SELECT '$nom', $ancienne, 'delete', $MAINTENANT, NULL, NULL, 0 " +
                        "WHERE $ancienne <> $nouvelle; " +
                        noter(table, nouvelle, "upsert") + " END",
                "CREATE TRIGGER IF NOT EXISTS `sync_${nom}_ad` AFTER DELETE ON `$nom` WHEN $CONDITION BEGIN " +
                        noter(table, ancienne, "delete") + " END"
        )
    }
}
