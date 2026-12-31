package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Réception des lignes d'un espace, fusionnées avec les modifications faites ici et pas encore
 * envoyées. L'état de départ commun est la dernière version connue du serveur (SYNC_ROW_META) ;
 * aucune date n'intervient et rien n'est perdu ([Fusion]) :
 * - champs différents modifiés de chaque côté : les deux modifications sont gardées ;
 * - même champ modifié des deux côtés : la valeur du serveur reste en place, celle de l'appareil va
 *   dans SYNC_CONFLICTS et l'utilisateur choisit ;
 * - ration (ou recette) composée des deux côtés : les deux sont gardées côte à côte. Ses lignes reçues
 *   attendent (SYNC_INBOX) la fin de la réception : elle est comparée en entier ([trancherBlocs]) ;
 * - ligne supprimée d'un côté et modifiée de l'autre : la modification gagne (la fiche est remise
 *   avec ses lignes rattachées).
 */
internal class ReceptionSync(private val store: SyncLocalStore, private val api: SyncApiClient) {

    /** Lignes en attente après la réception (fusion, ligne remise) : un envoi suit dans le même passage. */
    var aRenvoyer = false
        private set

    /** Conflits notés pendant le passage. */
    var conflits = 0
        private set

    /** Fiches du catalogue reçues pendant le passage : les listes d'aliments et de référentiels sont à relire. */
    var catalogueRecu = false
        private set

    /** Début d'un passage ; [catalogueRecu] : la base partagée ou les fiches de groupe viennent de changer. */
    fun commencer(catalogueRecu: Boolean) {
        conflits = 0
        this.catalogueRecu = catalogueRecu
    }

    /**
     * Vrai si l'appareil a déjà tout reçu de l'espace et n'a aucune ligne reçue à réessayer. Tout ce
     * que le serveur a accepté de cet appareil est alors revenu : plus de réponse attendue.
     */
    suspend fun dejaAJour(serveur: EtatServeur?): Boolean {
        if (serveur == null || serveur.revision != store.lireEtat().lastRevision ||
                store.compterRecuesEnInstance() > 0) {
            return false
        }
        aRenvoyer = false
        store.oublierEnvoi()
        return true
    }

    /** Fusionne la ligne [c], que le serveur oppose à un envoi, comme une ligne reçue. */
    suspend fun recevoirLigne(c: ChangementRecu, cle: String) {
        store.appliquer { appliquerOuGarder(this, c, cle, ContexteReception(this, restauration = false)) }
    }

    /** Sort d'une ligne reçue. */
    private enum class Effet { APPLIQUEE, SANS_EFFET, EN_INSTANCE }

    /**
     * Ce qu'une page de réception retient des modifications faites ici. [restauration] : réception
     * complète après un 409 (serveur restauré d'une sauvegarde).
     */
    private inner class ContexteReception(private val e: EcritureLocale, val restauration: Boolean) {
        private val blocs = HashMap<CleLigne, Boolean>()
        private var suppressions: Map<CleLigne, List<CleLigne>>? = null

        /** Lignes supprimées ici et pas encore envoyées, par ration ou recette. */
        suspend fun suppressions(racine: CleLigne): List<CleLigne> {
            val connues = suppressions ?: e.suppressionsEnAttente().mapNotNull { m ->
                Fusion.racineDeBloc(m.table, m.cle, e.meta(m.table, m.cle)?.ligneServeur())?.let { it to m.ligne }
            }.groupBy({ it.first }, { it.second }).also { suppressions = it }
            return connues[racine].orEmpty()
        }

        /** Vrai si la ration (ou la recette) a une modification faite ici que le serveur n'a pas. */
        suspend fun blocModifie(racine: CleLigne): Boolean = blocs.getOrPut(racine) {
            suppressions(racine).isNotEmpty() || lignesDuBloc(e, racine).any { (k, l) -> modifieeIci(e, k, l) }
        }

        /** Des lignes ont été remises en place ou en attente : l'état des rations est à relire. */
        fun oublier() {
            blocs.clear()
            suppressions = null
        }
    }

    /**
     * Réception paginée depuis la dernière révision. Retourne le nombre de lignes appliquées.
     *
     * Une ligne qui ne peut pas être appliquée (parent reçu plus loin : le serveur trie par dernière
     * révision, un parent modifié après la création de ses enfants arrive après eux ; contrainte
     * locale) n'est jamais perdue : elle est gardée dans SYNC_INBOX et réessayée après chaque page
     * et à chaque passage, la révision peut donc avancer. Les lignes d'une ration modifiée ici y
     * attendent aussi, jusqu'à la dernière page ([trancherBlocs]).
     */
    suspend fun recevoir(espace: String): Int {
        var total = 0
        var reinitialisation: MutableSet<CleLigne>? = null
        aRenvoyer = false
        while (true) {
            val depuis = store.lireEtat().lastRevision
            val page = try {
                api.recevoir(espace, depuis, TAILLE_PAGE)
            } catch (e: ApiException) {
                if (e.status == 409 && e.code == ApiException.REVISION_INCONNUE && reinitialisation == null) {
                    AppLog.w(TAG, "Révision inconnue du serveur : réception complète.")
                    reinitialisation = HashSet()
                    store.modifierEtat { it.copy(lastRevision = 0) }
                    continue
                }
                throw e
            }
            val restauration = reinitialisation != null
            total += store.appliquer {
                var appliquees = 0
                val contexte = ContexteReception(this, restauration)
                for (c in page.changes) {
                    val def = TablesSynchronisees.table(c.table) ?: continue
                    val cle = CleSync.deLigne(def, c.row)
                    reinitialisation?.add(CleLigne(c.table, cle))
                    if (appliquerOuGarder(this, c.signer(page.authors), cle, contexte)) {
                        appliquees++
                        if (def.catalogue) catalogueRecu = true
                    }
                }
                appliquees + reprendreEnInstance(this, contexte)
            }
            store.modifierEtat { it.copy(lastRevision = page.nextSince) }
            if (!page.hasMore) break
        }
        reinitialisation?.let { renvoyerLignesInconnues(it) }
        total += trancherBlocs()
        // Tout ce que le serveur a accepté de cet appareil est revenu : plus de réponse attendue.
        store.oublierEnvoi()
        val restantes = store.compterRecuesEnInstance()
        if (restantes > 0) AppLog.w(TAG, "$restantes ligne(s) reçue(s) en attente d'application.")
        return total
    }

    /** Applique une ligne reçue, ou la garde dans SYNC_INBOX si elle échoue. True si appliquée. */
    private suspend fun appliquerOuGarder(
            e: EcritureLocale,
            c: ChangementRecu,
            cle: String,
            contexte: ContexteReception
    ): Boolean =
            try {
                val issue = e.essayer { appliquerChangement(this, c, cle, contexte) }
                // Appliquée, ou rendue inutile (écho) : une version plus ancienne gardée en instance
                // n'a plus lieu d'être.
                if (issue != Effet.EN_INSTANCE) e.retirerInstance(c.table, cle)
                issue == Effet.APPLIQUEE
            } catch (ex: Exception) {
                ex.rethrowIfCancellation()
                AppLog.w(
                        TAG,
                        "Ligne reçue gardée pour plus tard (${c.table} $cle, révision ${c.revision}) : ${ex.message}"
                )
                mettreEnInstance(e, c, cle, ex.message ?: ex::class.simpleName)
                false
            }

    private suspend fun mettreEnInstance(e: EcritureLocale, c: ChangementRecu, cle: String, motif: String?) =
            e.mettreEnInstance(c.table, cle, Json.encodeToString(ChangementRecu.serializer(), c), c.revision, motif)

    /** Ligne gardée telle que reçue ; null si elle est illisible (retirée). */
    private suspend fun lireInstance(e: EcritureLocale, r: RecueEnInstance): ChangementRecu? = try {
        Json.decodeFromString(ChangementRecu.serializer(), r.changeJson)
    } catch (ex: IllegalArgumentException) {
        AppLog.w(TAG, "Ligne gardée illisible (${r.table}) : ${ex.message}")
        e.retirerInstance(r.table, r.cle)
        null
    }

    /** Réessaie les lignes reçues gardées, jusqu'à ce que plus aucune ne passe. Retourne le nombre appliqué. */
    private suspend fun reprendreEnInstance(e: EcritureLocale, contexte: ContexteReception): Int {
        var total = 0
        while (true) {
            val enInstance = e.enInstance().filter { it.erreur != MOTIF_BLOC }.mapNotNull { r ->
                val c = lireInstance(e, r) ?: return@mapNotNull null
                val rang = TablesSynchronisees.table(c.table)?.rang ?: 0
                Triple(r, c, if (c.deleted) 1000 - rang else rang)
            }.sortedWith(compareBy({ it.third }, { it.first.revision ?: 0L }))
            if (enInstance.isEmpty()) return total
            var progres = false
            for ((r, c, _) in enInstance) {
                try {
                    val issue = e.essayer { appliquerChangement(this, c, r.cle, contexte) }
                    if (issue == Effet.APPLIQUEE) total++
                    if (issue != Effet.EN_INSTANCE) e.retirerInstance(r.table, r.cle)
                    progres = true
                } catch (ex: Exception) {
                    ex.rethrowIfCancellation()
                    AppLog.d(TAG, "Ligne gardée toujours non applicable (${r.table}) : ${ex.message}")
                }
            }
            if (!progres) return total
        }
    }

    /**
     * Après une réception complète forcée (serveur restauré) : les lignes que l'appareil croyait
     * sur le serveur mais qu'il n'a pas reçues sont renvoyées comme créations.
     */
    private suspend fun renvoyerLignesInconnues(vues: Set<CleLigne>) {
        val maintenant = maintenantMs()
        for (table in TablesSynchronisees.tables) {
            val manquantes = store.metas(TablesSynchronisees.PORTEE_ESPACE, table.nom).filter {
                CleLigne(table.nom, it.cle) !in vues
            }
            if (manquantes.isEmpty()) continue
            store.appliquer {
                for (meta in manquantes) {
                    supprimerMeta(meta.table, meta.cle)
                    if (lire(meta.table, meta.cle) != null) {
                        marquerAttente(meta.table, meta.cle, OperationSync.UPSERT, maintenant)
                    }
                }
            }
            aRenvoyer = true
        }
    }

    /** Vrai si la ligne a ici une modification que le serveur n'a pas (réécrite sans changement : non). */
    private suspend fun modifieeIci(e: EcritureLocale, k: CleLigne, ligne: JsonObject): Boolean {
        e.attente(k.table, k.cle) ?: return false
        val connue = e.meta(k.table, k.cle)?.ligneServeur() ?: return true
        return !Fusion.memeLigne(k.table, ligne, connue)
    }

    /** Ce que le serveur a de la ligne [c], qui devient l'état de départ commun. */
    private fun metaRecue(c: ChangementRecu, cle: String) =
            MetaLigne(
                    c.table, cle, TablesSynchronisees.PORTEE_ESPACE, c.rowVersion, c.server?.version,
                    c.server?.deprecated, c.server?.remplacePar, c.row.toString()
            )

    /** Note un conflit, avec l'auteur et la date de la version du serveur ([recue]). */
    private suspend fun noter(
            e: EcritureLocale,
            k: CleLigne,
            type: String,
            gardee: String,
            ecartee: JsonObject?,
            suppressionEcartee: Boolean,
            recue: ChangementRecu?,
            detail: String? = null,
            champs: List<String> = emptyList(),
            copie: String? = null
    ) {
        conflits++
        e.noterConflit(k.table, k.cle, type, gardee, ecartee, suppressionEcartee, detail, champs,
                recue?.auteur, DatesSync.millisecondes(recue?.updatedAt), copie)
    }

    /**
     * Applique une ligne reçue (dans un point de reprise : une exception annule ses écritures), en
     * la fusionnant avec une modification faite ici et pas encore envoyée.
     */
    private suspend fun appliquerChangement(
            e: EcritureLocale,
            c: ChangementRecu,
            cle: String,
            contexte: ContexteReception
    ): Effet {
        val def = TablesSynchronisees.table(c.table) ?: return Effet.SANS_EFFET
        e.provenance(c.auteur, DatesSync.millisecondes(c.updatedAt), c.rowVersion)
        if (contexte.restauration) return appliquerRestauration(e, c, cle)
        val k = CleLigne(c.table, cle)
        val connue = e.meta(c.table, cle)
        var enAttente = e.attente(c.table, cle)
        if (connue?.rowVersion != null && connue.rowVersion == c.rowVersion && c.movedToShared == null &&
                (enAttente != null || !c.deleted)) {
            return Effet.SANS_EFFET // écho d'un envoi de cet appareil, ou version déjà fusionnée
        }
        val locale = e.lire(c.table, cle)
        if (c.movedToShared != null) {
            // Fiche passée dans la base partagée, en lecture seule.
            if (enAttente != null) {
                noter(
                        e, k, TypeConflit.LECTURE_SEULE, "server", locale, enAttente.suppression, c,
                        translate("sync.motif.lectureSeule")
                )
                e.retirerAttente(c.table, cle)
            }
            DoublonsSync.resoudre(e, c.table, c.row)
            appliquerRecue(e, c, metaRecue(c, cle))
            return Effet.APPLIQUEE
        }
        Fusion.racineDeBloc(c.table, cle, c.row)?.let { racine ->
            if (contexte.blocModifie(racine)) {
                mettreEnInstance(e, c, cle, MOTIF_BLOC)
                return Effet.EN_INSTANCE
            }
        }
        // Envoyée par cet appareil, réponse jamais reçue : c'est le nouvel état de départ commun.
        val base = if (!c.deleted && e.envoyeeSansReponse(c.table, cle, c.row, false)) c.row else connue?.ligneServeur()

        if (enAttente != null && locale != null && base != null && Fusion.memeLigne(c.table, locale, base)) {
            e.retirerAttente(c.table, cle) // réécrite ici sans changement
            enAttente = null
        }
        if (enAttente != null && locale == null) {
            // Supprimée ici.
            if (c.deleted) {
                e.retirerAttente(c.table, cle)
                e.supprimerMeta(c.table, cle)
                return Effet.SANS_EFFET
            }
            if (base != null && Fusion.memeLigne(c.table, base, c.row)) {
                e.ecrireMeta(metaRecue(c, cle)) // pas modifiée ailleurs : la suppression partira
                return Effet.SANS_EFFET
            }
            remettre(e, k, c, contexte)
            e.retirerAttente(c.table, cle)
        } else if (c.deleted && locale != null) {
            // Lignes rattachées modifiées ici (consultation, ligne de ration…) ou fiche encore citée
            // par une ligne de l'appareil : la suppression ne les efface pas (cascade locale).
            val descendants = descendantsLocaux(e, k)
            val citee = def.catalogue && def.parent == null &&
                    CleSync.valeurs(cle).singleOrNull()?.let { e.estCitee(c.table, it.toString()) } == true
            val motif = when {
                enAttente != null -> translate("sync.motif.supprimeePendant")
                citee -> translate("sync.motif.citee")
                descendants.any { (d, l) -> modifieeIci(e, d, l) } ||
                        ligneRattacheeSupprimee(e, descendants.keys + k) ->
                    translate("sync.motif.lignesRattachees")
                else -> null
            }
            if (motif != null) {
                garderContreSuppression(e, c, k, motif, descendants.keys)
                contexte.oublier()
                return Effet.SANS_EFFET
            }
        } else if (enAttente != null && locale != null) {
            return fusionnerRecue(e, c, k, connue, base, locale)
        }
        if (!c.deleted) {
            remettreParent(e, c.table, c.row, c, contexte)
            DoublonsSync.resoudre(e, c.table, c.row)
        }
        appliquerRecue(e, c, metaRecue(c, cle))
        return Effet.APPLIQUEE
    }

    /** Modifiée ici et sur le serveur : champ par champ ; un champ modifié des deux côtés est à trancher. */
    private suspend fun fusionnerRecue(
            e: EcritureLocale,
            c: ChangementRecu,
            k: CleLigne,
            connue: MetaLigne?,
            base: JsonObject?,
            locale: JsonObject
    ): Effet {
        val (cible, champs) = Fusion.fusionnerLigne(k.table, base, locale, c.row)
        if (champs.isNotEmpty()) {
            val type = if (connue?.rowVersion == null) TypeConflit.ENVOI_INITIAL else TypeConflit.MODIFICATION
            noter(e, k, type, "server", locale, false, c, champs = champs)
        }
        if (!Fusion.memeLigne(k.table, cible, locale)) {
            DoublonsSync.resoudre(e, k.table, cible)
            e.ecrire(k.table, cible)
        }
        e.ecrireMeta(metaRecue(c, k.cle))
        if (Fusion.memeLigne(k.table, cible, c.row)) e.retirerAttente(k.table, k.cle)
        else renvoyer(e, k, OperationSync.UPSERT)
        return Effet.APPLIQUEE
    }

    /** Met la ligne dans la file : elle part dans le même passage. */
    private suspend fun renvoyer(e: EcritureLocale, k: CleLigne, op: String) {
        e.marquerAttente(k.table, k.cle, op, maintenantMs())
        aRenvoyer = true
    }

    /** Une ligne supprimée ici était rattachée à l'une de ces lignes (aliment retiré d'une ration…). */
    private suspend fun ligneRattacheeSupprimee(e: EcritureLocale, lignes: Set<CleLigne>): Boolean =
            e.suppressionsEnAttente().any { m ->
                e.meta(m.table, m.cle)?.ligneServeur()?.let { Fusion.parent(m.table, it) } in lignes
            }

    /**
     * Ligne reçue alors que sa fiche parente est supprimée ici (consultation ajoutée à un animal
     * supprimé) : la fiche parente est remise.
     */
    private suspend fun remettreParent(
            e: EcritureLocale,
            table: String,
            ligne: JsonObject,
            recue: ChangementRecu?,
            contexte: ContexteReception
    ) {
        val parent = Fusion.parent(table, ligne) ?: return
        if (e.lire(parent.table, parent.cle) == null) remettre(e, parent, recue, contexte)
    }

    /**
     * Supprimée ici, modifiée sur le serveur : la fiche est remise dans son dernier état serveur, avec
     * la fiche parente supprimée la plus haute et tout ce que la suppression avait emporté.
     */
    private suspend fun remettre(
            e: EcritureLocale,
            depart: CleLigne,
            recue: ChangementRecu?,
            contexte: ContexteReception
    ) {
        var haut: CleLigne? = null
        var courant: CleLigne? = depart
        while (courant != null && e.lire(courant.table, courant.cle) == null) {
            if (e.attente(courant.table, courant.cle)?.suppression != true) break
            val ligne = e.meta(courant.table, courant.cle)?.ligneServeur() ?: break
            haut = courant
            courant = Fusion.parent(courant.table, ligne)
        }
        haut ?: return
        val remises = hashSetOf(haut)
        for (m in e.suppressionsEnAttente()) {
            val k = m.ligne
            val ligne = e.meta(m.table, m.cle)?.ligneServeur() ?: continue
            if (k != haut && Fusion.parent(k.table, ligne) !in remises) continue
            remises += k
            DoublonsSync.resoudre(e, k.table, ligne)
            e.ecrire(k.table, ligne)
            e.retirerAttente(k.table, k.cle)
        }
        noter(e, haut, TypeConflit.SUPPRESSION, "server", null, true, recue)
        contexte.oublier()
    }

    /**
     * Réception complète d'un serveur restauré d'une sauvegarde : son retour en arrière n'est pas une
     * modification à fusionner. Une version reçue plus ancienne que celle que l'appareil connaît ne
     * remplace pas la ligne locale, qui est renvoyée avec la version restaurée comme base.
     */
    private suspend fun appliquerRestauration(e: EcritureLocale, c: ChangementRecu, cle: String): Effet {
        val k = CleLigne(c.table, cle)
        val meta = metaRecue(c, cle)
        val enAttente = e.attente(c.table, cle)
        val connue = e.meta(c.table, cle)
        val versionConnue = connue?.rowVersion
        val locale = e.lire(c.table, cle)
        if (enAttente != null) {
            if (versionConnue != null && versionConnue == c.rowVersion) return Effet.SANS_EFFET
            if (c.deleted && locale != null) {
                garderContreSuppression(e, c, k, translate("sync.motif.supprimeePendant"), descendantsLocaux(e, k).keys)
            } else {
                noter(
                        e, k, TypeConflit.MODIFICATION, "local", c.row, c.deleted, c,
                        translate("sync.motif.recuePendant")
                )
                e.ecrireMeta(meta)
            }
            aRenvoyer = true
            return Effet.SANS_EFFET
        }
        val memeVersion =
                !c.deleted && c.movedToShared == null && versionConnue != null && versionConnue == c.rowVersion
        if (memeVersion && connue.ligneServeur()?.let { Fusion.memeLigne(c.table, it, c.row) } == true) {
            return Effet.SANS_EFFET
        }
        if (versionConnue != null && locale != null) {
            val versionRecue = c.rowVersion
            if (versionRecue != null && versionRecue < versionConnue) {
                noter(e, k, TypeConflit.MODIFICATION, "local", if (c.deleted) null else c.row, c.deleted, c,
                        translate("sync.motif.restaureLocal"))
                e.ecrireMeta(if (c.deleted) meta.copy(serverRowJson = null) else meta)
                renvoyer(e, k, OperationSync.UPSERT)
                return Effet.SANS_EFFET
            }
            if (c.deleted || !Fusion.memeLigne(c.table, locale, c.row)) {
                noter(
                        e, k, TypeConflit.MODIFICATION, "server", locale, false, c,
                        translate("sync.motif.restaureServeur")
                )
            }
        }
        if (c.deleted && locale != null) {
            val descendants = descendantsLocaux(e, k)
            if (descendants.any { (d, l) -> modifieeIci(e, d, l) }) {
                garderContreSuppression(e, c, k, translate("sync.motif.lignesRattachees"), descendants.keys)
                return Effet.SANS_EFFET
            }
        }
        if (!c.deleted) DoublonsSync.resoudre(e, c.table, c.row)
        appliquerRecue(e, c, meta)
        return Effet.APPLIQUEE
    }

    /**
     * La modification l'emporte sur la suppression : la ligne (et ses lignes rattachées) reste sur
     * l'appareil et repart vers le serveur, base = la version supprimée (le serveur la restaure).
     */
    private suspend fun garderContreSuppression(
            e: EcritureLocale,
            c: ChangementRecu,
            k: CleLigne,
            detail: String,
            rattachees: Set<CleLigne>
    ) {
        // Ligne remise en attente avec sa fiche parente : sa suppression a déjà été signalée.
        val signalee = e.meta(k.table, k.cle)?.let { it.rowVersion != null && it.serverRowJson == null } == true
        if (!signalee) noter(e, k, TypeConflit.SUPPRESSION, "local", null, true, c, detail)
        // Sans ligne serveur connue : elle repart même si rien n'y a changé ici.
        e.ecrireMeta(metaRecue(c, k.cle).copy(serverRowJson = null))
        renvoyer(e, k, OperationSync.UPSERT)
        for (r in rattachees) {
            val meta = e.meta(r.table, r.cle)
            if (meta?.portee == TablesSynchronisees.PORTEE_ESPACE && meta.serverRowJson != null) {
                e.ecrireMeta(meta.copy(serverRowJson = null))
            }
            renvoyer(e, r, OperationSync.UPSERT)
        }
    }

    /** Lignes locales rattachées à la ligne (liens d'appartenance, récursivement), parents d'abord. */
    private suspend fun descendantsLocaux(e: EcritureLocale, k: CleLigne): Lignes {
        val resultat = LinkedHashMap<CleLigne, JsonObject>()
        val id = CleSync.valeurs(k.cle).singleOrNull()?.toString() ?: return resultat
        for (enfant in TablesSynchronisees.enfants(k.table)) {
            for (l in e.lireEnfants(enfant.nom, enfant.parent!!.colonne, id)) {
                val cle = CleLigne(enfant.nom, CleSync.deLigne(enfant, l))
                resultat[cle] = l
                resultat += descendantsLocaux(e, cle)
            }
        }
        return resultat
    }

    /** Écrit (ou supprime) une ligne du serveur dans la base locale et met sa méta à jour. */
    private suspend fun appliquerRecue(e: EcritureLocale, c: ChangementRecu, meta: MetaLigne) {
        if (c.deleted) {
            e.supprimer(c.table, meta.cle)
            e.supprimerMeta(c.table, meta.cle)
            return
        }
        e.ecrire(c.table, c.row)
        val def = TablesSynchronisees.requise(c.table)
        if (c.movedToShared != null) {
            // Fiche passée dans la base partagée : lecture seule, retrouvée dans l'instantané.
            if (def.catalogue && def.parent == null) {
                e.ecrireMeta(
                        meta.copy(portee = TablesSynchronisees.PORTEE_PARTAGEE, rowVersion = null, serverRowJson = null)
                )
            } else {
                e.supprimerMeta(c.table, meta.cle)
            }
            return
        }
        e.ecrireMeta(meta)
    }

    /** Lignes d'une ration (ou d'une recette) sur l'appareil. */
    private suspend fun lignesDuBloc(e: EcritureLocale, racine: CleLigne): Lignes {
        val principale = e.lire(racine.table, racine.cle)?.let { mapOf(racine to it) }.orEmpty()
        val id = CleSync.valeurs(racine.cle).singleOrNull()?.toString() ?: return principale
        return principale + e.lignesDuBloc(racine.table, id)
    }

    /**
     * Rations dont des lignes ont été reçues alors qu'elles sont modifiées ici : comparées en entier,
     * une fois tout reçu. Une ration qui n'a pas pu être tranchée reste en instance.
     */
    private suspend fun trancherBlocs(): Int = store.appliquer {
        var total = 0
        val recues = enInstance().filter { it.erreur == MOTIF_BLOC }
                .mapNotNull { r -> lireInstance(this, r)?.let { CleLigne(r.table, r.cle) to it } }
                .groupBy { (k, c) -> Fusion.racineDeBloc(k.table, k.cle, c.row) }
        for ((racine, lignes) in recues) {
            racine ?: continue
            if (tenter("Ration gardée pour plus tard (${racine.cle})") { trancherBloc(this, racine, lignes.toMap()) }) {
                total += lignes.size
            }
        }
        total
    }

    /**
     * Fusionne la ration [racine], lignes [recues] comprises, puis note ce que le serveur a et ce qu'il
     * reste à lui envoyer.
     */
    private suspend fun trancherBloc(e: EcritureLocale, racine: CleLigne, recues: Map<CleLigne, ChangementRecu>) {
        val contexte = ContexteReception(e, restauration = false)
        val derniere = recues.values.maxByOrNull { it.revision ?: 0L }
        e.provenance(derniere?.auteur, DatesSync.millisecondes(derniere?.updatedAt), null)
        // Consultation (ou animal) supprimée ici avec la ration : elle est remise d'abord, avec tout ce
        // que la suppression avait emporté, et la ration avec elle.
        if (recues[racine]?.deleted != true) {
            (recues[racine]?.row ?: e.meta(racine.table, racine.cle)?.ligneServeur())
                    ?.let { remettreParent(e, racine.table, it, derniere, contexte) }
        }
        val locale = lignesDuBloc(e, racine)
        val metas = LinkedHashMap<CleLigne, MetaLigne>()
        for (k in locale.keys + contexte.suppressions(racine) + recues.keys) {
            e.meta(k.table, k.cle)?.takeIf { it.portee == TablesSynchronisees.PORTEE_ESPACE }?.let { metas[k] = it }
        }
        val base = LinkedHashMap<CleLigne, JsonObject>()
        for ((k, m) in metas) m.ligneServeur()?.let { base[k] = it }
        val serveur = LinkedHashMap(base)
        for ((k, c) in recues) {
            if (c.deleted) serveur.remove(k) else serveur[k] = c.row
            if (e.envoyeeSansReponse(k.table, k.cle, c.row, c.deleted)) {
                if (c.deleted) base.remove(k) else base[k] = c.row
            }
        }
        val consultation = locale[racine]?.let { Fusion.parent(racine.table, it) }?.let {
            CleSync.valeurs(it.cle).single().toString()
        }
        val rations = consultation?.let { e.lireEnfants("RATIONS", "idConsult", it) }.orEmpty()
        val (cible, conflits) = Fusion.fusionner(base, locale, serveur, copieDeRation(rations))

        // Écriture : lignes retirées (les plus basses d'abord), puis la ration et ses lignes.
        val rang = { k: CleLigne -> TablesSynchronisees.requise(k.table).rang }
        val presentes = lignesDuBloc(e, racine)
        for (k in presentes.keys.filter { it !in cible }.sortedByDescending(rang)) e.supprimer(k.table, k.cle)
        for ((k, l) in cible.entries.sortedBy { rang(it.key) }) {
            if (presentes[k]?.let { Fusion.memeLigne(k.table, it, l) } != true) e.ecrire(k.table, l)
        }
        // Suivi : ce que le serveur a, et ce qu'il reste à lui envoyer.
        for (k in metas.keys + recues.keys + locale.keys + cible.keys) {
            val voulue = cible[k]
            val surLeServeur = serveur[k]
            val version = recues[k]?.rowVersion ?: metas[k]?.rowVersion
            if (version != null && (surLeServeur != null || voulue != null)) {
                e.ecrireMeta(
                        MetaLigne(
                                k.table, k.cle, TablesSynchronisees.PORTEE_ESPACE, version,
                                serverRowJson = surLeServeur?.toString()
                        )
                )
            } else {
                e.supprimerMeta(k.table, k.cle)
            }
            when {
                voulue == null && surLeServeur == null -> e.retirerAttente(k.table, k.cle)
                voulue == null -> renvoyer(e, k, OperationSync.DELETE)
                surLeServeur != null && Fusion.memeLigne(k.table, voulue, surLeServeur) ->
                    e.retirerAttente(k.table, k.cle)
                else -> renvoyer(e, k, OperationSync.UPSERT)
            }
        }
        for (f in conflits) {
            val type = if (f.type == TypeConflit.MODIFICATION && f.ligne !in base) TypeConflit.ENVOI_INITIAL else f.type
            noter(
                    e, f.ligne, type, f.gardee, f.ecartee, f.suppressionEcartee, derniere, champs = f.champs,
                    copie = f.copie
            )
        }
        for (k in recues.keys) e.retirerInstance(k.table, k.cle)
    }

    private companion object {
        const val TAG = "ReceptionSync"
        const val TAILLE_PAGE = 500

        /** Motif, dans SYNC_INBOX, d'une ligne d'une ration modifiée ici ([trancherBlocs]). */
        const val MOTIF_BLOC = "bloc_modifie_ici"
    }
}

/** Dernière version de la ligne sur le serveur ; null : inconnue, ou ligne supprimée du serveur. */
internal fun MetaLigne.ligneServeur(): JsonObject? {
    val texte = serverRowJson?.takeIf { portee == TablesSynchronisees.PORTEE_ESPACE } ?: return null
    return try {
        Json.parseToJsonElement(texte).jsonObject
    } catch (e: IllegalArgumentException) {
        AppLog.d("Synchronisation", "Version connue illisible ($table) : ${e.message}")
        null
    }
}
