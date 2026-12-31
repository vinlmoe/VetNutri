package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.PooledConnection
import androidx.sqlite.SQLiteStatement
import fr.vetbrain.vetnutri_mp.Sync.CleLigne
import fr.vetbrain.vetnutri_mp.Sync.CleSync
import fr.vetbrain.vetnutri_mp.Sync.EcritureLocale
import fr.vetbrain.vetnutri_mp.Sync.Fusion
import fr.vetbrain.vetnutri_mp.Sync.Lignes
import fr.vetbrain.vetnutri_mp.Sync.LignesLisibles
import fr.vetbrain.vetnutri_mp.Sync.MetaLigne
import fr.vetbrain.vetnutri_mp.Sync.ModificationLocale
import fr.vetbrain.vetnutri_mp.Sync.OperationSync
import fr.vetbrain.vetnutri_mp.Sync.RecueEnInstance
import fr.vetbrain.vetnutri_mp.Sync.TableSync
import fr.vetbrain.vetnutri_mp.Sync.TablesSynchronisees
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

internal const val SELECT_ATTENTE =
        "SELECT tableName, rowKey, op, changedAt, blockedCode, blockedMessage, attempts FROM SYNC_PENDING"

/** Ligne de [SELECT_ATTENTE]. */
internal fun modification(s: SQLiteStatement) = ModificationLocale(
        table = s.getText(0), cle = s.getText(1), op = s.getText(2), changedAt = s.getLong(3),
        blockedCode = s.texte(4), blockedMessage = s.texte(5), attempts = s.getLong(6).toInt()
)

/** Lignes de la fiche [racine] limitées à [tables] : la racine, puis tout ce qui en dépend. */
internal suspend fun LignesLisibles.lignesDeFiche(racine: CleLigne, tables: Set<String>): Lignes {
    val lignes = LinkedHashMap<CleLigne, JsonObject>()
    suspend fun enfants(k: CleLigne) {
        val id = CleSync.valeurs(k.cle).singleOrNull()?.toString() ?: return
        for (t in TablesSynchronisees.enfants(k.table)) {
            val colonne = t.parent?.colonne?.takeIf { t.nom in tables } ?: continue
            for (l in lireEnfants(t.nom, colonne, id)) {
                val cle = CleLigne(t.nom, CleSync.deLigne(t, l))
                lignes[cle] = l
                enfants(cle)
            }
        }
    }
    lire(racine.table, racine.cle)?.let { lignes[racine] = it }
    enfants(racine)
    return lignes
}

/**
 * Écritures de la synchronisation dans une transaction ouverte sur [c]. Une mise à jour se fait par
 * `INSERT … ON CONFLICT DO UPDATE` et jamais par `INSERT OR REPLACE`, qui supprimerait la ligne et ses
 * enfants (cascade). [journal] : reçoit les lignes de fiches de patients telles qu'elles étaient avant
 * chaque écriture ; null : rien n'est noté.
 */
internal class EcritureRoom(
        private val c: PooledConnection,
        private val room: LignesRoom,
        private val journal: MutableList<JournalReceptions.Entree>?
) : EcritureLocale {

    /** Profondeur des points de reprise ouverts (noms distincts s'ils s'imbriquent). */
    private var profondeurEssai = 0

    private var auteur: String? = null
    private var date: Long? = null
    private var version: Long? = null

    override fun provenance(auteur: String?, date: Long?, version: Long?) {
        this.auteur = auteur
        this.date = date
        this.version = version
    }

    /** Note la ligne telle qu'elle était, pour une fiche ouverte pendant la réception ([JournalReceptions]). */
    private fun journaliser(table: String, cle: String, avant: JsonObject?, versionSupprimee: Long? = null) {
        journal?.add(JournalReceptions.Entree(CleLigne(table, cle), avant?.toString(), auteur, date, versionSupprimee))
    }

    private fun journalisee(table: String): Boolean = journal != null && table in TablesSynchronisees.fichesPatients

    override suspend fun lire(table: String, cle: String): JsonObject? = room.lire(c, table, cle)

    override suspend fun lireEnfants(table: String, colonne: String, valeur: String): List<JsonObject> =
            room.lireOu(c, table, colonne, valeur)

    override suspend fun ecrire(table: String, ligne: JsonObject): String {
        val def = TablesSynchronisees.requise(table)
        val cols = room.colonnes(c, table)
        val valeurs = LinkedHashMap<String, Any?>()
        for (col in cols) {
            if (col.nom in ligne && col.nom !in def.colonnesIgnorees) {
                valeurs[col.nom] = LignesRoom.versLocal(ligne[col.nom], col)
            }
        }
        val cleValeurs = def.cle.map { nom ->
            require(valeurs.containsKey(nom)) { "Colonne de clé absente : $table.$nom" }
            valeurs[nom]
        }
        val cle = CleSync.texte(cleValeurs)
        if (journalisee(table)) {
            val avant = lire(table, cle)
            if (avant == null || !Fusion.memeLigne(table, avant, ligne)) journaliser(table, cle, avant)
        }
        val noms = valeurs.keys
        val listeCols = noms.joinToString(", ") { "`$it`" }
        val marques = noms.joinToString(", ") { "?" }
        if (def.colonnesIgnorees.isNotEmpty()) {
            // Clé naturelle sans index unique (ESPECES_ALIMENTS) : la ligne est remplacée.
            supprimerParCle(table, def, cleValeurs)
            c.executer("INSERT INTO `$table` ($listeCols) VALUES ($marques)", *valeurs.values.toTypedArray())
        } else {
            val pk = cols.filter { it.rangCle > 0 }.sortedBy { it.rangCle }.map { it.nom }
            val autres = noms.filter { it !in pk }
            val miseAJour = if (autres.isEmpty()) "DO NOTHING"
            else "DO UPDATE SET " + autres.joinToString(", ") { "`$it` = excluded.`$it`" }
            c.executer(
                    "INSERT INTO `$table` ($listeCols) VALUES ($marques) ON CONFLICT(" +
                            pk.joinToString(", ") { "`$it`" } + ") $miseAJour",
                    *valeurs.values.toTypedArray()
            )
        }
        return cle
    }

    private suspend fun supprimerParCle(table: String, def: TableSync, valeurs: List<Any?>): Int {
        c.executer(
                "DELETE FROM `$table` WHERE " + def.cle.joinToString(" AND ") { "`$it` = ?" }, *valeurs.toTypedArray()
        )
        return c.changements()
    }

    override suspend fun supprimer(table: String, cle: String): Boolean {
        if (journalisee(table)) {
            // Les lignes rattachées partent avec elle (clés étrangères).
            val racine = CleLigne(table, cle)
            val lignes = lignesDeFiche(racine, TablesSynchronisees.fichesPatients)
            journaliser(table, cle, lignes[racine], version)
            for ((k, l) in lignes) if (k != racine) journaliser(k.table, k.cle, l)
        }
        return supprimerParCle(table, TablesSynchronisees.requise(table), CleSync.valeurs(cle)) > 0
    }

    override suspend fun supprimerOu(table: String, colonne: String, valeur: String): Int {
        room.verifierColonne(c, table, colonne)
        c.executer("DELETE FROM `$table` WHERE `$colonne` = ?", valeur)
        return c.changements()
    }

    override suspend fun remplacerReference(
            table: String,
            colonne: String,
            ancienne: String,
            nouvelle: String,
            dansTexte: Boolean
    ): List<String> {
        val def = TablesSynchronisees.requise(table)
        room.verifierColonne(c, table, colonne)
        val condition = if (dansTexte) "instr(`$colonne`, ?) > 0" else "`$colonne` = ?"
        val cles = c.usePrepared(
                "SELECT json_array(" + def.cle.joinToString(", ") { "`$it`" } + ") FROM `$table` WHERE $condition"
        ) { s ->
            s.bindText(1, ancienne)
            s.lignes { it.getText(0) }
        }
        if (cles.isEmpty()) return cles
        if (journalisee(table)) for (cle in cles) journaliser(table, cle, lire(table, cle))
        if (dansTexte) {
            c.executer(
                    "UPDATE `$table` SET `$colonne` = replace(`$colonne`, ?, ?) WHERE $condition",
                    ancienne, nouvelle, ancienne
            )
        } else {
            c.executer("UPDATE `$table` SET `$colonne` = ? WHERE $condition", nouvelle, ancienne)
        }
        return cles
    }

    override suspend fun ecrireMeta(meta: MetaLigne) {
        c.executer(
                "INSERT INTO SYNC_ROW_META (tableName, rowKey, scope, rowVersion, serverVersion, deprecated, " +
                        "remplacePar, serverRowJson, workspaceId) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                        "ON CONFLICT(tableName, rowKey) DO UPDATE SET scope = excluded.scope, " +
                        "rowVersion = excluded.rowVersion, serverVersion = excluded.serverVersion, " +
                        "deprecated = excluded.deprecated, remplacePar = excluded.remplacePar, " +
                        "serverRowJson = excluded.serverRowJson, workspaceId = excluded.workspaceId",
                meta.table, meta.cle, meta.portee, meta.rowVersion, meta.serverVersion, meta.deprecated,
                meta.remplacePar, meta.serverRowJson, meta.workspaceId
        )
    }

    override suspend fun supprimerMeta(table: String, cle: String) {
        c.executer("DELETE FROM SYNC_ROW_META WHERE tableName = ? AND rowKey = ?", table, cle)
    }

    override suspend fun meta(table: String, cle: String): MetaLigne? = room.meta(c, table, cle)

    override suspend fun marquerAttente(table: String, cle: String, op: String, changedAt: Long) {
        retirerAttente(table, cle)
        c.executer(
                "${SuiviSynchronisation.INSERT_ATTENTE} VALUES (?, ?, ?, ?, NULL, NULL, 0)", table, cle, op, changedAt
        )
    }

    override suspend fun retirerAttente(table: String, cle: String) {
        c.executer("DELETE FROM SYNC_PENDING WHERE tableName = ? AND rowKey = ?", table, cle)
    }

    override suspend fun attente(table: String, cle: String): ModificationLocale? =
            c.usePrepared("$SELECT_ATTENTE WHERE tableName = ? AND rowKey = ?") { s ->
                s.lier(listOf(table, cle))
                if (s.step()) modification(s) else null
            }

    override suspend fun suppressionsEnAttente(): List<ModificationLocale> =
            c.usePrepared("$SELECT_ATTENTE WHERE op = '${OperationSync.DELETE}'") { s -> s.lignes(::modification) }
                    .sortedBy { TablesSynchronisees.table(it.table)?.rang ?: 0 }

    override suspend fun envoyeeSansReponse(
            table: String,
            cle: String,
            ligne: JsonObject,
            supprimee: Boolean
    ): Boolean {
        val (connue, texte) = c.usePrepared("SELECT rowJson FROM SYNC_SENT WHERE tableName = ? AND rowKey = ?") { s ->
            s.lier(listOf(table, cle))
            if (s.step()) true to s.texte(0) else false to null
        }
        if (!connue) return false
        if (texte == null || supprimee) return texte == null && supprimee
        return Fusion.memeLigne(table, Json.parseToJsonElement(texte).jsonObject, ligne)
    }

    override suspend fun noterConflit(
            table: String,
            cle: String,
            type: String,
            gardee: String,
            ligneEcartee: JsonObject?,
            suppressionEcartee: Boolean,
            detail: String?,
            champs: List<String>,
            auteur: String?,
            dateAuteur: Long?,
            copie: String?
    ) {
        c.executer(
                "INSERT INTO SYNC_CONFLICTS (tableName, rowKey, kind, kept, discardedRowJson, discardedDeleted, " +
                        "detail, createdAt, seen, fields, author, authoredAt, otherRowKey) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, ?)",
                table, cle, type, gardee, ligneEcartee?.toString(), suppressionEcartee, detail, maintenantMs(),
                champs.joinToString(",").ifEmpty { null }, auteur, dateAuteur, copie
        )
    }

    override suspend fun <R> essayer(bloc: suspend EcritureLocale.() -> R): R {
        val nom = "sync_essai_${++profondeurEssai}"
        val dejaJournalisees = journal?.size ?: 0
        c.executer("SAVEPOINT $nom")
        try {
            val resultat = bloc()
            c.executer("RELEASE $nom")
            return resultat
        } catch (e: Throwable) {
            while (journal != null && journal.size > dejaJournalisees) journal.removeAt(journal.lastIndex)
            try {
                c.executer("ROLLBACK TO $nom")
                c.executer("RELEASE $nom")
            } catch (annulation: Exception) {
                annulation.rethrowIfCancellation()
                AppLog.w("EcritureRoom", "Point de reprise non annulé : ${annulation.message}")
            }
            throw e
        } finally {
            profondeurEssai--
        }
    }

    override suspend fun doublons(table: String, ligne: JsonObject): List<String> {
        val def = TablesSynchronisees.requise(table)
        val cols = room.colonnes(c, table).associateBy { it.nom }
        val propre = def.cle.map { LignesRoom.versLocal(ligne[it], cols.getValue(it)) }
        val resultat = LinkedHashSet<String>()
        for (index in room.indexUniques(c, table)) {
            val valeurs = index.map { nom -> cols[nom]?.let { LignesRoom.versLocal(ligne[nom], it) } }
            if (valeurs.any { it == null }) continue // NULL n'entre jamais en conflit
            c.usePrepared(
                    "SELECT ${LignesRoom.cleSql(def)} FROM `$table` T WHERE " +
                            index.joinToString(" AND ") { "T.`$it` = ?" } +
                            " AND NOT (" + def.cle.joinToString(" AND ") { "T.`$it` IS ?" } + ")"
            ) { s ->
                s.lier(valeurs + propre)
                while (s.step()) resultat += s.getText(0)
            }
        }
        return resultat.toList()
    }

    override suspend fun estCitee(table: String, uuid: String): Boolean = room.estCitee(c, table, uuid)

    override suspend fun mettreEnInstance(
            table: String,
            cle: String,
            changeJson: String,
            revision: Long?,
            erreur: String?
    ) {
        c.executer(
                "INSERT INTO SYNC_INBOX (tableName, rowKey, changeJson, revision, error, attempts, receivedAt) " +
                        "VALUES (?, ?, ?, ?, ?, 1, ?) ON CONFLICT(tableName, rowKey) DO UPDATE SET " +
                        "changeJson = excluded.changeJson, revision = excluded.revision, error = excluded.error, " +
                        "attempts = SYNC_INBOX.attempts + 1",
                table, cle, changeJson, revision, erreur, maintenantMs()
        )
    }

    override suspend fun retirerInstance(table: String, cle: String) {
        c.executer("DELETE FROM SYNC_INBOX WHERE tableName = ? AND rowKey = ?", table, cle)
    }

    override suspend fun enInstance(): List<RecueEnInstance> = c.usePrepared(
            "SELECT tableName, rowKey, changeJson, revision, error FROM SYNC_INBOX ORDER BY revision, tableName, rowKey"
    ) { s -> s.lignes { RecueEnInstance(it.getText(0), it.getText(1), it.getText(2), it.entier(3), it.texte(4)) } }
}
