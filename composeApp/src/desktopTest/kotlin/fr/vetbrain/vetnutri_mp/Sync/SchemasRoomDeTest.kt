package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Utils.objets
import fr.vetbrain.vetnutri_mp.Utils.racineDepot
import fr.vetbrain.vetnutri_mp.Utils.requis
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Schéma [version] de la base, exporté par Room dans `composeApp/schemas`. */
class SchemaRoom(version: Int) {
    private val base: JsonObject =
        Json.parseToJsonElement(File(racineDepot, "$DOSSIER/$version.json").readText())
            .jsonObject.getValue("database").jsonObject

    /** Description de chaque table, par nom. */
    val tables: Map<String, JsonObject> = base.objets("entities").associateBy { it.requis("tableName") }

    /** Ordres SQL de Room pour créer [table] et ses index. */
    fun creations(table: String): List<String> = tables.getValue(table).let { description ->
        (listOf(description) + description.objets("indices"))
            .map { it.requis("createSql").replace("\${TABLE_NAME}", table) }
    }

    val initialisation: List<String> = base.getValue("setupQueries").jsonArray.map { it.jsonPrimitive.content }

    private companion object {
        const val DOSSIER = "composeApp/schemas/fr.vetbrain.vetnutri_mp.DataBase.AppDatabase"
    }
}
