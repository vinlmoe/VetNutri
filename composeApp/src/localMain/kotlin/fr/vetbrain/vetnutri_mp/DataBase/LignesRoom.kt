package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.PooledConnection
import androidx.sqlite.SQLITE_DATA_BLOB
import androidx.sqlite.SQLITE_DATA_FLOAT
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_NULL
import androidx.sqlite.SQLITE_DATA_TEXT
import androidx.sqlite.SQLiteStatement
import fr.vetbrain.vetnutri_mp.Sync.CleSync
import fr.vetbrain.vetnutri_mp.Sync.MetaLigne
import fr.vetbrain.vetnutri_mp.Sync.TableSync
import fr.vetbrain.vetnutri_mp.Sync.TablesSynchronisees
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Lignes des tables synchronisées lues en SQL générique (aucun DAO), au format de l'API. Les colonnes
 * et les index uniques de chaque table ne sont demandés à SQLite qu'une fois.
 */
internal class LignesRoom {

    /** Colonne d'une table : nom, affinité SQLite déclarée, rang dans la clé primaire. */
    data class Colonne(val nom: String, val type: String, val rangCle: Int) {
        val entiere: Boolean get() = type.uppercase().contains("INT")
        val reelle: Boolean get() = type.uppercase().let {
            it.contains("REAL") || it.contains("FLOA") || it.contains("DOUB")
        }
    }

    private val colonnesParTable = HashMap<String, List<Colonne>>()

    /** Colonnes de [table], dans l'ordre de la table. */
    suspend fun colonnes(connection: PooledConnection, table: String): List<Colonne> {
        colonnesParTable[table]?.let { return it }
        require(
                TablesSynchronisees.estSynchronisee(table) ||
                        table.startsWith(TablesSynchronisees.PREFIXE_TABLES_LOCALES)
        ) {
            "Table non synchronisée : $table"
        }
        val lues = connection.usePrepared("PRAGMA table_info(`$table`)") { stmt ->
            stmt.lignes { it.getLong(0) to Colonne(it.getText(1), it.getText(2), it.getLong(5).toInt()) }
                    .sortedBy { it.first }.map { it.second }
        }
        require(lues.isNotEmpty()) { "Table absente : $table" }
        colonnesParTable[table] = lues
        return lues
    }

    private val indexUniquesParTable = HashMap<String, List<List<String>>>()

    /** Index uniques de [table] autres que la clé primaire (colonnes de chacun). */
    suspend fun indexUniques(c: PooledConnection, table: String): List<List<String>> {
        indexUniquesParTable[table]?.let { return it }
        val noms = c.usePrepared("PRAGMA index_list(`$table`)") { s ->
            // Colonnes : seq, name, unique, origin, partial
            s.lignes { if (it.getLong(2) == 1L && it.getText(3) != "pk") it.getText(1) else null }.filterNotNull()
        }
        val index = noms.map { nom ->
            c.usePrepared("PRAGMA index_info(`$nom`)") { s ->
                s.lignes { it.getLong(0) to it.getText(2) }.sortedBy { it.first }.map { it.second }
            }
        }
        indexUniquesParTable[table] = index
        return index
    }

    /** Ligne de clé [cle], ou null. */
    suspend fun lire(c: PooledConnection, table: String, cle: String): JsonObject? {
        val def = TablesSynchronisees.requise(table)
        return lireRequete(c, table, " WHERE " + def.cle.joinToString(" AND ") { "`$it` = ?" }, CleSync.valeurs(cle))
                .firstOrNull()
    }

    /** Le nom d'une colonne est inséré dans le SQL : il doit être celui d'une colonne de la table. */
    suspend fun verifierColonne(c: PooledConnection, table: String, colonne: String) =
            require(colonnes(c, table).any { it.nom == colonne }) { "Colonne inconnue : $table.$colonne" }

    /** Lignes dont [colonne] = [valeur], dans l'ordre d'écriture. */
    suspend fun lireOu(c: PooledConnection, table: String, colonne: String, valeur: String): List<JsonObject> {
        verifierColonne(c, table, colonne)
        return lireRequete(c, table, " WHERE `$colonne` = ? ORDER BY rowid", listOf(valeur))
    }

    private suspend fun lireRequete(
            c: PooledConnection,
            table: String,
            suite: String,
            valeurs: List<Any?>
    ): List<JsonObject> {
        val def = TablesSynchronisees.requise(table)
        val cols = colonnes(c, table)
        return c.usePrepared("SELECT " + cols.joinToString(", ") { "`${it.nom}`" } + " FROM `$table`" + suite) { s ->
            s.lier(valeurs)
            s.lignes {
                JsonObject(cols.withIndex().associate { (i, col) ->
                    col.nom to if (col.nom in def.colonnesIgnorees) JsonNull else versJson(s, i, table, col.nom)
                })
            }
        }
    }

    /** Ce que l'appareil sait de la ligne côté serveur, ou null. */
    suspend fun meta(c: PooledConnection, table: String, cle: String): MetaLigne? =
            metas(c, "WHERE tableName = ? AND rowKey = ?", table, cle).firstOrNull()

    /** Métas qui remplissent la [condition] SQL. */
    suspend fun metas(c: PooledConnection, condition: String, vararg valeurs: Any?): List<MetaLigne> =
            c.usePrepared("$SELECT_META $condition") { s ->
                s.lier(valeurs.asList())
                s.lignes(::meta)
            }

    private fun meta(s: SQLiteStatement) = MetaLigne(
            table = s.getText(0), cle = s.getText(1), portee = s.getText(2),
            rowVersion = s.entier(3), serverVersion = s.entier(4)?.toInt(), deprecated = s.entier(5)?.let { it == 1L },
            remplacePar = s.texte(6), serverRowJson = s.texte(7), workspaceId = s.texte(8)
    )

    /** Vrai si une ligne locale cite la fiche [uuid] de [table]. */
    suspend fun estCitee(c: PooledConnection, table: String, uuid: String): Boolean {
        val requetes = CITATIONS[table].orEmpty()
        return requetes.any { sql ->
            c.usePrepared(sql) { s ->
                s.bindText(1, uuid)
                s.step()
            }
        }
    }

    companion object {
        private const val SELECT_META =
                "SELECT tableName, rowKey, scope, rowVersion, serverVersion, deprecated, remplacePar, " +
                "serverRowJson, workspaceId FROM SYNC_ROW_META"

        /** Recherche d'une ligne qui cite une fiche, par table de la fiche. */
        private val CITATIONS = mapOf(
                "FOOD" to listOf(
                        "SELECT 1 FROM ALIMENTS WHERE refAlimUnif = ? LIMIT 1",
                        "SELECT 1 FROM ALIMENTS_RECETTES WHERE refAlimUnif = ? LIMIT 1"
                ),
                "REFERENCE_EV" to listOf(
                        "SELECT 1 FROM CONSULTATIONS WHERE referenceGeneraleId = ? LIMIT 1",
                        "SELECT 1 FROM CONSULTATIONS WHERE instr(referencesMaladiesJson, ?) > 0 LIMIT 1",
                        "SELECT 1 FROM CONSULTATIONS WHERE instr(herdParamsJson, ?) > 0 LIMIT 1"
                ),
                "EQUATIONS" to listOf("SELECT 1 FROM REFERENCE_EV_EQUATIONS WHERE equationId = ? LIMIT 1"),
                "BIBLIO_REFS" to listOf(
                        "SELECT 1 FROM EQUATIONS WHERE bibRef = ? LIMIT 1",
                        "SELECT 1 FROM ALIMENT_BIBLIO_REFS WHERE biblioRefUuid = ? LIMIT 1",
                        "SELECT 1 FROM REFERENCE_EV_NUTRIENTS WHERE biblioRefId = ? LIMIT 1"
                ),
                "CUSTOM_NUTRIENTS" to listOf("SELECT 1 FROM NUTRIENT_VALUES WHERE nutrientLabel = ? LIMIT 1")
        )

        /** Clé d'identité d'une ligne de l'alias `T`, au format de SYNC_PENDING.rowKey. */
        fun cleSql(table: TableSync): String = "json_array(" + table.cle.joinToString(", ") { "T.`$it`" } + ")"

        private fun versJson(s: SQLiteStatement, i: Int, table: String, colonne: String): JsonElement =
                when (val type = s.getColumnType(i)) {
                    SQLITE_DATA_INTEGER -> JsonPrimitive(s.getLong(i))
                    SQLITE_DATA_FLOAT -> s.getDouble(i).let {
                        check(it.isFinite()) { "Valeur non finie : $table.$colonne" }
                        JsonPrimitive(it)
                    }
                    SQLITE_DATA_TEXT -> JsonPrimitive(s.getText(i))
                    SQLITE_DATA_NULL -> JsonNull
                    SQLITE_DATA_BLOB -> error("Colonne BLOB non prise en charge : $table.$colonne")
                    else -> error("Type SQLite inattendu ($type) : $table.$colonne")
                }

        /** Valeur de l'API vers la valeur SQLite, selon l'affinité de la colonne. */
        fun versLocal(valeur: JsonElement?, colonne: Colonne): Any? {
            if (valeur == null || valeur is JsonNull) return null
            val p = valeur as? JsonPrimitive ?: return valeur.toString()
            p.booleanOrNull?.takeIf { !p.isString }?.let { return if (it) 1L else 0L }
            if (p.isString) return p.content
            return when {
                colonne.entiere -> p.content.toLongOrNull() ?: p.content.toDoubleOrNull()?.toLong()
                colonne.reelle -> p.content.toDoubleOrNull()
                else -> p.content
            }
        }
    }
}
