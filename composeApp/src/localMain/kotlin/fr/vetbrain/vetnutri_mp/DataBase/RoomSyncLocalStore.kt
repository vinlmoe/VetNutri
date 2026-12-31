package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.PooledConnection
import androidx.room.immediateTransaction
import androidx.room.useReaderConnection
import androidx.room.useWriterConnection
import fr.vetbrain.vetnutri_mp.Sync.CleLigne
import fr.vetbrain.vetnutri_mp.Sync.CleSync
import fr.vetbrain.vetnutri_mp.Sync.ConflitSync
import fr.vetbrain.vetnutri_mp.Sync.EcritureLocale
import fr.vetbrain.vetnutri_mp.Sync.EtatSyncLocal
import fr.vetbrain.vetnutri_mp.Sync.Fusion
import fr.vetbrain.vetnutri_mp.Sync.Lignes
import fr.vetbrain.vetnutri_mp.Sync.MetaLigne
import fr.vetbrain.vetnutri_mp.Sync.ModificationLocale
import fr.vetbrain.vetnutri_mp.Sync.OperationSync
import fr.vetbrain.vetnutri_mp.Sync.SyncLocalStore
import fr.vetbrain.vetnutri_mp.Sync.TableSync
import fr.vetbrain.vetnutri_mp.Sync.TablesSynchronisees
import fr.vetbrain.vetnutri_mp.Sync.TypeConflit
import fr.vetbrain.vetnutri_mp.Sync.copieDeRation
import fr.vetbrain.vetnutri_mp.Sync.tenter
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/**
 * Accès de la synchronisation à la base Room, en SQL générique (aucun DAO) : lignes des tables
 * synchronisées au format de l'API ([LignesRoom]), suivi local (SYNC_*).
 *
 * Les écritures reçues passent par [appliquer] : une transaction IMMEDIATE dans laquelle
 * `SYNC_STATE.applyingRemote` est levé (les triggers ne notent rien) puis baissé ; une erreur
 * annule tout, drapeau compris.
 */
class RoomSyncLocalStore(private val database: AppDatabase) : SyncLocalStore {

    private val room = LignesRoom()

    private suspend fun <R> lecture(bloc: suspend (PooledConnection) -> R): R = withContext(AppDispatchers.IO) {
        database.useReaderConnection { bloc(it) }
    }

    private suspend fun <R> transaction(bloc: suspend PooledConnection.() -> R): R = withContext(AppDispatchers.IO) {
        database.useWriterConnection { t -> t.immediateTransaction { bloc() } }
    }

    override suspend fun lireEtat(): EtatSyncLocal = lecture { lireEtat(it) }

    private suspend fun lireEtat(c: PooledConnection): EtatSyncLocal =
            c.usePrepared(
                    "SELECT serverUrl, accountId, accountEmail, accountName, workspaceId, workspaceName, " +
                            "workspaceType, workspaceRole, trackingEnabled, initialUploadDone, lastRevision, " +
                            "catalogVersion, catalogSha256, catalogForceReload, visibleFingerprint, " +
                            "lastSyncAt, lastError FROM SYNC_STATE WHERE id = 1"
            ) { s ->
                if (!s.step()) return@usePrepared EtatSyncLocal()
                EtatSyncLocal(
                        serverUrl = s.texte(0), accountId = s.texte(1), accountEmail = s.texte(2),
                        accountName = s.texte(3), workspaceId = s.texte(4), workspaceName = s.texte(5),
                        workspaceType = s.texte(6), workspaceRole = s.texte(7),
                        trackingEnabled = s.getLong(8) == 1L, initialUploadDone = s.getLong(9) == 1L,
                        lastRevision = s.getLong(10), catalogVersion = s.entier(11)?.toInt(),
                        catalogSha256 = s.texte(12), catalogForceReload = s.getLong(13) == 1L,
                        visibleFingerprint = s.texte(14), lastSyncAt = s.entier(15), lastError = s.texte(16)
                )
            }

    override suspend fun modifierEtat(transformation: (EtatSyncLocal) -> EtatSyncLocal): EtatSyncLocal = transaction {
        executer(SuiviSynchronisation.SQL_ETAT_INITIAL)
        val nouvel = transformation(lireEtat(this))
        executer(
                "UPDATE SYNC_STATE SET serverUrl = ?, accountId = ?, accountEmail = ?, accountName = ?, " +
                        "workspaceId = ?, workspaceName = ?, workspaceType = ?, workspaceRole = ?, " +
                        "trackingEnabled = ?, initialUploadDone = ?, lastRevision = ?, catalogVersion = ?, " +
                        "catalogSha256 = ?, catalogForceReload = ?, visibleFingerprint = ?, lastSyncAt = ?, " +
                        "lastError = ?, applyingRemote = 0 WHERE id = 1",
                nouvel.serverUrl, nouvel.accountId, nouvel.accountEmail, nouvel.accountName,
                nouvel.workspaceId, nouvel.workspaceName, nouvel.workspaceType, nouvel.workspaceRole,
                nouvel.trackingEnabled, nouvel.initialUploadDone, nouvel.lastRevision, nouvel.catalogVersion,
                nouvel.catalogSha256, nouvel.catalogForceReload, nouvel.visibleFingerprint, nouvel.lastSyncAt,
                nouvel.lastError
        )
        nouvel
    }

    override suspend fun attente(inclureBloquees: Boolean): List<ModificationLocale> = lecture { c ->
        c.usePrepared(
                SELECT_ATTENTE + (if (inclureBloquees) "" else " WHERE blockedCode IS NULL") +
                        " ORDER BY changedAt, tableName, rowKey"
        ) { s -> s.lignes(::modification) }
    }

    override suspend fun compterAttente(): Pair<Int, Int> = lecture { c ->
        c.usePrepared(
                "SELECT COUNT(*), COALESCE(SUM(CASE WHEN blockedCode IS NULL THEN 0 ELSE 1 END), 0) FROM SYNC_PENDING"
        ) { s ->
            s.step()
            val bloquees = s.getLong(1).toInt()
            s.getLong(0).toInt() - bloquees to bloquees
        }
    }

    override suspend fun bloquer(modification: ModificationLocale, code: String, message: String): Boolean =
            ecrireSimple(
                    "UPDATE SYNC_PENDING SET blockedCode = ?, blockedMessage = ?, attempts = attempts + 1 " +
                            "WHERE tableName = ? AND rowKey = ? AND changedAt = ? AND op = ?",
                    code, message, modification.table, modification.cle, modification.changedAt, modification.op
            ) > 0

    override suspend fun debloquerTout(): Int = ecrireSimple(
            "UPDATE SYNC_PENDING SET blockedCode = NULL, blockedMessage = NULL WHERE blockedCode IS NOT NULL"
    )

    override suspend fun retirerAttenteSiInchangee(modification: ModificationLocale): Boolean = ecrireSimple(
            "DELETE FROM SYNC_PENDING WHERE tableName = ? AND rowKey = ? AND changedAt = ? AND op = ?",
            modification.table, modification.cle, modification.changedAt, modification.op
    ) > 0

    /** Une écriture dans sa transaction ; retourne le nombre de lignes touchées. */
    private suspend fun ecrireSimple(sql: String, vararg valeurs: Any?): Int = transaction {
        executer(sql, *valeurs)
        changements()
    }

    override suspend fun nettoyerAttentePartagee(): Int = transaction {
        var total = 0
        for (table in TablesSynchronisees.tables) {
            val condition = conditionRacine(table, PORTEES_LECTURE_SEULE) ?: continue
            executer("DELETE FROM SYNC_PENDING WHERE tableName = '${table.nom}' AND $condition")
            total += changements()
        }
        total
    }

    /**
     * Condition SQL sur `SYNC_PENDING.rowKey` : la ligne (table du catalogue) appartient à une fiche
     * racine dont la méta a l'une des [portees]. Null pour une table de données d'espace.
     */
    private fun conditionRacine(table: TableSync, portees: String): String? {
        val racine = TablesSynchronisees.racineCatalogue(table.nom) ?: return null
        val metas = "(SELECT rowKey FROM SYNC_ROW_META WHERE tableName = '${racine.nom}' AND scope IN $portees)"
        val parent = table.parent
        return when {
            parent == null -> "rowKey IN $metas"
            parent.colonne in table.cle ->
                "json_array(json_extract(rowKey, '$[${table.cle.indexOf(parent.colonne)}]')) IN $metas"
            else -> "rowKey IN (SELECT json_array(" + table.cle.joinToString(", ") { "T.`$it`" } +
                    ") FROM `${table.nom}` T WHERE json_array(T.`${parent.colonne}`) IN $metas)"
        }
    }

    override suspend fun marquerToutEnAttente(): Int = transaction {
        var total = 0
        val maintenant = maintenantMs()
        // Ordre topologique : un parent est classé (ancien espace ou non) avant ses enfants.
        for (table in TablesSynchronisees.tables) {
            val cle = LignesRoom.cleSql(table)
            val racine = TablesSynchronisees.racineCatalogue(table.nom)
            val parent = table.parent
            if (racine == null && parent != null) {
                // Ligne rattachée à une ligne d'un ancien espace (consultation créée hors
                // association pour un animal de cet espace…) : elle en fait partie.
                executer(
                        "INSERT OR IGNORE INTO SYNC_ROW_META (tableName, rowKey, scope, workspaceId) " +
                                "SELECT '${table.nom}', $cle, M.scope, M.workspaceId FROM `${table.nom}` T " +
                                "JOIN SYNC_ROW_META M ON M.tableName = '${parent.table}' " +
                                "AND M.rowKey = json_array(T.`${parent.colonne}`) AND M.scope IN $PORTEES_ANCIENNES"
                )
            }
            val filtre = when {
                racine == null -> " WHERE $cle NOT IN (SELECT rowKey FROM SYNC_ROW_META " +
                        "WHERE tableName = '${table.nom}' AND scope IN $PORTEES_ANCIENNES)"
                racine.nom == table.nom -> " WHERE $cle NOT IN (SELECT rowKey FROM SYNC_ROW_META " +
                        "WHERE tableName = '${table.nom}' AND scope IN $PORTEES_HORS_ESPACE)"
                else -> " WHERE json_array(T.`${parent!!.colonne}`) NOT IN (SELECT rowKey FROM SYNC_ROW_META " +
                        "WHERE tableName = '${racine.nom}' AND scope IN $PORTEES_HORS_ESPACE)"
            }
            executer(
                    "INSERT OR IGNORE INTO SYNC_PENDING " +
                            "(tableName, rowKey, op, changedAt, blockedCode, blockedMessage, attempts) " +
                            "SELECT '${table.nom}', $cle, 'upsert', ?, NULL, NULL, 0 FROM `${table.nom}` T$filtre",
                    maintenant
            )
            total += changements()
        }
        total
    }

    override suspend fun nettoyerAttenteOrpheline(): Int = transaction {
        var total = 0
        // Ligne en attente dont la ligne parente n'existe plus sur l'appareil (reste d'une
        // ration ou d'une fiche supprimée sans cascade) : invisible dans l'application, et le
        // serveur la refuserait à chaque passage (`parent_missing`). Elle est retirée.
        for (table in TablesSynchronisees.tables) {
            val parent = table.parent ?: continue
            val cleParent = TablesSynchronisees.requise(parent.table).cle.singleOrNull() ?: continue
            val cle = "json_array(" + table.cle.joinToString(", ") { "`$it`" } + ")"
            executer(
                    "DELETE FROM `${table.nom}` WHERE $cle IN (SELECT rowKey FROM SYNC_PENDING " +
                            "WHERE tableName = '${table.nom}' AND op = 'upsert') " +
                            "AND `${parent.colonne}` NOT IN (SELECT `$cleParent` FROM `${parent.table}`)"
            )
            val retirees = changements()
            total += retirees
            if (retirees > 0) {
                AppLog.w("RoomSyncLocalStore", "$retirees ligne(s) orpheline(s) de ${table.nom} retirée(s) : " +
                        "ligne parente absente de ${parent.table}.")
            }
        }
        for (table in TablesSynchronisees.tables) {
            val absente = "tableName = '${table.nom}' AND op = 'upsert' AND rowKey NOT IN " +
                    "(SELECT ${LignesRoom.cleSql(table)} FROM `${table.nom}` T)"
            // Connue du serveur : la ligne disparue y sera supprimée.
            executer(
                    "UPDATE SYNC_PENDING SET op = 'delete', blockedCode = NULL, blockedMessage = NULL WHERE $absente " +
                            "AND rowKey IN (SELECT rowKey FROM SYNC_ROW_META WHERE tableName = '${table.nom}' " +
                            "AND scope = 'workspace' AND rowVersion IS NOT NULL)"
            )
            total += changements()
            executer("DELETE FROM SYNC_PENDING WHERE $absente")
            total += changements()
        }
        total
    }

    override suspend fun reprendreAncienEspace(espace: String): Int = transaction {
        // Jamais envoyées : redeviennent de simples lignes de l'appareil (envoyées comme créations).
        executer(
                "DELETE FROM SYNC_ROW_META WHERE scope = '${TablesSynchronisees.PORTEE_ANCIEN_ESPACE}' " +
                        "AND workspaceId = ? AND rowVersion IS NULL",
                espace
        )
        var total = changements()
        for ((ancienne, portee) in listOf(
                TablesSynchronisees.PORTEE_ANCIEN_ESPACE to TablesSynchronisees.PORTEE_ESPACE,
                TablesSynchronisees.PORTEE_ANCIEN_GROUPE to TablesSynchronisees.PORTEE_GROUPE
        )) {
            executer(
                    "UPDATE SYNC_ROW_META SET scope = ?, workspaceId = NULL WHERE scope = ? AND workspaceId = ?",
                    portee, ancienne, espace
            )
            total += changements()
        }
        total
    }

    override suspend fun compterDonneesAnciensEspaces(): Int = lecture { c ->
        var total = 0
        for (table in TablesSynchronisees.tables) {
            total += c.compter(
                    "SELECT COUNT(*) FROM `${table.nom}` T WHERE ${LignesRoom.cleSql(table)} IN " +
                            "(SELECT rowKey FROM SYNC_ROW_META " +
                            "WHERE tableName = '${table.nom}' AND scope IN $PORTEES_ANCIENNES)"
            )
        }
        total
    }

    override suspend fun supprimerDonneesAnciensEspaces(): Int {
        val cles = lecture { c ->
            TablesSynchronisees.tables.reversed().flatMap { table ->
                c.usePrepared(
                        "SELECT rowKey FROM SYNC_ROW_META " +
                                "WHERE tableName = '${table.nom}' AND scope IN $PORTEES_ANCIENNES"
                ) { s -> s.lignes { table.nom to it.getText(0) } }
            }
        }
        return appliquer {
            var supprimees = 0
            for ((table, cle) in cles) {
                val def = TablesSynchronisees.requise(table)
                val ligne = lire(table, cle)
                if (ligne == null) {
                    supprimerMeta(table, cle)
                    continue
                }
                // Fiche encore citée par une donnée de l'appareil : gardée.
                val id = if (def.catalogue && def.parent == null) CleSync.valeurs(cle).singleOrNull()?.toString()
                else null
                if (id != null && estCitee(table, id)) continue
                if (tenter("Ligne d'un ancien espace gardée ($table)") { supprimer(table, cle) }) {
                    supprimerMeta(table, cle)
                    supprimees++
                }
            }
            supprimees
        }
    }

    override suspend fun noterEnvoi(lignes: Map<CleLigne, JsonObject?>) = transaction {
        executer("DELETE FROM SYNC_SENT")
        usePrepared("INSERT INTO SYNC_SENT (tableName, rowKey, rowJson) VALUES (?, ?, ?)") { s ->
            for ((k, ligne) in lignes) {
                s.reset()
                s.lier(listOf(k.table, k.cle, ligne?.toString()))
                s.step()
            }
        }
    }

    override suspend fun oublierEnvoi() {
        ecrireSimple("DELETE FROM SYNC_SENT")
    }

    override suspend fun compterRecuesEnInstance(): Int = lecture { it.compter("SELECT COUNT(*) FROM SYNC_INBOX") }

    override suspend fun lireLigne(table: String, cle: String): JsonObject? = lecture { room.lire(it, table, cle) }

    override suspend fun lireEnfants(table: String, colonne: String, valeur: String): List<JsonObject> =
            lecture { room.lireOu(it, table, colonne, valeur) }

    override suspend fun meta(table: String, cle: String): MetaLigne? = lecture { room.meta(it, table, cle) }

    override suspend fun metas(portee: String, table: String): List<MetaLigne> =
            lecture { room.metas(it, "WHERE scope = ? AND tableName = ?", portee, table) }

    override suspend fun conflits(): List<ConflitSync> = lecture { c ->
        c.usePrepared(
                "SELECT id, tableName, rowKey, kind, kept, discardedRowJson, discardedDeleted, detail, createdAt, " +
                        "seen, fields, author, authoredAt, otherRowKey FROM SYNC_CONFLICTS " +
                        "ORDER BY createdAt DESC, id DESC"
        ) { statement ->
            statement.lignes { s ->
                ConflitSync(
                        id = s.getLong(0), table = s.getText(1), cle = s.getText(2), type = s.getText(3),
                        gardee = s.getText(4), ligneEcartee = s.texte(5), suppressionEcartee = s.getLong(6) == 1L,
                        detail = s.texte(7), createdAt = s.getLong(8), vu = s.getLong(9) == 1L,
                        champs = s.texte(10)?.split(',').orEmpty(), auteur = s.texte(11),
                        dateAuteur = s.entier(12), copie = s.texte(13)
                )
            }
        }
    }

    override suspend fun compterLignes(table: String): Int {
        TablesSynchronisees.requise(table)
        return lecture { it.compter("SELECT COUNT(*) FROM `$table`") }
    }

    override suspend fun marquerConflitsVus() {
        ecrireSimple("UPDATE SYNC_CONFLICTS SET seen = 1 WHERE seen = 0 AND fields IS NULL AND otherRowKey IS NULL")
    }

    override suspend fun marquerConflitTraite(id: Long) {
        ecrireSimple("UPDATE SYNC_CONFLICTS SET seen = 1 WHERE id = ?", id)
    }

    override suspend fun estCitee(table: String, uuid: String): Boolean = lecture { room.estCitee(it, table, uuid) }

    override suspend fun <R> appliquer(bloc: suspend EcritureLocale.() -> R): R = transactionJournalisee { journal ->
        executer(SuiviSynchronisation.SQL_ETAT_INITIAL)
        executer("UPDATE SYNC_STATE SET applyingRemote = 1 WHERE id = 1")
        EcritureRoom(this, room, journal).bloc().also {
            executer("UPDATE SYNC_STATE SET applyingRemote = 0 WHERE id = 1")
        }
    }

    override suspend fun <R> modifier(bloc: suspend EcritureLocale.() -> R): R =
            transactionJournalisee { journal -> EcritureRoom(this, room, journal).bloc() }

    /** Transaction dont les lignes journalisées sont publiées une fois validée, avant toute autre écriture. */
    private suspend fun <R> transactionJournalisee(
            bloc: suspend PooledConnection.(journal: MutableList<JournalReceptions.Entree>) -> R
    ): R = withContext(AppDispatchers.IO) {
        database.useWriterConnection { t ->
            val journal = mutableListOf<JournalReceptions.Entree>()
            t.immediateTransaction { bloc(journal) }.also { database.receptions.publier(journal) }
        }
    }

    /** Vrai si la synchronisation a changé une ligne de la fiche [racine] depuis [ouverture]. */
    suspend fun ficheModifieeDepuis(racine: CleLigne, tables: Set<String>, ouverture: Long): Boolean =
            database.receptions.jeton() != ouverture && lecture { c ->
                val lignes = EcritureRoom(c, room, journal = null).lignesDeFiche(racine, tables)
                database.receptions.depuis(ouverture).base(racine, lignes, tables) != null
            }

    /**
     * Enregistre par [ecriture] la fiche [racine] (ses lignes de [tables]) ouverte au moment
     * [ouverture]. Si la synchronisation l'a changée depuis, les deux versions sont fusionnées
     * ([Fusion]) : ce qui a été modifié ailleurs n'est pas effacé par une fiche restée à l'écran, et
     * un champ modifié des deux côtés est noté dans les conflits. Tout se fait dans une transaction.
     *
     * [parent] : fiche dont dépend une fiche nouvelle (l'animal d'une consultation), remise si elle a
     * été supprimée ailleurs. Retourne vrai si la fiche enregistrée n'est pas celle qu'[ecriture] a
     * écrite.
     */
    suspend fun enregistrerFiche(
            racine: CleLigne,
            tables: Set<String>,
            ouverture: Long,
            parent: CleLigne? = null,
            ecriture: suspend () -> Unit
    ): Boolean = withContext(AppDispatchers.IO) {
        database.useWriterConnection { t ->
            var ecrite: Lignes? = null
            val differente = t.immediateTransaction {
                val e = EcritureRoom(this, room, journal = null)
                val recues = database.receptions.depuis(ouverture)
                val (haut, portee) = ficheSupprimee(e, recues, racine, parent) ?: (racine to tables)
                val actuelles = e.lignesDeFiche(haut, portee)
                val base = database.receptions.derniereEcrite(racine, ouverture)
                        ?: recues.base(haut, actuelles, portee)
                if (base == null) {
                    ecriture()
                    return@immediateTransaction false
                }
                // Fiche supprimée ailleurs : remise d'abord, pour y écrire la saisie.
                if (haut !in actuelles) {
                    for ((k, l) in base.entries.sortedBy { rang(it.key) }) {
                        if (k !in actuelles) e.ecrire(k.table, l)
                    }
                }
                ecriture()
                val saisie = e.lignesDeFiche(haut, portee)
                ecrite = saisie
                fusionnerSaisie(e, recues, base, saisie, actuelles)
            }
            ecrite?.let { database.receptions.noterEcrite(racine, ouverture, it) }
            differente
        }
    }

    private fun rang(k: CleLigne): Int = TablesSynchronisees.requise(k.table).rang

    /**
     * La fiche, ou la fiche dont elle dépend (l'animal d'une consultation), si elle a été supprimée
     * ailleurs depuis l'ouverture : la plus haute, à prendre alors avec tout ce qu'elle contenait.
     */
    private suspend fun ficheSupprimee(
            e: EcritureLocale,
            recues: JournalReceptions.Receptions,
            racine: CleLigne,
            parent: CleLigne?
    ): Pair<CleLigne, Set<String>>? {
        var haut: CleLigne? = null
        var courante = racine
        while (true) {
            val presente = e.lire(courante.table, courante.cle)
            val connue = presente ?: recues.avant(courante)
            if (presente == null && connue != null) haut = courante
            val suivante =
                    connue?.let { Fusion.parent(courante.table, it) } ?: parent.takeIf { courante == racine } ?: break
            if (e.lire(suivante.table, suivante.cle) != null || recues.avant(suivante) == null) break
            courante = suivante
        }
        return haut?.let { it to TablesSynchronisees.fichesPatients }
    }

    /**
     * Fusionne la [saisie], partie de [base], avec les lignes [actuelles] de la fiche, puis écrit le
     * résultat et note les conflits. Vrai si le résultat n'est pas la saisie.
     */
    private suspend fun fusionnerSaisie(
            e: EcritureLocale,
            recues: JournalReceptions.Receptions,
            base: Lignes,
            saisie: Lignes,
            actuelles: Lignes
    ): Boolean {
        val rations = (actuelles.entries + saisie.entries).filter { it.key.table == "RATIONS" }.map { it.value }
        val (cible, conflits) = Fusion.fusionner(base, saisie, actuelles, copieDeRation(rations))
        val retirees = saisie.keys.filter { it !in cible }.sortedByDescending(::rang)
        for (k in retirees) e.supprimer(k.table, k.cle)
        val changees = cible.entries.filter { (k, l) -> saisie[k]?.let { Fusion.memeLigne(k.table, it, l) } != true }
                .sortedBy { rang(it.key) }
        for ((k, l) in changees) e.ecrire(k.table, l)
        for (k in cible.keys) {
            // Supprimée du serveur mais modifiée ici : elle repart, base = la version supprimée.
            val version = if (k in actuelles) null else recues.versionSupprimee(k)
            if (version != null) {
                e.ecrireMeta(MetaLigne(k.table, k.cle, TablesSynchronisees.PORTEE_ESPACE, version))
                e.marquerAttente(k.table, k.cle, OperationSync.UPSERT, maintenantMs())
            }
        }
        for (f in conflits) {
            val lignes = if (f.type == TypeConflit.RATION_DOUBLE || f.ligne.table == "RATIONS") {
                (actuelles.keys + base.keys).filterTo(HashSet()) { k ->
                    Fusion.racineDeBloc(k.table, k.cle, actuelles[k] ?: base[k]) == f.ligne
                }
            } else setOf(f.ligne)
            val source = recues.source(lignes) ?: recues.source(actuelles.keys + base.keys)
            e.noterConflit(
                    f.ligne.table, f.ligne.cle, f.type, f.gardee, f.ecartee, f.suppressionEcartee, detail = null,
                    f.champs, source?.auteur, source?.date, f.copie
            )
        }
        return retirees.isNotEmpty() || changees.isNotEmpty()
    }

    override fun changementsAttente(): Flow<Unit> =
            database.invalidationTracker.createFlow("SYNC_PENDING", emitInitialState = false).map { }

    override suspend fun reinitialiser(garderServeur: Boolean) = transaction {
        executer(SuiviSynchronisation.SQL_ETAT_INITIAL)
        val ancien = lireEtat(this).workspaceId
        if (ancien != null) {
            // Lignes de l'appareil pas encore envoyées : elles appartiennent à l'espace quitté.
            for (table in TablesSynchronisees.tables) {
                val horsEspace = conditionRacine(table, PORTEES_LECTURE_SEULE)?.let { " AND NOT ($it)" }.orEmpty()
                executer(
                        "INSERT OR IGNORE INTO SYNC_ROW_META (tableName, rowKey, scope, workspaceId) " +
                                "SELECT tableName, rowKey, '${TablesSynchronisees.PORTEE_ANCIEN_ESPACE}', ? " +
                                "FROM SYNC_PENDING WHERE tableName = '${table.nom}' AND op = 'upsert'$horsEspace",
                        ancien
                )
            }
            for ((portee, ancienne) in listOf(
                    TablesSynchronisees.PORTEE_ESPACE to TablesSynchronisees.PORTEE_ANCIEN_ESPACE,
                    TablesSynchronisees.PORTEE_GROUPE to TablesSynchronisees.PORTEE_ANCIEN_GROUPE
            )) {
                executer(
                        "UPDATE SYNC_ROW_META SET scope = ?, workspaceId = ? WHERE scope = ?", ancienne, ancien, portee
                )
            }
        }
        executer("DELETE FROM SYNC_PENDING")
        executer("DELETE FROM SYNC_INBOX")
        executer("DELETE FROM SYNC_SENT")
        executer(
                "UPDATE SYNC_STATE SET accountId = NULL, accountEmail = NULL, accountName = NULL, " +
                        "workspaceId = NULL, workspaceName = NULL, workspaceType = NULL, workspaceRole = NULL, " +
                        "trackingEnabled = 0, applyingRemote = 0, initialUploadDone = 0, lastRevision = 0, " +
                        "visibleFingerprint = NULL, lastError = NULL" +
                        (if (garderServeur) "" else ", serverUrl = NULL") + " WHERE id = 1"
        )
    }

    private companion object {
        /** Portées en lecture seule (catalogue partagé, fiches de groupe). */
        const val PORTEES_LECTURE_SEULE = "('shared', 'group')"

        /** Portées des lignes d'anciens espaces. */
        const val PORTEES_ANCIENNES = "('former_workspace', 'former_group')"

        /** Portées des lignes qui ne sont pas des données de l'espace associé. */
        const val PORTEES_HORS_ESPACE = "('shared', 'group', 'former_workspace', 'former_group')"
    }
}
