package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.SYSTEM

/**
 * Moteur de synchronisation d'un espace : aucun état propre hors de la base, aucune interface.
 *
 * Un passage ([synchroniser]) : (1) instantané du catalogue si sa version a changé ; (2) fiches de
 * groupe visibles ; (3) réception, fusionnée avec les modifications faites ici ([ReceptionSync]) ;
 * (4) envoi par lots de ce qui diffère encore du serveur, puis réception des lignes ainsi écrites.
 *
 * Recevoir d'abord : l'envoi porte la révision jusqu'où l'appareil a tout reçu. Si l'espace a avancé
 * depuis, le serveur n'écrit rien et le moteur reçoit de nouveau avant de renvoyer ; deux appareils
 * qui modifient en même temps deux lignes d'une même ration ne la mélangent donc jamais.
 *
 * Fiche personnelle versionnée citée, modifiée en place (refus `versioned_row_in_use`) : une
 * nouvelle version est demandée au serveur, la fiche d'origine revient à son dernier état serveur.
 *
 * Un seul passage à la fois est garanti par l'appelant ([SyncManager]).
 */
class SyncEngine(
        private val store: SyncLocalStore,
        private val api: SyncApiClient,
        private val dossierTemporaire: String = FileSystem.SYSTEM_TEMPORARY_DIRECTORY.toString(),
        private val progression: (EtapeSync) -> Unit = {}
) {
    private val catalogue = CatalogueSync(store)
    private val reception = ReceptionSync(store, api)

    /** Passage complet. L'envoi initial doit avoir été fait ([envoiInitial]). */
    suspend fun synchroniser(): BilanSync {
        val etat = store.lireEtat()
        val espace = etat.workspaceId ?: throw SyncException(translate("sync.erreur.aucunEspace"))
        if (!etat.initialUploadDone) throw SyncException(translate("sync.erreur.envoiDAbord"))
        val nettoyees = store.nettoyerAttenteOrpheline()
        if (nettoyees > 0) AppLog.i(TAG, "$nettoyees modification(s) sans ligne ou sans parent retirée(s) de la file.")
        AppLog.i(
                TAG,
                "Passage : révision ${etat.lastRevision}, catalogue v${etat.catalogVersion}, " +
                        "à envoyer ${resumeAttente()}."
        )
        // Le plus souvent rien n'a changé ailleurs : cette demande évite alors les trois suivantes.
        val serveur = api.etat(espace)
        val lectureSeule = classerModificationsEnLectureSeule()
        progression(EtapeSync.CATALOGUE)
        val bilanCatalogue = mettreAJourCatalogue(
                initial = false, forcer = lectureSeule.catalogue || etat.catalogForceReload, serveur
        )
        progression(EtapeSync.FICHES_DE_GROUPE)
        val groupeChange = mettreAJourFichesDeGroupe(espace, forcer = lectureSeule.groupe, serveur)
        progression(EtapeSync.RECEPTION)
        reception.commencer(catalogueRecu = bilanCatalogue != null || groupeChange)
        retirerInchangees()
        var recues = if (reception.dejaAJour(serveur)) 0 else recevoir(espace)
        progression(EtapeSync.ENVOI)
        var envoi = envoyer(espace)
        if (envoi.envoyees + envoi.nouvellesVersions > 0) {
            // Lignes écrites par cet envoi (nouvelles versions de fiches, suppressions en cascade…).
            progression(EtapeSync.RECEPTION)
            recues += recevoir(espace)
        }
        if (reception.aRenvoyer) {
            // Lignes modifiées ou remises en attente par cette dernière réception.
            progression(EtapeSync.ENVOI)
            val second = envoyer(espace)
            envoi = envoi.copy(
                    envoyees = envoi.envoyees + second.envoyees,
                    refusees = envoi.refusees + second.refusees,
                    nouvellesVersions = envoi.nouvellesVersions + second.nouvellesVersions
            )
        }
        envoi = envoi.copy(conflits = reception.conflits)
        store.modifierEtat { it.copy(lastSyncAt = maintenantMs(), lastError = null) }
        val (restantes, bloquees) = store.compterAttente()
        AppLog.i(TAG, "Passage terminé : ${envoi.envoyees} envoyée(s), $recues reçue(s), " +
                "${envoi.conflits} conflit(s), ${envoi.refusees} refusée(s), " +
                "${envoi.nouvellesVersions} nouvelle(s) version(s) ; reste $restantes en attente, " +
                "$bloquees refusée(s) ; révision ${store.lireEtat().lastRevision}.")
        return envoi.copy(
                recues = recues,
                conversions = bilanCatalogue?.conversions?.size ?: 0,
                catalogueVersion = bilanCatalogue?.version,
                catalogueRecu = reception.catalogueRecu,
                autrePosteActif = serveur?.othersActive
        )
    }

    /** Reçoit ce qui a changé dans l'espace ; retourne le nombre de lignes appliquées. */
    suspend fun recevoir(espace: String): Int = reception.recevoir(espace)

    /** Modifications par table (« RATIONS 3, ALIMENTS 12 »), pour le journal ; [vide] s'il n'y en a pas. */
    private fun parTable(modifications: List<ModificationLocale>, vide: String): String =
            modifications.groupingBy { it.table }.eachCount().entries.joinToString(", ") { "${it.key} ${it.value}" }
                    .ifEmpty { vide }

    private suspend fun resumeAttente(): String = parTable(store.attente(inclureBloquees = true), vide = "rien")

    /**
     * Envoi initial vers l'espace choisi (première connexion) : catalogue partagé (avec conversion
     * des aliments et référentiels standard modifiés), fiches de groupe, toutes les données locales
     * marquées à envoyer, puis un passage complet.
     */
    suspend fun envoiInitial(): BilanSync {
        val etat = store.lireEtat()
        val espace = etat.workspaceId ?: throw SyncException(translate("sync.erreur.aucunEspace"))
        // Nouvelle association à un espace déjà quitté : ses lignes redeviennent les siennes.
        store.reprendreAncienEspace(espace)
        progression(EtapeSync.CATALOGUE)
        val bilanCatalogue = mettreAJourCatalogue(initial = true, forcer = true)
        progression(EtapeSync.FICHES_DE_GROUPE)
        mettreAJourFichesDeGroupe(espace, forcer = true)
        val marquees = store.marquerToutEnAttente()
        // Contrôle du doublon de la base partagée : les fiches du catalogue marquées ici partent comme
        // fiches personnelles de l'espace. Celles de l'instantané (portée « shared ») n'y sont jamais.
        val racines = store.attente(inclureBloquees = true)
                .filter { TablesSynchronisees.table(it.table)?.let { t -> t.catalogue && t.parent == null } == true }
        AppLog.i(TAG, "Envoi initial : $marquees ligne(s) à envoyer (${resumeAttente()}). Catalogue reçu : " +
                "${bilanCatalogue?.lignes ?: 0} ligne(s), ${bilanCatalogue?.echecs ?: 0} échec(s), " +
                "${bilanCatalogue?.conversions?.size ?: 0} conversion(s). " +
                "Fiches envoyées comme personnelles (absentes de la base partagée) : " +
                "${parTable(racines, vide = "aucune")}.")
        if ((bilanCatalogue?.echecs ?: 0) > 0) {
            AppLog.w(TAG, "Des lignes du catalogue partagé n'ont pas été appliquées : leurs fiches locales partent " +
                    "comme fiches personnelles (doublon possible de la base partagée).")
        }
        store.modifierEtat { it.copy(initialUploadDone = true, trackingEnabled = true, lastRevision = 0) }
        return synchroniser().let {
            it.copy(
                    conversions = it.conversions + (bilanCatalogue?.conversions?.size ?: 0),
                    catalogueVersion = it.catalogueVersion ?: bilanCatalogue?.version
            )
        }
    }

    /** Des modifications portaient sur la base partagée, sur des fiches de groupe : à relire du serveur. */
    private data class LectureSeule(val catalogue: Boolean, val groupe: Boolean)

    /**
     * Modifications locales de lignes partagées ou de groupe (lecture seule) : un aliment ou un
     * référentiel partagé modifié sera converti en fiche personnelle par l'application du catalogue
     * (forcée) ; toute autre est écartée (gardée dans SYNC_CONFLICTS) et la ligne sera remise dans
     * l'état du serveur.
     */
    private suspend fun classerModificationsEnLectureSeule(): LectureSeule {
        var catalogueForce = false
        var groupeForce = false
        for (m in store.attente(inclureBloquees = true)) {
            if (estDUnAncienEspace(m)) continue
            val racineTable = TablesSynchronisees.racineCatalogue(m.table) ?: continue
            val racine = CatalogueSync.racineDe(store, m.table, m.cle) ?: continue
            val meta = store.meta(racineTable.nom, CleSync.simple(racine.second)) ?: continue
            when (meta.portee) {
                TablesSynchronisees.PORTEE_PARTAGEE -> {
                    catalogueForce = true
                    if (racineTable.nom !in CatalogueSync.TABLES_CONVERTIBLES) ecarterLectureSeule(m)
                }
                TablesSynchronisees.PORTEE_GROUPE -> {
                    groupeForce = true
                    ecarterLectureSeule(m)
                }
            }
        }
        if (groupeForce) store.modifierEtat { it.copy(visibleFingerprint = null) }
        return LectureSeule(catalogueForce, groupeForce)
    }

    /**
     * Modification d'une ligne d'un espace quitté (ou rattachée à l'une d'elles, ou d'une fiche d'un
     * tel espace) : elle reste sur l'appareil et n'est jamais envoyée vers l'espace associé.
     * Retirée de la file (une ligne nouvelle reçoit la méta de son parent) ; true dans ce cas.
     */
    private suspend fun estDUnAncienEspace(m: ModificationLocale): Boolean {
        var table = m.table
        var cle = m.cle
        var origine: MetaLigne? = null
        while (true) {
            val meta = store.meta(table, cle)
            if (meta != null) {
                if (TablesSynchronisees.estAncienne(meta.portee)) origine = meta
                break
            }
            if (!TablesSynchronisees.estSynchronisee(table)) break
            val parent = store.lireLigne(table, cle)?.let { Fusion.parent(table, it) } ?: break
            table = parent.table
            cle = parent.cle
        }
        val ancienne = origine ?: return false
        store.appliquer {
            if (meta(m.table, m.cle) == null && lire(m.table, m.cle) != null) {
                ecrireMeta(MetaLigne(m.table, m.cle, ancienne.portee, workspaceId = ancienne.workspaceId))
            }
            retirerAttente(m.table, m.cle)
        }
        return true
    }

    /** Écarte la modification [m] d'une ligne en lecture seule : gardée dans SYNC_CONFLICTS, retirée de la file. */
    private suspend fun ecarterLectureSeule(
            m: ModificationLocale,
            motif: String = translate("sync.motif.lectureSeule")
    ) {
        val ligne = store.lireLigne(m.table, m.cle)
        store.appliquer {
            noterConflit(m.table, m.cle, TypeConflit.LECTURE_SEULE, "server", ligne, m.suppression, motif)
            retirerAttente(m.table, m.cle)
        }
    }

    /**
     * Télécharge et applique l'instantané si sa version a changé ([forcer] : même version). [serveur] :
     * état déjà lu.
     */
    private suspend fun mettreAJourCatalogue(
            initial: Boolean, forcer: Boolean, serveur: EtatServeur? = null
    ): CatalogueSync.Bilan? {
        val distante = (if (serveur != null) serveur.catalog else api.versionCatalogue()) ?: return null
        val etat = store.lireEtat()
        val aJour = etat.catalogVersion == distante.version && etat.catalogSha256 == distante.sha256
        if (aJour && !forcer) return null
        val fichier = "$dossierTemporaire/vetnutri-catalogue-${genUUID()}.json".toPath()
        try {
            api.telechargerInstantane(fichier)
            return catalogue.appliquer(fichier, initial, distante.sha256).also {
                AppLog.i(TAG, "Catalogue partagé v${it.version} appliqué : ${it.lignes} ligne(s), " +
                        "${it.conversions.size} conversion(s), ${it.supprimees} fiche(s) retirée(s), " +
                        "${it.echecs} échec(s).")
            }
        } finally {
            try {
                FileSystem.SYSTEM.delete(fichier, mustExist = false)
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                AppLog.w(TAG, "Fichier temporaire du catalogue non supprimé : ${e.message}")
            }
        }
    }

    /**
     * Remplace la copie locale des fiches de groupe lisibles par l'espace (liste + empreinte) ; faux si
     * rien n'a changé.
     */
    private suspend fun mettreAJourFichesDeGroupe(
            espace: String,
            forcer: Boolean,
            serveur: EtatServeur? = null
    ): Boolean {
        val etat = store.lireEtat()
        if (!forcer && serveur != null && serveur.groups == etat.visibleFingerprint) return false
        val reponse = api.fichesVisibles(espace, if (forcer) null else etat.visibleFingerprint)
        if (reponse.unchanged) return false
        val vues = HashMap<String, MutableSet<String>>()
        val echecs = store.appliquer {
            reponse.changes.count { c ->
                !tenter("Fiche de groupe non appliquée (${c.table})") { appliquerFicheDeGroupe(this, c, vues) }
            }
        }
        store.retirerDisparues(TablesSynchronisees.PORTEE_GROUPE, vues)
        // Une ligne non appliquée : l'empreinte n'est pas retenue, la liste est relue au passage suivant.
        store.modifierEtat { it.copy(visibleFingerprint = if (echecs == 0) reponse.fingerprint else null) }
        return echecs == 0 || etat.visibleFingerprint != null
    }

    /** Applique la ligne [c] d'une fiche de groupe ; [vues] : fiches retenues (table → identifiants). */
    private suspend fun appliquerFicheDeGroupe(
            e: EcritureLocale,
            c: ChangementRecu,
            vues: MutableMap<String, MutableSet<String>>
    ) {
        val def = TablesSynchronisees.table(c.table)?.takeIf { it.catalogue } ?: return
        val id = CatalogueSync.idRacine(def, c.row) ?: return
        if (def.parent == null) {
            // Fiche de l'espace ou partagée : jamais remplacée ; fiche d'un espace quitté visible par
            // un groupe : reprise comme fiche de groupe.
            val portee = e.meta(c.table, CleSync.simple(id))?.portee
            val aRemplacer = portee == null || portee == TablesSynchronisees.PORTEE_GROUPE ||
                    TablesSynchronisees.estAncienne(portee)
            if (!aRemplacer) return
            vues.getOrPut(c.table) { HashSet() } += id
            e.ecrireFicheEnLectureSeule(c.table, id, c.row, TablesSynchronisees.PORTEE_GROUPE, c.rowVersion, c.server)
        } else if (id in vues[def.parent.table].orEmpty()) {
            DoublonsSync.resoudre(e, c.table, c.row)
            e.ecrire(c.table, c.row)
        }
    }

    /** Modification prête à partir ; [unite] : lignes envoyées ensemble, [rang] : ordre d'envoi. */
    private class Preparee(
            val modification: ModificationLocale,
            val changement: ChangementEnvoye,
            val unite: String,
            val rang: Int
    )

    /**
     * Retire de la file les lignes identiques à leur dernière version du serveur : un enregistrement
     * réécrit toutes les lignes d'une fiche, même celles que l'utilisateur n'a pas touchées.
     */
    private suspend fun retirerInchangees() {
        var retirees = 0
        for (m in store.attente(inclureBloquees = true)) {
            if (m.suppression) continue
            val serveur = store.meta(m.table, m.cle)?.ligneServeur() ?: continue
            val ligne = store.lireLigne(m.table, m.cle) ?: continue
            if (Fusion.memeLigne(m.table, ligne, serveur) && store.retirerAttenteSiInchangee(m)) retirees++
        }
        if (retirees > 0) AppLog.i(TAG, "$retirees ligne(s) réécrite(s) sans changement : rien à envoyer.")
    }

    /** Envoie ce qui diffère du serveur, en plusieurs tours : un refus peut être levé par un autre envoi. */
    private suspend fun envoyer(espace: String): BilanSync {
        val issues = mutableListOf<Issue>()
        val reessais = HashMap<CleLigne, Pair<ModificationLocale, ErreurApi>>()
        refusParRole.clear()
        // Révision jusqu'où l'appareil a tout reçu ; null : envoi sans ce contrôle.
        var base: Long? = store.lireEtat().lastRevision
        var perimees = 0
        var tour = 1
        while (tour <= TOURS_MAX) {
            // Refus de rôle de ce passage : écartés à la fin, pas renvoyés aux tours suivants.
            val ecartees = refusParRole.mapTo(HashSet()) { it.first.modification.ligne }
            val preparees = preparer(store.attente().filter { it.ligne !in ecartees })
            if (preparees.isEmpty()) break
            var progres = false
            var aRecevoir = false
            var perimee = false
            for (lot in lots(preparees)) {
                store.noterEnvoi(
                        lot.associate { p -> p.modification.ligne to p.changement.row.takeIf { !p.changement.deleted } }
                )
                val reponse = try {
                    envoyerLot(espace, lot.map { it.changement }, base)
                } catch (e: ApiException) {
                    if (base == null || e.status != 409 || e.code !in CODES_A_RECEVOIR) throw e
                    // L'espace a changé pendant le passage : rien n'est écrit, recevoir puis renvoyer.
                    AppLog.i(TAG, "Envoi différé (${e.code}) : l'espace a changé, réception avant de renvoyer.")
                    perimee = true
                    break
                }
                store.oublierEnvoi()
                if (base != null) base = reponse.revision
                for (r in reponse.results) {
                    val p = lot.getOrNull(r.index) ?: continue
                    val issue = traiterResultat(
                            espace, p, r.copy(serverRow = r.serverRow?.signer(reponse.authors)), tour, reessais
                    )
                    issues += issue
                    if (issue == Issue.CONFLIT) aRecevoir = true
                    if (issue != Issue.A_REESSAYER) progres = true
                }
            }
            if (perimee || aRecevoir) {
                recevoir(espace)
                if (perimee) perimees++
                // D'autres écrivent sans arrêt : dernier recours, la version de chaque ligne protège encore.
                base = if (perimees >= REVISIONS_PERIMEES_MAX) null else store.lireEtat().lastRevision
            }
            if (perimee) continue // rien n'a été refusé : ce tour reste à faire
            if (!progres) break
            tour++
        }
        // Refus encore présents après les nouveaux essais : bloqués (pas de boucle d'un passage à l'autre).
        for ((m, erreur) in reessais.values) {
            AppLog.w(TAG, "Refus définitif de ce passage : ${m.table} ${m.cle} → ${erreur.code} : ${erreur.message}")
            if (store.bloquer(m, erreur.code, erreur.message.ifBlank { erreur.code })) issues += Issue.REFUSEE
        }
        ecarterRefusParRole()
        return BilanSync(
                envoyees = issues.count { it == Issue.APPLIQUEE },
                refusees = issues.count { it == Issue.REFUSEE },
                nouvellesVersions = issues.count { it == Issue.NOUVELLE_VERSION }
        )
    }

    /** Modifications refusées faute de droit d'écriture (rôle « lecture ») pendant [envoyer]. */
    private val refusParRole = mutableListOf<Pair<Preparee, String>>()

    /**
     * Rôle sans droit d'écriture dans l'espace : la modification locale est écartée (gardée dans
     * SYNC_CONFLICTS) et la ligne remise dans son dernier état serveur ; une ligne que le serveur
     * n'a jamais eue est retirée de l'appareil. L'appareil ne garde pas une version que le
     * serveur n'a pas.
     */
    private suspend fun ecarterRefusParRole() {
        if (refusParRole.isEmpty()) return
        val liste = refusParRole.toList()
        refusParRole.clear()
        store.appliquer {
            for ((p, message) in liste) {
                val m = p.modification
                noterConflit(m.table, m.cle, TypeConflit.LECTURE_SEULE, "server", lire(m.table, m.cle), m.suppression,
                        translate("sync.motif.role", message))
                retirerAttente(m.table, m.cle)
            }
            // Parents d'abord pour les remises en état, enfants d'abord pour les retraits.
            for ((p, _) in liste.sortedBy { it.first.rang }) {
                val m = p.modification
                val serveur = meta(m.table, m.cle)?.serverRowJson ?: continue
                tenter("Ligne non remise dans son état serveur (${m.table})") {
                    ecrire(m.table, Json.parseToJsonElement(serveur).jsonObject)
                }
            }
            for ((p, _) in liste.sortedByDescending { it.first.rang }) {
                val m = p.modification
                if (meta(m.table, m.cle)?.serverRowJson != null) continue
                tenter("Ligne refusée non retirée (${m.table})") { supprimer(m.table, m.cle) }
            }
        }
        store.nettoyerAttenteOrpheline()
    }

    /** Sort d'une modification envoyée. */
    private enum class Issue { APPLIQUEE, CONFLIT, REFUSEE, A_REESSAYER, NOUVELLE_VERSION, ECARTEE }

    /** Prépare les modifications : ligne actuelle, version de base, unité d'envoi. */
    private suspend fun preparer(modifications: List<ModificationLocale>): List<Preparee> {
        val liste = mutableListOf<Preparee>()
        for (m in modifications) {
            val def = TablesSynchronisees.table(m.table)
            if (def == null) {
                store.retirerAttenteSiInchangee(m)
                continue
            }
            val meta = store.meta(m.table, m.cle)
            // Ligne partagée ou de groupe : jamais envoyée (traitée par classerModificationsEnLectureSeule).
            if (meta != null && meta.portee != TablesSynchronisees.PORTEE_ESPACE) continue
            if (estDUnAncienEspace(m)) continue
            val ligne = if (m.suppression) null else store.lireLigne(m.table, m.cle)
            val connue = meta?.ligneServeur()
            if (ligne != null && connue != null && Fusion.memeLigne(m.table, ligne, connue)) {
                store.retirerAttenteSiInchangee(m) // réécrite sans changement
                continue
            }
            val changement = when {
                ligne != null -> ChangementEnvoye(m.table, ligne, meta?.rowVersion)
                meta?.rowVersion != null ->
                    ChangementEnvoye(m.table, ligneDeCle(def, m.cle), meta.rowVersion, deleted = true)
                else -> {
                    // Supprimée avant d'avoir été envoyée : rien à faire.
                    store.retirerAttenteSiInchangee(m)
                    continue
                }
            }
            val (unite, rang) = unite(def, m, ligne)
            liste += Preparee(m, changement, unite, rang)
        }
        return liste
    }

    /** Ligne réduite à sa clé, pour une suppression. */
    private fun ligneDeCle(def: TableSync, cle: String): JsonObject {
        val valeurs = CleSync.valeurs(cle)
        return JsonObject(def.cle.mapIndexed { i, nom ->
            nom to when (val v = valeurs.getOrNull(i)) {
                null -> JsonNull
                is Long -> JsonPrimitive(v)
                is Double -> JsonPrimitive(v)
                else -> JsonPrimitive(v.toString())
            }
        }.toMap())
    }

    /**
     * Unité d'envoi : une consultation et ses variables, une ration et ses lignes, une fiche et
     * ses lignes enfants partent ensemble. Rang : fiches du catalogue d'abord (les rations les
     * citent), puis données de l'espace dans l'ordre topologique.
     */
    private fun unite(def: TableSync, m: ModificationLocale, ligne: JsonObject?): Pair<String, Int> {
        val parent = def.parent
        val porteur = if (def.memeUnite && parent != null) {
            val id = ligne?.texte(parent.colonne)
                    ?: def.cle.indexOf(parent.colonne).takeIf { it >= 0 }?.let {
                        CleSync.valeurs(m.cle)[it]?.toString()
                    }
            if (id != null) CleLigne(parent.table, CleSync.simple(id)) else m.ligne
        } else m.ligne
        val table = TablesSynchronisees.requise(porteur.table)
        val rang = (if (table.catalogue) 0 else 100) + table.rang
        return "${porteur.table}|${porteur.cle}" to rang
    }

    /** Lots d'au plus [TAILLE_LOT] modifications et [OCTETS_LOT] octets, sans couper une unité. */
    private fun lots(preparees: List<Preparee>): List<List<Preparee>> {
        val creations = preparees.filter { !it.changement.deleted }.sortedWith(compareBy({ it.rang }, { it.unite }))
        val suppressions = preparees.filter { it.changement.deleted }.sortedWith(compareBy({ -it.rang }, { it.unite }))
        val lots = mutableListOf<List<Preparee>>()
        var courant = mutableListOf<Preparee>()
        var octets = 0
        fun fermer() {
            if (courant.isNotEmpty()) lots += courant
            courant = mutableListOf()
            octets = 0
        }
        for (unite in (creations + suppressions).groupBy { it.unite to it.changement.deleted }.values) {
            val taille = unite.sumOf { it.changement.row.toString().length + 64 }
            if (courant.size + unite.size > TAILLE_LOT || octets + taille > OCTETS_LOT) fermer()
            for (p in unite) {
                if (courant.size >= TAILLE_LOT) fermer()
                courant += p
            }
            octets += taille
        }
        fermer()
        return lots
    }

    /** Envoie un lot ; 503 : attend `Retry-After` puis renvoie le même lot ; 413 : le coupe en deux. */
    private suspend fun envoyerLot(espace: String, lot: List<ChangementEnvoye>, base: Long?): ReponseEnvoi {
        var essais = 0
        while (true) {
            try {
                return api.envoyer(espace, lot, base)
            } catch (e: ApiException) {
                if (e.status == 503 && essais < 2) {
                    essais++
                    delay(((e.retryAfterSeconds ?: 5).coerceIn(1, 60)) * 1000L)
                    continue
                }
                if (e.status == 413 && lot.size > 1) {
                    val moitie = lot.size / 2
                    val a = envoyerLot(espace, lot.subList(0, moitie), base)
                    val b = envoyerLot(espace, lot.subList(moitie, lot.size), base?.let { a.revision })
                    return ReponseEnvoi(
                            b.revision, a.results + b.results.map { it.copy(index = it.index + moitie) },
                            a.authors + b.authors
                    )
                }
                throw e
            }
        }
    }

    /** Suite donnée au sort [r] de la modification [p] au tour [tour] ; [reessais] : refus à retenter. */
    private suspend fun traiterResultat(
            espace: String,
            p: Preparee,
            r: ResultatEnvoi,
            tour: Int,
            reessais: MutableMap<CleLigne, Pair<ModificationLocale, ErreurApi>>
    ): Issue {
        val m = p.modification
        val c = p.changement
        val code = r.error?.code.orEmpty()
        val message = r.error?.message?.ifBlank { null } ?: code
        if (r.status != "applied") {
            AppLog.w(TAG, "Envoi (tour $tour) ${m.table} ${m.cle} ${if (c.deleted) "suppression" else "écriture"} " +
                    "base=${c.baseRowVersion} → ${r.status} $code : $message")
        }
        return when (r.status) {
            "applied" -> {
                reessais.remove(m.ligne)
                store.appliquer {
                    if (r.deleted || c.deleted) supprimerMeta(m.table, m.cle)
                    else ecrireMeta(MetaLigne(m.table, m.cle, TablesSynchronisees.PORTEE_ESPACE, r.rowVersion,
                            serverRowJson = c.row.toString()))
                }
                store.retirerAttenteSiInchangee(m)
                Issue.APPLIQUEE
            }
            "conflict" -> {
                val serveur = r.serverRow
                if (serveur == null) {
                    store.bloquer(m, "conflict", message)
                    Issue.REFUSEE
                } else {
                    // Version de base dépassée : la ligne du serveur est fusionnée comme une ligne reçue.
                    reception.recevoirLigne(serveur, m.cle)
                    Issue.CONFLIT
                }
            }
            else -> when {
                code == "row_missing" -> {
                    // Ligne absente du serveur (restauré ?) : renvoyée comme création.
                    store.appliquer { supprimerMeta(m.table, m.cle) }
                    Issue.A_REESSAYER
                }
                code in CODES_A_REESSAYER && tour < TOURS_MAX -> {
                    reessais[m.ligne] = m to (r.error ?: ErreurApi(code, message))
                    Issue.A_REESSAYER
                }
                code == ApiException.FICHE_CITEE -> nouvelleVersion(espace, m, message)
                code == "insufficient_role" || r.status == "forbidden" -> {
                    reessais.remove(m.ligne)
                    refusParRole += p to message
                    Issue.ECARTEE
                }
                r.status == "read_only" -> {
                    // Ligne devenue partagée (fiche publiée) : modification locale écartée.
                    ecarterLectureSeule(m, message)
                    store.modifierEtat { it.copy(catalogForceReload = true) }
                    Issue.ECARTEE
                }
                else -> {
                    store.bloquer(m, code.ifBlank { r.status }, message)
                    Issue.REFUSEE
                }
            }
        }
    }

    /**
     * Fiche personnelle versionnée citée : nouvelle version créée par le serveur avec le contenu
     * local, fiche d'origine remise dans son dernier état serveur.
     */
    private suspend fun nouvelleVersion(espace: String, m: ModificationLocale, message: String): Issue {
        val racine = CatalogueSync.racineDe(store, m.table, m.cle)
                ?: return Issue.REFUSEE.also { store.bloquer(m, ApiException.FICHE_CITEE, message) }
        val (table, id) = racine
        val famille = CatalogueSync.lireFamille(store, table, id)
                ?: return Issue.REFUSEE.also { store.bloquer(m, ApiException.FICHE_CITEE, message) }
        val reponse = try {
            api.nouvelleVersion(espace, table, id, contenuDeFiche(table, id, famille))
        } catch (e: ApiException) {
            if (e.authentificationRequise || e.versionDemandee != null || e.status >= 500) throw e
            store.bloquer(m, e.code, e.message ?: message)
            return Issue.REFUSEE
        }
        val enAttente = store.attente(inclureBloquees = true).filter {
            CatalogueSync.racineDe(store, it.table, it.cle) == racine
        }
        store.appliquer {
            for (a in enAttente) {
                val serveur = meta(a.table, a.cle)?.serverRowJson?.let { Json.parseToJsonElement(it).jsonObject }
                tenter("Restauration de ${a.table} impossible") {
                    if (serveur != null) ecrire(a.table, serveur) else supprimer(a.table, a.cle)
                }
                retirerAttente(a.table, a.cle)
            }
            noterConflit(
                    table, CleSync.simple(id), TypeConflit.NOUVELLE_VERSION, "server",
                    famille[table]?.firstOrNull(), false, reponse.id
            )
        }
        return Issue.NOUVELLE_VERSION
    }

    private companion object {
        const val TAG = "SyncEngine"
        const val TAILLE_LOT = 500
        const val OCTETS_LOT = 4 * 1024 * 1024
        const val TOURS_MAX = 4

        /** Envois différés acceptés dans un passage avant d'envoyer sans révision de base. */
        const val REVISIONS_PERIMEES_MAX = 5

        /** Refus d'un lot entier : l'appareil n'a pas tout reçu (ou le serveur a été restauré). */
        val CODES_A_RECEVOIR = setOf(ApiException.REVISION_PERIMEE, ApiException.REVISION_INCONNUE)

        /** Refus qu'un autre envoi du même passage peut lever (parent ou fiche citée envoyés plus tard). */
        val CODES_A_REESSAYER = setOf("parent_missing", "reference_missing", "still_referenced", "unique_violation")
    }
}
