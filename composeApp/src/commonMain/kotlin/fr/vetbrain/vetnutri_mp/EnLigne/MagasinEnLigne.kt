package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.ChangementEnvoye
import fr.vetbrain.vetnutri_mp.Sync.ChangementRecu
import fr.vetbrain.vetnutri_mp.Sync.CleLigne
import fr.vetbrain.vetnutri_mp.Sync.CleSync
import fr.vetbrain.vetnutri_mp.Sync.DatesSync
import fr.vetbrain.vetnutri_mp.Sync.EtatServeur
import fr.vetbrain.vetnutri_mp.Sync.InfosServeur
import fr.vetbrain.vetnutri_mp.Sync.Lignes
import fr.vetbrain.vetnutri_mp.Sync.ReseauException
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Sync.TablesSynchronisees
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject

/**
 * Ligne d'un espace telle que le serveur l'a renvoyée, et sa version (pour l'envoi suivant).
 * [server] : colonnes serveur d'une fiche versionnée (version, dépréciée, remplacée par).
 */
data class LigneEnLigne(
        val row: JsonObject,
        val rowVersion: Long?,
        val server: InfosServeur? = null,
        /** Compte qui a écrit cette version et sa date ; null : inconnus. */
        val auteur: String? = null,
        val date: Long? = null
)

/** Ligne vue supprimée : version et révision de la suppression, et la [ligne] telle qu'elle était. */
class SuppressionEnLigne(
        val version: Long?,
        val revision: Long?,
        val ligne: JsonObject?,
        val auteur: String?,
        val date: Long?
)

/**
 * Modification à envoyer : ligne complète (création, mise à jour) ou clé seule ([supprimer]).
 *
 * [versionDeBase] : version sur laquelle la saisie a été faite (lue à l'ouverture de la fiche),
 * null pour une création ; le serveur répond par un conflit si la ligne a changé depuis. Ce n'est
 * jamais la version connue au moment de l'envoi, qui a pu être relue entre-temps : la saisie
 * écraserait alors sans conflit ce qui a été écrit ailleurs.
 */
data class ModificationEnLigne(
        val table: String,
        val row: JsonObject,
        val versionDeBase: Long?,
        val supprimer: Boolean = false
) {
    val cle: CleLigne get() = CleLigne(table, CleSync.deLigne(table, row))
}

/**
 * Modification refusée parce que la ligne a changé sur le serveur ; la version du serveur a été
 * relue. [modifications] : celles en conflit. L'envoi étant tout ou rien, rien n'a été enregistré.
 */
class ConflitEnLigneException(
        message: String,
        val modifications: List<ModificationEnLigne> = emptyList()
) : SyncException(message)

/** Modification refusée par le serveur ([code] de l'API, par exemple `versioned_row_in_use`). */
class RefusEnLigneException(
        val code: String?,
        message: String,
        val modification: ModificationEnLigne?
) : SyncException(message)

/**
 * Données d'un espace, en mémoire seulement (version web : rien n'est écrit sur le poste).
 *
 * [charger] lit tout l'espace (`GET …/sync?since=0`, pages successives) ; [enregistrer] envoie
 * aussitôt les modifications (`POST …/sync`), puis relit les révisions nouvelles (la sienne
 * comprise : cascades, versions des lignes). Une modification refusée lève une [SyncException]
 * dont le message est destiné à l'utilisateur ; la ligne du serveur a alors été relue.
 */
class MagasinEnLigne(val transport: TransportEspace) {

    private val verrou = Mutex()
    private val tables = mutableMapOf<String, LinkedHashMap<String, LigneEnLigne>>()

    /** Fiches de groupe visibles par l'espace (lecture seule), lues par `…/catalog/visible`. */
    private val groupe = mutableMapOf<String, LinkedHashMap<String, LigneEnLigne>>()
    private var empreinteGroupe: String? = null

    /** Clés vues supprimées depuis le chargement (une fiche ouverte avant ne doit pas les recréer). */
    private val supprimees = mutableMapOf<String, MutableMap<String, SuppressionEnLigne>>()

    /**
     * Fiches des patients : versions remplacées depuis le chargement. Une saisie ouverte avant est
     * fusionnée à partir de la version qu'elle avait sous les yeux ([BaseEnLigne.enregistrerFiche]).
     */
    private val anciennes = HashMap<CleLigne, LinkedHashMap<Long, JsonObject>>()

    /** Révision jusqu'où l'espace a été lu. */
    var revision = 0L
        private set

    /** Un envoi a échoué sur le réseau : il a pu être appliqué, l'espace est relu avant le suivant. */
    private var aRelire = false

    /** Espace chargé (null avant [charger]). */
    var espace: String? = null
        private set

    private val _version = MutableStateFlow(0L)

    /** Change à chaque modification des données en mémoire. */
    val version: StateFlow<Long> = _version.asStateFlow()

    /** Tables touchées depuis la dernière [version] publiée. */
    private val modifiees = HashSet<String>()
    private val versionsDesTables = HashMap<String, Long>()

    /** [version] où [table] a changé pour la dernière fois : un envoi n'en touche souvent que quelques-unes. */
    fun versionDe(table: String): Long = versionsDesTables[table] ?: 0L

    private fun publier() {
        val suivante = _version.value + 1
        modifiees.forEach { versionsDesTables[it] = suivante }
        modifiees.clear()
        _version.value = suivante
    }

    /** Lit tout l'espace [espaceId] à la place de celui en mémoire. */
    suspend fun charger(espaceId: String) = verrou.withLock {
        effacer()
        espace = espaceId
        autrePosteActif = null
        recevoirDepuis(espaceId, 0L)
        lireGroupe(espaceId)
        publier()
    }

    /** Fiches de groupe : une panne n'empêche pas d'ouvrir l'espace (elles restent celles déjà lues). */
    private suspend fun lireGroupe(id: String) {
        val reponse = try {
            transport.fichesVisibles(id, empreinteGroupe)
        } catch (e: SyncException) {
            if (e is ApiException && e.authentificationRequise) throw e
            AppLog.w("MagasinEnLigne", "Fiches de groupe non lues : ${e.message}")
            return
        }
        if (reponse.unchanged) return
        modifiees += groupe.keys
        groupe.clear()
        for (c in reponse.changes) {
            if (c.deleted || !TablesSynchronisees.estSynchronisee(c.table)) continue
            modifiees += c.table
            groupe.getOrPut(c.table) { LinkedHashMap() }[CleSync.deLigne(c.table, c.row)] =
                    LigneEnLigne(c.row, c.rowVersion, c.server)
        }
        empreinteGroupe = reponse.fingerprint
    }

    /** Lignes des fiches de groupe de [table] (lecture seule). */
    fun lignesGroupe(table: String): Collection<LigneEnLigne> = groupe[table]?.values.orEmpty()

    fun ligneGroupe(table: String, cle: String): LigneEnLigne? = groupe[table]?.get(cle)

    /** Toutes les lignes vivantes de [table] avec leur version. */
    fun lignesAvecVersion(table: String): Collection<LigneEnLigne> = tables[table]?.values.orEmpty()

    /** Oublie l'espace et ses données (déconnexion, session perdue). */
    suspend fun vider() = verrou.withLock {
        effacer()
        espace = null
        publier()
    }

    private fun effacer() {
        modifiees += tables.keys + groupe.keys
        tables.clear()
        groupe.clear()
        empreinteGroupe = null
        supprimees.clear()
        anciennes.clear()
        revision = 0L
        aRelire = false
    }

    /** Relit les révisions nouvelles de l'espace (changements faits ailleurs). */
    suspend fun rafraichir() {
        relire(toujoursSignaler = true)
    }

    /**
     * Réception régulière : comme [rafraichir], mais [version] ne change que si quelque chose est
     * arrivé (les écrans ne se rechargent pas pour rien). Vrai si c'est le cas.
     */
    suspend fun recevoirNouveautes(): Boolean = relire(toujoursSignaler = false)

    private suspend fun relire(toujoursSignaler: Boolean): Boolean = verrou.withLock {
        val id = espace ?: return@withLock false
        // Le plus souvent rien n'a changé ailleurs : cette demande évite alors les trois suivantes.
        val serveur = transport.etat(id)
        autrePosteActif = serveur?.othersActive
        val empreinte = empreinteGroupe
        val recues = if (serveur?.revision == revision) false else recevoirDepuis(id, revision)
        if (serveur == null || serveur.groups != empreinteGroupe) lireGroupe(id)
        val cataloguePublie = apresRafraichissement?.invoke(serveur) == true
        val nouveau = recues || empreinte != empreinteGroupe || cataloguePublie
        if (nouveau || toujoursSignaler) publier()
        nouveau
    }

    /**
     * Appelé à chaque [rafraichir], avant que les listes relisent, avec l'état lu du serveur (null :
     * inconnu) : [BaseEnLigne] y relit la base partagée quand une nouvelle version a été publiée
     * (vrai : son contenu a changé).
     */
    var apresRafraichissement: (suspend (EtatServeur?) -> Boolean)? = null

    /** Quelqu'un d'autre travaille dans l'espace, à la dernière relecture ; null : le serveur ne le dit pas. */
    var autrePosteActif: Boolean? = null
        private set

    /** Lignes vivantes de [table]. */
    fun lignes(table: String): List<JsonObject> = tables[table]?.values?.map { it.row }.orEmpty()

    fun ligne(table: String, cle: String): LigneEnLigne? = tables[table]?.get(cle)

    /** Vrai si la ligne [cle] de [table] a été vue supprimée depuis le chargement de l'espace. */
    fun estSupprimee(table: String, cle: String): Boolean = supprimees[table]?.containsKey(cle) == true

    /** Version de la ligne supprimée [cle] (base d'une restauration), null si inconnue. */
    fun versionSupprimee(table: String, cle: String): Long? = supprimees[table]?.get(cle)?.version

    fun suppression(k: CleLigne): SuppressionEnLigne? = supprimees[k.table]?.get(k.cle)

    /** Contenu de la ligne à la version [version] ; null si elle n'a pas été lue par cette page. */
    fun ligneALaVersion(k: CleLigne, version: Long): JsonObject? =
            ligne(k.table, k.cle)?.takeIf { it.rowVersion == version }?.row ?: anciennes[k]?.get(version)

    /** Lignes de fiches de patients supprimées en même temps que [k] (elle comprise). */
    fun supprimeesAvec(k: CleLigne): Lignes {
        val reference = suppression(k) ?: return emptyMap()
        val lignes = LinkedHashMap<CleLigne, JsonObject>()
        for (table in TablesSynchronisees.fichesPatients) for ((cle, s) in supprimees[table].orEmpty()) {
            val ligne = s.ligne ?: continue
            // Une grande fiche part en plusieurs envois, à quelques secondes d'intervalle.
            val ensemble = s.revision == reference.revision ||
                    s.date != null && reference.date != null && abs(s.date - reference.date) <= ENVOIS_GROUPES_MS
            if (ensemble) lignes[CleLigne(table, cle)] = ligne
        }
        return lignes
    }

    /**
     * Envoie [modifications] en un seul `POST …/sync`, tout ou rien (`atomic`) ; rend, pour chacune,
     * la version que le serveur lui a donnée (null pour une suppression ou une ligne inchangée sans
     * version). Un refus ou un conflit sur une ligne annule tout l'envoi : rien n'est enregistré.
     *
     * [revisionDeBase] : ce qui est envoyé a été préparé sur l'espace tel qu'il était à cette
     * révision. S'il a changé depuis, même sur d'autres lignes, il est relu et l'envoi est refusé
     * par un [ConflitEnLigneException] sans modification en cause : deux personnes qui changent en
     * même temps deux aliments d'une même ration n'obtiennent pas un mélange des deux.
     */
    suspend fun enregistrer(modifications: List<ModificationEnLigne>, revisionDeBase: Long? = null): List<Long?> {
        if (modifications.isEmpty()) return emptyList()
        return verrou.withLock {
            val id = espace ?: throw SyncException(translate("enLigne.aucunEspace"))
            if (aRelire) {
                recevoirDepuis(id, revision)
                aRelire = false
                publier()
            }
            val changements = modifications.map { m -> ChangementEnvoye(m.table, m.row, m.versionDeBase, m.supprimer) }
            val reponse = try {
                transport.envoyer(id, changements, revisionDeBase)
            } catch (e: ApiException) {
                val perimee = e.code == ApiException.REVISION_PERIMEE || e.code == ApiException.REVISION_INCONNUE
                if (revisionDeBase == null || !perimee) throw e
                recevoirDepuis(id, revision)
                publier()
                throw ConflitEnLigneException(translate("web.enregistrement.conflit"))
            } catch (e: ReseauException) {
                // Réponse perdue : l'envoi a pu être appliqué. Un nouvel essai renvoie les mêmes
                // lignes (mêmes identifiants) : le serveur répond « inchangé » au lieu de doubler.
                aRelire = true
                throw e
            }
            val refus = reponse.results.filter { it.status != STATUT_APPLIQUE }
            recevoirDepuis(id, revision)
            publier()
            if (refus.isNotEmpty()) {
                // Envoi tout ou rien : les modifications annulées avec le lot (`not_applied`) ne
                // sont pas la cause du refus.
                val causes = refus.filter { it.status != STATUT_NON_APPLIQUE }.ifEmpty { refus }
                val conflits = causes.filter { it.status == STATUT_CONFLIT }
                if (conflits.isNotEmpty()) {
                    throw ConflitEnLigneException(
                            translate("web.enregistrement.conflit"),
                            conflits.mapNotNull { modifications.getOrNull(it.index) }
                    )
                }
                val premier = causes.first()
                throw RefusEnLigneException(
                        premier.error?.code,
                        premier.error?.message?.takeIf { it.isNotBlank() } ?: translate("enLigne.refus"),
                        modifications.getOrNull(premier.index)
                )
            }
            val versions = arrayOfNulls<Long>(modifications.size)
            for (r in reponse.results) if (r.index in versions.indices) versions[r.index] = r.rowVersion
            versions.toList()
        }
    }

    /** Vrai si des lignes ont été reçues. */
    private suspend fun recevoirDepuis(id: String, depuis: Long): Boolean {
        var curseur = depuis
        var recues = false
        while (true) {
            val page = try {
                transport.recevoir(id, curseur)
            } catch (e: ApiException) {
                if (e.code != ApiException.REVISION_INCONNUE || curseur == 0L) throw e
                // Le serveur ne connaît pas cette révision (restauration) : tout relire.
                modifiees += tables.keys
                tables.clear()
                supprimees.clear()
                anciennes.clear()
                curseur = 0L
                recues = true
                continue
            }
            if (page.changes.isNotEmpty()) recues = true
            page.changes.forEach { appliquer(it.signer(page.authors)) }
            curseur = page.nextSince
            revision = page.nextSince
            if (!page.hasMore) break
        }
        return recues
    }

    private fun appliquer(c: ChangementRecu) {
        if (!TablesSynchronisees.estSynchronisee(c.table)) return
        modifiees += c.table
        val cle = CleSync.deLigne(c.table, c.row)
        val table = tables.getOrPut(c.table) { LinkedHashMap() }
        val patient = c.table in TablesSynchronisees.fichesPatients
        val avant = table[cle]
        if (patient && avant?.rowVersion != null && avant.rowVersion != c.rowVersion) {
            val versions = anciennes.getOrPut(CleLigne(c.table, cle)) { LinkedHashMap() }
            versions[avant.rowVersion] = avant.row
            if (versions.size > VERSIONS_GARDEES) versions.remove(versions.keys.first())
        }
        val date = c.updatedAt?.let { DatesSync.millisecondes(it) }
        if (c.deleted) {
            table.remove(cle)
            supprimees.getOrPut(c.table) { mutableMapOf() }[cle] =
                    SuppressionEnLigne(c.rowVersion, c.revision, avant?.row.takeIf { patient }, c.auteur, date)
        } else {
            table[cle] = LigneEnLigne(c.row, c.rowVersion, c.server, c.auteur, date)
            supprimees[c.table]?.remove(cle)
        }
    }

    companion object {
        const val STATUT_APPLIQUE = "applied"

        /** Modification annulée avec le reste d'un envoi tout ou rien refusé ailleurs. */
        const val STATUT_NON_APPLIQUE = "not_applied"

        private const val STATUT_CONFLIT = "conflict"

        /** Anciennes versions gardées par ligne. */
        private const val VERSIONS_GARDEES = 50

        /** Suppressions de moins de cinq minutes d'écart : celles d'une même fiche. */
        private const val ENVOIS_GROUPES_MS = 300_000L
    }
}
