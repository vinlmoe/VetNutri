package fr.vetbrain.vetnutri_mp.Sync

import androidx.room.Room
import androidx.room.useReaderConnection
import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.DataBase.DATABASE_SCHEMA_VERSION
import fr.vetbrain.vetnutri_mp.DataBase.RoomSyncLocalStore
import fr.vetbrain.vetnutri_mp.DataBase.SuiviSynchronisation
import fr.vetbrain.vetnutri_mp.DataBase.getRoomDatabase
import fr.vetbrain.vetnutri_mp.Utils.objets
import fr.vetbrain.vetnutri_mp.Utils.requis
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/**
 * Migrations 43 → 44 → 45 sur des bases construites exactement comme Room les avait créées (schémas
 * exportés 43.json et 44.json), avec des données : tables SYNC_* et triggers créés, conflits déjà
 * notés gardés, données intactes, schéma validé par Room ; les tables synchronisées sont identiques
 * dans les trois schémas.
 */
class MigrationsSynchronisationTest {

    private val dossier: File = Files.createTempDirectory("vetnutri-migration-44").toFile()
    private val chemin = File(dossier, "vetnutri.db").absolutePath

    @AfterTest
    fun nettoyer() {
        dossier.deleteRecursively()
    }

    /** Base au schéma [version] ; [completer] : lignes de plus (SQL). */
    private fun creerBase(version: Int, completer: List<String> = emptyList()) {
        val schema = SchemaRoom(version)
        Class.forName("org.sqlite.JDBC")
        DriverManager.getConnection("jdbc:sqlite:$chemin").use { c ->
            c.createStatement().use { s ->
                schema.tables.keys.flatMap { schema.creations(it) }.forEach { s.execute(it) }
                schema.initialisation.forEach { s.execute(it) }
                s.execute(insertion(schema, "ANIMALS", mapOf("uuid" to "'a1'", "nom" to "'Rex'")))
                s.execute(
                    insertion(schema, "CONSULTATIONS", mapOf("uuid" to "'c1'", "idAnim" to "'a1'", "weight" to "12.5"))
                )
                completer.forEach { s.execute(it) }
                s.execute("PRAGMA user_version = $version")
            }
        }
    }

    /** INSERT avec 0 ou '' pour chaque colonne NOT NULL du schéma, puis [valeurs] (SQL littéral). */
    private fun insertion(schema: SchemaRoom, table: String, valeurs: Map<String, String>): String {
        val obligatoires = schema.tables.getValue(table).objets("fields").filter { it.texte("notNull") == "true" }
            .associate { it.requis("columnName") to if (it.texte("affinity") == "TEXT") "''" else "0" }
        val ligne = obligatoires + valeurs
        return "INSERT INTO $table (${ligne.keys.joinToString()}) VALUES (${ligne.values.joinToString()})"
    }

    /** La base ouverte par Room, qui la migre. */
    private suspend fun ouvrir(essai: suspend (AppDatabase) -> Unit) {
        val db = getRoomDatabase(Room.databaseBuilder<AppDatabase>(name = chemin), chemin)
        try {
            essai(db)
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationAvecDonnees() = runTest {
        creerBase(43)
        assertEquals(45, DATABASE_SCHEMA_VERSION)
        ouvrir { db ->
            val attendus = mapOf(
                "PRAGMA user_version" to 45,
                "SELECT COUNT(*) FROM CONSULTATIONS WHERE idAnim = 'a1'" to 1,
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'sync_%'" to
                    SuiviSynchronisation.nomsTriggers().size,
                // SYNC_STATE, SYNC_PENDING, SYNC_ROW_META, SYNC_CONFLICTS, SYNC_INBOX, SYNC_SENT
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name LIKE 'SYNC_%'" to 6
            )
            db.useReaderConnection { c ->
                for ((sql, attendu) in attendus) {
                    val lu = c.usePrepared(sql) { it.step(); it.getLong(0) }
                    assertEquals(attendu.toLong(), lu, sql)
                }
            }
            val store = RoomSyncLocalStore(db)
            assertFalse(store.lireEtat().trackingEnabled)
            assertNotNull(db.animalDao().getAnimalById("a1"))
            // Sans compte : une modification par le DAO n'est pas notée.
            assertTrue(store.attente(inclureBloquees = true).isEmpty())
        }
    }

    /** Base v44 : compte associé, modification et conflit en attente repris tels quels. */
    @Test
    fun migration44Vers45GardeLesConflitsEtLaFile() = runTest {
        creerBase(
            44,
            listOf(
                """INSERT INTO SYNC_STATE (id, trackingEnabled, applyingRemote, initialUploadDone, lastRevision,
                    catalogForceReload, workspaceId) VALUES (1, 1, 0, 1, 12, 0, 'ws-1')""",
                """INSERT INTO SYNC_PENDING (tableName, rowKey, op, changedAt, attempts)
                    VALUES ('ANIMALS', '["a1"]', 'upsert', 5, 0)""",
                """INSERT INTO SYNC_CONFLICTS (tableName, rowKey, kind, kept, discardedRowJson, discardedDeleted,
                    createdAt, seen)
                    VALUES ('ANIMALS', '["a1"]', 'modification', 'local', '{"nom": "Rex II"}', 0, 7, 0)"""
            )
        )
        ouvrir { db ->
            val store = RoomSyncLocalStore(db)
            assertEquals(12L, store.lireEtat().lastRevision)
            assertEquals("ANIMALS", store.attente().single().table)
            val conflit = store.conflits().single()
            assertEquals("local", conflit.gardee)
            assertTrue(conflit.champs.isEmpty() && conflit.copie == null && conflit.auteur == null && !conflit.vu)
            store.oublierEnvoi() // SYNC_SENT existe
        }
    }

    @Test
    fun tablesSynchroniseesIdentiquesDansLesTroisSchemas() {
        fun estLocale(table: String) = table.startsWith(TablesSynchronisees.PREFIXE_TABLES_LOCALES)
        val v43 = SchemaRoom(43).tables
        for (version in 44..DATABASE_SCHEMA_VERSION) {
            val suivantes = SchemaRoom(version).tables.filterKeys { !estLocale(it) }
            assertEquals(v43.keys, suivantes.keys)
            v43.forEach { (table, description) ->
                val message = "table $table modifiée au schéma $version : le serveur attend le schéma 43"
                assertEquals(description, suivantes[table], message)
            }
        }
        // Les migrations créent les tables locales exactement comme Room (même SQL que le schéma exporté).
        val actuel = SchemaRoom(DATABASE_SCHEMA_VERSION)
        val attendu = actuel.tables.keys.filter(::estLocale).flatMap { actuel.creations(it) }
        assertEquals(attendu.toSet(), SuiviSynchronisation.SQL_TABLES_LOCALES.toSet())
    }
}
