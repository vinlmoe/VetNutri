package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Utils.exigerLeServeur
import fr.vetbrain.vetnutri_mp.Utils.objets
import fr.vetbrain.vetnutri_mp.Utils.racineDepot
import fr.vetbrain.vetnutri_mp.Utils.requis
import fr.vetbrain.vetnutri_mp.Utils.textes
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.serialization.json.jsonObject

/**
 * La description client des tables synchronisées suit le schéma Room exporté et les métadonnées
 * générées du serveur (server/src/Schema/RoomTables.php) : ordre topologique, clé d'identité,
 * liens d'appartenance (clés étrangères CASCADE).
 */
class TablesSynchroniseesTest {

    @Test
    fun memesTablesEtClesQueLeSchemaRoom() {
        val schema = SchemaRoom(SYNC_ROOM_SCHEMA_VERSION).tables
        assertEquals(schema.keys, TablesSynchronisees.tables.map { it.nom }.toSet())
        for (t in TablesSynchronisees.tables) {
            val description = schema.getValue(t.nom)
            val clePrimaire = description.getValue("primaryKey").jsonObject.textes("columnNames")
            // ESPECES_ALIMENTS : clé numérotée par SQLite, jamais échangée.
            assertEquals(clePrimaire, if (t.nom == "ESPECES_ALIMENTS") listOf("id") else t.cle, t.nom)
            val parent = t.parent ?: continue
            val lien = "${t.nom}.${parent.colonne} → ${parent.table}"
            val cleEtrangere = description.objets("foreignKeys").firstOrNull {
                it.requis("table") == parent.table && it.textes("columns") == listOf(parent.colonne)
            }
            assertEquals("CASCADE", assertNotNull(cleEtrangere, lien).requis("onDelete"), lien)
        }
    }

    @Test
    fun memeOrdreEtMemesClesQueLeServeur() {
        exigerLeServeur()
        val php = File(racineDepot, "server/src/Schema/RoomTables.php").readText()
        fun lire(motif: String, texte: String = php) = Regex(motif).find(texte)!!.groupValues[1]
        fun liste(motif: String, texte: String = php) = lire(motif, texte).split(",").map { it.trim().trim('\'') }
        assertEquals(liste("""public const ORDER = \[(.*?)];"""), TablesSynchronisees.tables.map { it.nom })
        assertEquals(SYNC_ROOM_SCHEMA_VERSION, lire("""ROOM_VERSION = (\d+);""").toInt())
        for (t in TablesSynchronisees.tables) {
            val bloc = php.substringAfter("'${t.nom}' => [").substringBefore("'uniqueIndices'")
            assertEquals(liste("""'syncKey' => \[(.*?)]""", bloc), t.cle, t.nom)
            assertEquals(lire("""'catalog' => (true|false)""", bloc) == "true", t.catalogue, t.nom)
        }
    }
}
