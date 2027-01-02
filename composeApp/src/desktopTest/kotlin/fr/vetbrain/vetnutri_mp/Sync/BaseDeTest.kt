package fr.vetbrain.vetnutri_mp.Sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.room.useReaderConnection
import androidx.room.useWriterConnection
import androidx.sqlite.SQLITE_DATA_FLOAT
import androidx.sqlite.SQLITE_DATA_INTEGER
import androidx.sqlite.SQLITE_DATA_NULL
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.DataBase.RoomSyncLocalStore
import fr.vetbrain.vetnutri_mp.DataBase.SuiviSynchronisation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Base Room en mémoire avec le suivi de synchronisation, et accès SQL bruts pour les tests
 * (insertions avec valeurs par défaut des colonnes NOT NULL : les triggers voient des écritures
 * ordinaires, comme celles des DAO).
 */
class BaseDeTest : AutoCloseable {
    val db: AppDatabase = Room.inMemoryDatabaseBuilder<AppDatabase>()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .addCallback(SuiviSynchronisation.callback)
        .build()
    val store = RoomSyncLocalStore(db)

    private val portees = mutableListOf<CoroutineScope>()

    /** ViewModel créé hors composition : rien d'autre que [close] n'arrête ses lectures à la fin de l'essai. */
    fun <T : ViewModel> suivre(viewModel: T): T = viewModel.also { portees += it.viewModelScope }

    /**
     * Annule les tâches des ViewModels suivis, attend leur fin, puis ferme la base. Fermer pendant qu'une requête est
     * encore préparée fait planter SQLite (SIGSEGV ou SIGABRT), et avec lui toute la JVM des tests.
     */
    override fun close() = runBlocking {
        withTimeout(20_000) { portees.forEach { it.coroutineContext.job.cancelAndJoin() } }
        db.fermer()
    }

    /** [close], une fois les tâches de [scope] annulées et finies. */
    fun fermerApres(scope: CoroutineScope) {
        portees += scope
        close()
    }

    /** Insère une ligne : les colonnes NOT NULL absentes de [valeurs] prennent 0 ou un texte vide. */
    suspend fun inserer(table: String, vararg valeurs: Pair<String, Any?>) {
        val donnees = LinkedHashMap<String, Any?>()
        for (colonne in lignes("PRAGMA table_info(`$table`)")) {
            val nom = colonne["name"] as String
            // Clé que SQLite numérote lui-même.
            if (colonne["notnull"] == 0L || nom == "id" && table == "ESPECES_ALIMENTS") continue
            val type = colonne["type"] as String
            donnees[nom] = if ("INT" in type || "REAL" in type) 0L else ""
        }
        donnees += valeurs
        val colonnes = donnees.keys.joinToString { "`$it`" }
        val reperes = donnees.keys.joinToString { "?" }
        executer("INSERT INTO `$table` ($colonnes) VALUES ($reperes)", donnees.values.toList())
    }

    suspend fun executer(sql: String, valeurs: List<Any?> = emptyList()) {
        db.useWriterConnection { t ->
            t.usePrepared(sql) { s ->
                s.lier(valeurs)
                s.step()
            }
        }
    }

    suspend fun lignes(sql: String, vararg valeurs: Any?): List<Map<String, Any?>> = db.useReaderConnection { c ->
        c.usePrepared(sql) { s ->
            s.lier(valeurs.asList())
            buildList {
                while (s.step()) add((0 until s.getColumnCount()).associate { i -> s.getColumnName(i) to s.valeur(i) })
            }
        }
    }

    private fun SQLiteStatement.lier(valeurs: List<Any?>) = valeurs.forEachIndexed { i, v ->
        when (v) {
            null -> bindNull(i + 1)
            is Long -> bindLong(i + 1, v)
            is Int -> bindLong(i + 1, v.toLong())
            is Double -> bindDouble(i + 1, v)
            is Boolean -> bindLong(i + 1, if (v) 1 else 0)
            else -> bindText(i + 1, v.toString())
        }
    }

    private fun SQLiteStatement.valeur(colonne: Int): Any? = when (getColumnType(colonne)) {
        SQLITE_DATA_NULL -> null
        SQLITE_DATA_INTEGER -> getLong(colonne)
        SQLITE_DATA_FLOAT -> getDouble(colonne)
        else -> getText(colonne)
    }

    /** Première colonne de la première ligne ; null sans ligne. */
    suspend fun valeur(sql: String, vararg valeurs: Any?): Any? =
        lignes(sql, *valeurs).firstOrNull()?.values?.firstOrNull()

    /** Modifications en attente d'envoi : « TABLE opération » et clé de la ligne. */
    suspend fun attente(): List<Pair<String, String>> =
        lignes("SELECT tableName, rowKey, op FROM SYNC_PENDING ORDER BY tableName, rowKey")
            .map { "${it["tableName"]} ${it["op"]}" to it["rowKey"] as String }

    suspend fun activerSuivi() = executer("UPDATE SYNC_STATE SET trackingEnabled = 1 WHERE id = 1")

    /** Teneur en calcium enregistrée pour [aliment]. */
    suspend fun calcium(aliment: String): Any? =
        valeur("SELECT value FROM NUTRIENT_VALUES WHERE refAliment = ? AND nutrientLabel = 'Calcium'", aliment)

    suspend fun aliment(uuid: String, nom: String, calcium: Double = 1.0, date: String = "2026-01-01") {
        inserer("FOOD", "uuid" to uuid, "nameDef" to nom, "name" to nom, "version" to 1L, "lastUpdateDate" to date)
        inserer("NUTRIENT_VALUES", "refAliment" to uuid, "nutrientLabel" to "Calcium", "value" to calcium)
        inserer("NUTRIENT_VALUES", "refAliment" to uuid, "nutrientLabel" to "Énergie", "value" to 350.0)
    }

    suspend fun animalAvecRation(animal: String, consultation: String, ration: String, aliment: String) {
        inserer("ANIMALS", "uuid" to animal, "nom" to "Rex")
        inserer(
            "CONSULTATIONS",
            "uuid" to consultation, "idAnim" to animal, "weight" to 12.5, "referenceGeneraleId" to "ref-1"
        )
        inserer("SUPPLEMENTAL_VARIABLES", "idConsult" to consultation, "variableKind" to 3L, "value" to 1.5)
        inserer("RATIONS", "uuid" to ration, "idConsult" to consultation, "name" to "Ration A")
        ligneDeRation("$ration-l1", ration, aliment, 100.0)
    }

    suspend fun ligneDeRation(ligne: String, ration: String, aliment: String, quantite: Double) =
        inserer("ALIMENTS", "uuid" to ligne, "refAlimUnif" to aliment, "refRation" to ration, "quantity" to quantite)
}
