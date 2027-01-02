package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Data.LignesFiche
import fr.vetbrain.vetnutri_mp.DataBase.NutrientValueEntity
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import fr.vetbrain.vetnutri_mp.Sync.CleLigne
import fr.vetbrain.vetnutri_mp.Sync.CleSync
import fr.vetbrain.vetnutri_mp.Sync.ConflitFusion
import fr.vetbrain.vetnutri_mp.Sync.ConflitSync
import fr.vetbrain.vetnutri_mp.Sync.Fusion
import fr.vetbrain.vetnutri_mp.Sync.InfosServeur
import fr.vetbrain.vetnutri_mp.Sync.Lignes
import fr.vetbrain.vetnutri_mp.Sync.LignesLisibles
import fr.vetbrain.vetnutri_mp.Sync.LignesModifiables
import fr.vetbrain.vetnutri_mp.Sync.ReseauException
import fr.vetbrain.vetnutri_mp.Sync.SyncException
import fr.vetbrain.vetnutri_mp.Sync.TableSync
import fr.vetbrain.vetnutri_mp.Sync.TablesSynchronisees
import fr.vetbrain.vetnutri_mp.Sync.TypeConflit
import fr.vetbrain.vetnutri_mp.Sync.contenuDeFiche
import fr.vetbrain.vetnutri_mp.Sync.copieDeRation
import fr.vetbrain.vetnutri_mp.Sync.texte
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put

/**
 * Tables de l'application servies depuis l'espace en ligne (version web) : la base partagée
 * ([CatalogueEnLigne], lecture seule), les fiches de groupe (lecture seule) et les lignes de
 * l'espace ([MagasinEnLigne]), vues comme les tables Room par [DaosEnLigne].
 *
 * Un DAO appelé hors d'une écriture ouvre la sienne ; les dépôts en ligne regroupent chaque
 * opération dans une seule ([ecrire]). À la fin, seules les lignes qui ont réellement changé partent,
 * tout ou rien (`atomic`), chacune sur sa version de base :
 * - celle imposée par la saisie (versions lues à l'ouverture de la fiche) ;
 * - sinon celle de la **première lecture** de la ligne par ce poste ([versionsLues]) ;
 * - une ligne jamais lue par ce poste n'est pas supprimée, une ligne supprimée ailleurs n'est pas
 *   recréée (une ligne supprimée par ce poste, ou importée, peut l'être).
 *
 * Fiches des patients ([enregistrerFiche]) : une saisie faite sur une fiche changée ailleurs est
 * fusionnée avec la version du serveur, avec les règles des applications installées ([Fusion]) ; ce
 * qui ne se fusionne pas est rendu dans [conflits]. Les autres fiches sont refusées par un conflit.
 *
 * Une ligne de la base partagée ou d'un groupe qui changerait fait refuser toute l'écriture. Une
 * fiche personnelle citée que le serveur refuse de modifier en place (`versioned_row_in_use`)
 * devient une nouvelle version, créée par le serveur.
 */
class BaseEnLigne(val magasin: MagasinEnLigne, val catalogue: CatalogueEnLigne) {

    init {
        // « Actualiser », « Synchroniser maintenant », publication : la base partagée suit.
        magasin.apresRafraichissement = { serveur ->
            if (serveur == null) catalogue.actualiser() else catalogue.actualiser(serveur.catalog?.version)
        }
    }

    private val verrouEcriture = Mutex()

    /**
     * Version de chaque ligne de l'espace à sa première lecture hors écriture. Une relecture ne la
     * remplace pas (une saisie ouverte avant écraserait sinon sans conflit ce qui a été écrit
     * ailleurs entre-temps) : seules les écritures de ce poste la font avancer, et un conflit, après
     * lequel la saisie suivante est faite en connaissance de cause.
     */
    private val versionsLues = HashMap<CleLigne, Long?>()

    /** Lignes créées par ce poste : supprimables même dans une table couverte. */
    private val creesIci = HashSet<CleLigne>()

    /**
     * Lignes supprimées par ce poste, cascades du serveur comprises : il peut les recréer (cas retiré
     * puis rouvert sous les mêmes identifiants). La restauration part de la version de la suppression
     * ([MagasinEnLigne.versionSupprimee]) : le serveur refuse une création sur une ligne supprimée.
     */
    private val supprimeesIci = HashSet<CleLigne>()

    /**
     * Versions produites par les écritures de ce poste (version de base → version obtenue). Une
     * saisie ouverte avant un enregistrement fait ici porte encore l'ancienne version : elle est
     * suivie le long de cette chaîne, qui s'arrête à la première version écrite ailleurs.
     */
    private val successeurs = HashMap<CleLigne, HashMap<Long, Long>>()

    /** Fin de session : plus aucune trace des fiches lues ou créées par le compte précédent. */
    suspend fun oublier() = verrouEcriture.withLock {
        versionsLues.clear()
        creesIci.clear()
        supprimeesIci.clear()
        successeurs.clear()
        dernieresSaisies.clear()
        sansReponse.clear()
        _conflits.value = emptyMap()
    }

    private fun versionSuivie(k: CleLigne, version: Long): Long {
        val chaine = successeurs[k] ?: return version
        var v = version
        val vues = HashSet<Long>()
        while (vues.add(v)) v = chaine[v] ?: break
        return v
    }

    @Suppress("UNCHECKED_CAST")
    private fun codec(table: String): CodecLigne<Any> = CodecsEnLigne.de(table) as CodecLigne<Any>

    /**
     * Lignes d'une table de l'espace, décodées, et leurs clés par fiche parente (lecture des enfants sans
     * tout parcourir).
     */
    private class Cache(
            val version: Long,
            val lignes: LinkedHashMap<String, Any>,
            val parParent: Map<String, List<String>>
    )

    private val caches = HashMap<String, Cache>()

    /** Lignes de l'espace (avec version) par fiche parente, pour [versionsDesLignes]. */
    private class IndexVersions(val version: Long, val parParent: Map<String, List<Pair<String, LigneEnLigne>>>)

    private val indexVersions = HashMap<String, IndexVersions>()

    private fun lignesParParent(table: String, colonne: String): Map<String, List<Pair<String, LigneEnLigne>>> {
        val v = magasin.versionDe(table)
        indexVersions[table]?.takeIf { it.version == v }?.let { return it.parParent }
        val index = HashMap<String, MutableList<Pair<String, LigneEnLigne>>>()
        for (l in magasin.lignesAvecVersion(table)) {
            val parent = l.row.texte(colonne) ?: continue
            index.getOrPut(parent) { ArrayList() } += CleSync.deLigne(table, l.row) to l
        }
        indexVersions[table] = IndexVersions(v, index)
        return index
    }

    /** Lignes de la table [enfant] rattachées à la fiche [idParent]. */
    private fun lignesFilles(enfant: TableSync, idParent: String): List<Pair<String, LigneEnLigne>> =
            enfant.parent?.let { lignesParParent(enfant.nom, it.colonne)[idParent] }.orEmpty()

    private suspend fun ecritureCourante(): EcritureEnLigne? = coroutineContext[EcritureEnLigne]

    /** Lignes de l'espace décodées (cache relu quand la table a changé). */
    @Suppress("UNCHECKED_CAST")
    private fun <E : Any> espace(codec: CodecLigne<E>): Map<String, E> = cache(codec).lignes as Map<String, E>

    private fun cache(codec: CodecLigne<*>): Cache {
        val v = magasin.versionDe(codec.table)
        caches[codec.table]?.takeIf { it.version == v }?.let { return it }
        val lignes = LinkedHashMap<String, Any>()
        val parents = HashMap<String, String?>()
        val colonne = codec.definition.parent?.colonne
        fun ajouter(l: LigneEnLigne) {
            val cle = CleSync.deLigne(codec.table, l.row)
            lignes[cle] = codec.entite(l.row)
            if (colonne != null) parents[cle] = l.row.texte(colonne)
        }
        for (l in magasin.lignesGroupe(codec.table)) ajouter(l)
        for (l in magasin.lignesAvecVersion(codec.table)) ajouter(l)
        // Dans l'ordre des lignes : les enfants d'une fiche gardent l'ordre de la table.
        val parParent = HashMap<String, MutableList<String>>()
        for (cle in lignes.keys) parents[cle]?.let { parParent.getOrPut(it) { ArrayList() } += cle }
        return Cache(v, lignes, parParent).also { caches[codec.table] = it }
    }

    /** Première lecture d'une ligne : sa version devient la base des saisies ([versionsLues]). */
    private fun noterLecture(table: String, cle: String) {
        val k = CleLigne(table, cle)
        if (k !in versionsLues) magasin.ligne(table, cle)?.let { versionsLues[k] = it.rowVersion }
    }

    /**
     * Versions des lignes de l'espace rattachées à la fiche [table] / [id] (enfants, petits-enfants…
     * limités à [tables]), telles qu'elles sont connues maintenant : à garder dans l'objet ouvert
     * (`versionsLignesEnLigne`) et à repasser à [ecrire]. Chaque table de [tables] est présente,
     * même vide : une ligne ajoutée ailleurs ensuite ne sera pas supprimée par cette saisie.
     */
    fun versionsDesLignes(table: String, id: String, tables: Set<String>): Map<String, Map<String, Long?>> {
        val resultat = LinkedHashMap<String, LinkedHashMap<String, Long?>>()
        for (t in tables) resultat[t] = LinkedHashMap()
        fun parcourir(parent: String, idParent: String) {
            for (enfant in TablesSynchronisees.enfants(parent)) {
                if (enfant.nom !in tables) continue
                for ((cle, l) in lignesFilles(enfant, idParent)) {
                    resultat.getValue(enfant.nom)[cle] = l.rowVersion
                    val idEnfant = enfant.cle.singleOrNull()?.let { l.row.texte(it) }
                    if (idEnfant != null) parcourir(enfant.nom, idEnfant)
                }
            }
        }
        parcourir(table, id)
        return resultat
    }

    /** Toutes les lignes visibles de [codec] (base partagée, groupe, espace, écriture en cours). */
    suspend fun <E : Any> toutes(codec: CodecLigne<E>): List<E> {
        val ecriture = ecritureCourante()
        val ecart = ecriture?.ecarts?.get(codec.table).orEmpty()
        val partagees = if (codec.definition.catalogue) catalogue.contenu().table(codec)?.parCle.orEmpty()
        else emptyMap()
        val resultat = ArrayList<E>()
        for ((cle, e) in partagees) if (cle !in ecart) resultat += e
        for ((cle, e) in espace(codec)) {
            if (cle in partagees || cle in ecart) continue
            if (ecriture == null) noterLecture(codec.table, cle)
            resultat += e
        }
        return resultat + ecrites<E>(ecart)
    }

    /** Lignes écrites de [ecart], sans les supprimées. */
    @Suppress("UNCHECKED_CAST")
    private fun <E : Any> ecrites(ecart: Map<String, Any?>): List<E> = ecart.values.filterNotNull() as List<E>

    /** Ligne de clé [cle], ou null. */
    @Suppress("UNCHECKED_CAST")
    suspend fun <E : Any> parCle(codec: CodecLigne<E>, cle: String): E? {
        val ecriture = ecritureCourante()
        ecriture?.ecarts?.get(codec.table)?.let { if (cle in it) return it[cle] as E? }
        espace(codec)[cle]?.let {
            if (ecriture == null) noterLecture(codec.table, cle)
            return it
        }
        if (!codec.definition.catalogue) return null
        return catalogue.contenu().table(codec)?.parCle?.get(cle)
    }

    /** Ligne dont les colonnes de la clé valent [valeurs], ou null. */
    suspend fun <E : Any> parId(codec: CodecLigne<E>, vararg valeurs: Any?): E? = parCle(codec, codec.cleDe(*valeurs))

    /** Lignes enfants de la fiche [parent] (colonne d'appartenance de la table). */
    suspend fun <E : Any> enfants(codec: CodecLigne<E>, parent: String): List<E> {
        val colonne = codec.definition.parent?.colonne ?: return toutes(codec).filter { codec.parentDe(it) == parent }
        val ecriture = ecritureCourante()
        val ecart = ecriture?.ecarts?.get(codec.table).orEmpty()
        val resultat = ArrayList<E>()
        if (codec.definition.catalogue) {
            val c = catalogue.contenu()
            val catalogues: List<E> = if (codec.table == "NUTRIENT_VALUES") {
                @Suppress("UNCHECKED_CAST")
                c.valeurs.pour(parent) as List<E>
            } else c.table(codec)?.parParent?.get(parent).orEmpty()
            for (e in catalogues) if (ecart.isEmpty() || codec.cle(e) !in ecart) resultat += e
        }
        val cache = cache(codec)
        for (cle in cache.parParent[parent].orEmpty()) {
            if (cle in ecart) continue
            @Suppress("UNCHECKED_CAST")
            val e = cache.lignes[cle] as E? ?: continue
            if (ecriture == null) noterLecture(codec.table, cle)
            resultat += e
        }
        return resultat + ecrites<E>(ecart).filter { codec.parentDe(it) == parent }
    }

    /** Lignes de l'espace et de l'écriture en cours seulement (sans la base partagée). */
    suspend fun <E : Any> deLEspace(codec: CodecLigne<E>): List<E> {
        val ecart = ecritureCourante()?.ecarts?.get(codec.table).orEmpty()
        return espace(codec).filterKeys { it !in ecart }.values + ecrites<E>(ecart)
    }

    /**
     * Lignes de la fiche [id] du catalogue (table → lignes), enfants compris ; aucune ligne racine : fiche
     * inconnue.
     */
    suspend fun fiche(table: String, id: String): LignesFiche = buildMap {
        val racine = codec(table)
        put(table, listOfNotNull(parId(racine, id)?.let { racine.ligne(it) }))
        for (enfant in TablesSynchronisees.enfants(table)) {
            val c = codec(enfant.nom)
            put(enfant.nom, enfants(c, id).map { c.ligne(it) })
        }
    }

    /**
     * Exécute [bloc] dans une seule écriture (ou dans celle déjà ouverte), puis envoie ce qui a
     * changé. Une écriture refusée lève l'exception (message pour l'utilisateur, montré aussi par
     * `UserErrorDialog`) ; les données de l'espace sont alors celles du serveur.
     */
    suspend fun <T> ecrire(
            versionsImposees: Map<String, Map<String, Long?>> = emptyMap(),
            filtre: (table: String, nature: NatureModification) -> Boolean = { _, _ -> true },
            bloc: suspend () -> T
    ): T {
        if (ecritureCourante() != null) return bloc()
        return verrouEcriture.withLock {
            val ecriture = EcritureEnLigne(versionsImposees, filtre)
            val resultat = withContext(ecriture) { bloc() }
            valider(ecriture)
            resultat
        }
    }

    /** Écrit [entite] (création ou remplacement). [remplacer] faux : erreur si la clé existe (`@Insert`). */
    suspend fun <E : Any> ecrireLigne(codec: CodecLigne<E>, entite: E, remplacer: Boolean = true) {
        val ecriture = ecritureCourante() ?: return ecrire { ecrireLigne(codec, entite, remplacer) }
        val cle = codec.cle(entite)
        if (!remplacer && parCle(codec, cle) != null) {
            throw IllegalStateException("UNIQUE constraint failed: ${codec.table} $cle")
        }
        ecriture.ecart(codec.table)[cle] = entite
        if (coroutineContext[ImportEnCours.Cle] != null) ecriture.importees += CleLigne(codec.table, cle)
    }

    /** Met à jour [entite] si elle existe (`@Update`). */
    suspend fun <E : Any> mettreAJour(codec: CodecLigne<E>, entite: E) {
        val ecriture = ecritureCourante() ?: return ecrire { mettreAJour(codec, entite) }
        val cle = codec.cle(entite)
        if (parCle(codec, cle) != null) ecriture.ecart(codec.table)[cle] = entite
    }

    /** Supprime la ligne [cle] et, comme les clés étrangères de Room, ses lignes enfants. */
    suspend fun supprimerCle(table: String, cle: String) {
        val ecriture = ecritureCourante() ?: return ecrire { supprimerCle(table, cle) }
        val codec = codec(table)
        val existante = parCle(codec, cle)
        ecriture.ecart(table)[cle] = null
        val def = codec.definition
        if (existante == null || def.cle.size != 1) return
        val id = codec.ligne(existante).texte(def.cle.single()) ?: return
        for (enfant in TablesSynchronisees.enfants(table)) {
            val c = codec(enfant.nom)
            for (e in enfants(c, id)) supprimerCle(enfant.nom, c.cle(e))
        }
    }

    suspend fun <E : Any> supprimer(codec: CodecLigne<E>, entite: E) = supprimerCle(codec.table, codec.cle(entite))

    /** Supprime les lignes qui remplissent la [condition], en une écriture ; renvoie leur nombre. */
    suspend fun <E : Any> supprimerSi(codec: CodecLigne<E>, condition: (E) -> Boolean): Int =
            ecrire { toutes(codec).filter(condition).onEach { supprimer(codec, it) }.size }

    /** Supprime les lignes de la fiche [parent], en une écriture. */
    suspend fun <E : Any> supprimerEnfants(codec: CodecLigne<E>, parent: String) {
        ecrire { for (e in enfants(codec, parent)) supprimer(codec, e) }
    }

    /** Dernière saisie d'une fiche déjà fusionnée (fiche et versions d'ouverture) : le départ de la suivante. */
    private val dernieresSaisies = LinkedHashMap<Pair<CleLigne, Map<String, Map<String, Long?>>>, Lignes>()

    /** Lignes d'une fiche envoyées sans réponse du serveur (réseau coupé) : elles ont pu être enregistrées. */
    private val sansReponse = LinkedHashMap<CleLigne, Lignes>()

    /** Met [valeur] en dernière place ; la plus ancienne part au-delà de [SAISIES_GARDEES]. */
    private fun <K, V> LinkedHashMap<K, V>.garder(cle: K, valeur: V) {
        remove(cle)
        put(cle, valeur)
        if (size > SAISIES_GARDEES) remove(keys.first())
    }

    private fun noterSansReponse(racine: CleLigne, tables: Set<String>, ecriture: EcritureEnLigne) {
        val lignes = LinkedHashMap(sansReponse[racine].orEmpty())
        for ((table, ecart) in ecriture.ecarts) if (table in tables) {
            for ((cle, valeur) in ecart) if (valeur != null) lignes[CleLigne(table, cle)] = codec(table).ligne(valeur)
        }
        sansReponse.garder(racine, lignes)
    }

    private val _conflits = MutableStateFlow<Map<String, List<ConflitSync>>>(emptyMap())

    /** Conflits de saisies de cette page, par espace (en mémoire seulement, comme les données). */
    val conflits: StateFlow<Map<String, List<ConflitSync>>> = _conflits.asStateFlow()

    private var dernierConflit = 0L

    /** Conflits tranchés ou consultés. */
    fun marquerConflits(vus: (ConflitSync) -> Boolean) = _conflits.update { tous ->
        tous.mapValues { (_, liste) -> liste.map { if (!it.vu && vus(it)) it.copy(vu = true) else it } }
    }

    /** État d'une fiche au départ d'une saisie ; [touchee] : elle a changé ailleurs depuis. */
    private class Depart(val tables: Set<String>, val lignes: Lignes, val serveur: Lignes, val touchee: Boolean)

    /** Saisie fusionnée, à envoyer par [ecriture]. */
    private class Reunion(
            val ecriture: EcritureEnLigne,
            val saisie: Lignes,
            val conflits: List<ConflitSync>,
            val differente: Boolean
    )

    /**
     * Enregistre par [bloc] la fiche [racine] (ses lignes de [tables]), ouverte aux [versions]
     * données. Si elle a changé ailleurs depuis, la saisie est fusionnée avec la version du serveur
     * et ce qui ne se fusionne pas s'ajoute à [conflits]. [parent] : fiche dont dépend une fiche
     * nouvelle (l'animal d'une consultation), remise si elle a été supprimée ailleurs.
     *
     * Retourne vrai si la fiche enregistrée n'est pas celle que [bloc] a écrite.
     */
    suspend fun enregistrerFiche(
            racine: CleLigne,
            tables: Set<String>,
            versions: Map<String, Map<String, Long?>>,
            parent: CleLigne? = null,
            filtre: (table: String, nature: NatureModification) -> Boolean = { _, _ -> true },
            bloc: suspend () -> Unit
    ): Boolean {
        if (ecritureCourante() != null) {
            bloc()
            return false
        }
        return verrouEcriture.withLock {
            val ecriture = EcritureEnLigne(versions, filtre)
            withContext(ecriture) { bloc() }
            envoyerReunie(ecriture, racine, tables, parent)
        }
    }

    /**
     * Envoie l'[ecriture] d'une fiche, fusionnée tant que l'espace change ailleurs ; vrai si elle n'est
     * plus celle saisie.
     */
    private suspend fun envoyerReunie(
            ecriture: EcritureEnLigne, racine: CleLigne, tables: Set<String>, parent: CleLigne?
    ): Boolean {
        var essais = 0
        while (true) {
            val revision = magasin.revision
            val reunion = reunir(ecriture, racine, tables, parent)
            // Espace où d'autres écrivent sans arrêt : le dernier essai s'en tient à la version de chaque ligne.
            val dernier = ++essais >= ESSAIS_MAX
            try {
                valider(
                        reunion?.ecriture ?: ecriture, fusionnable = !dernier,
                        revisionDeBase = revision.takeUnless { dernier }
                )
            } catch (e: ConflitEnLigneException) {
                // L'espace a changé à l'instant : il vient d'être relu, la fusion reprend.
                if (dernier) throw e
                continue
            } catch (e: ReseauException) {
                noterSansReponse(racine, tables, reunion?.ecriture ?: ecriture)
                throw e
            }
            sansReponse.remove(racine)
            if (reunion == null) return false
            dernieresSaisies.garder(racine to ecriture.versionsImposees, reunion.saisie)
            val espace = magasin.espace
            if (espace != null && reunion.conflits.isNotEmpty()) {
                _conflits.update { it + (espace to it[espace].orEmpty() + reunion.conflits) }
            }
            return reunion.differente
        }
    }

    /**
     * Vrai si la fiche [racine] n'est plus celle qui a été lue aux [versions] données. Un
     * enregistrement en cours se termine d'abord : ce que ce poste vient d'écrire ne compte pas.
     */
    suspend fun ficheModifieeAilleurs(
            racine: CleLigne,
            tables: Set<String>,
            versions: Map<String, Map<String, Long?>>
    ): Boolean =
            verrouEcriture.withLock { depart(EcritureEnLigne(versions) { _, _ -> true }, racine, tables, null).touchee }

    /** Lignes de la fiche [racine] sur le serveur, limitées à [tables], sous la forme qu'écrit l'application. */
    private fun lignesDeFiche(racine: CleLigne, tables: Set<String>): Lignes {
        val lignes = LinkedHashMap<CleLigne, JsonObject>()
        fun enfants(k: CleLigne) {
            val id = CleSync.valeurs(k.cle).singleOrNull()?.toString() ?: return
            for (t in TablesSynchronisees.enfants(k.table)) {
                if (t.nom !in tables) continue
                for ((cle, l) in lignesFilles(t, id)) {
                    val enfant = CleLigne(t.nom, cle)
                    lignes[enfant] = codec(t.nom).canonique(l.row)
                    enfants(enfant)
                }
            }
        }
        magasin.ligne(racine.table, racine.cle)?.let { lignes[racine] = codec(racine.table).canonique(it.row) }
        enfants(racine)
        return lignes
    }

    private fun supprimeeAilleurs(k: CleLigne): Boolean =
            magasin.ligne(k.table, k.cle) == null && magasin.suppression(k)?.ligne != null && k !in supprimeesIci

    /** La fiche, ou la plus haute fiche dont elle dépend, supprimée ailleurs ; null si aucune ne l'est. */
    private fun ficheSupprimee(ecriture: EcritureEnLigne, racine: CleLigne, parent: CleLigne?): CleLigne? {
        var haut: CleLigne? = null
        var courante = racine
        while (true) {
            if (supprimeeAilleurs(courante)) haut = courante
            val ligne = magasin.ligne(courante.table, courante.cle)?.row ?: magasin.suppression(courante)?.ligne
                    ?: ecriture.ecarts[courante.table]?.get(courante.cle)?.let { codec(courante.table).ligne(it) }
            val suivante = ligne?.let { Fusion.parent(courante.table, it) }
                    ?: parent.takeIf { courante == racine }
                    ?: return haut
            if (!supprimeeAilleurs(suivante)) return haut
            courante = suivante
        }
    }

    /** Fiche telle que la saisie l'a trouvée (lignes à leur version d'ouverture), à côté de celle du serveur. */
    private fun depart(ecriture: EcritureEnLigne, racine: CleLigne, tables: Set<String>, parent: CleLigne?): Depart {
        val haut = ficheSupprimee(ecriture, racine, parent)
        val sommet = haut ?: racine
        val portee = if (haut == null) tables else TablesSynchronisees.fichesPatients
        val serveur = lignesDeFiche(sommet, portee)
        dernieresSaisies[racine to ecriture.versionsImposees]?.let {
            return Depart(portee, it, serveur, touchee = true)
        }
        val lignes = LinkedHashMap<CleLigne, JsonObject>()
        var touchee = haut != null
        fun partirDe(k: CleLigne, version: Long?) {
            val actuelle = magasin.ligne(k.table, k.cle)
            if (actuelle == null && k in supprimeesIci) return // retirée par ce poste
            if (actuelle?.rowVersion != version) touchee = true
            version?.let { magasin.ligneALaVersion(k, it) }?.let { lignes[k] = codec(k.table).canonique(it) }
        }
        val imposees = ecriture.versionsImposees.filterKeys { it in portee }
        for ((table, versions) in imposees) for ((cle, v) in versions) {
            val k = CleLigne(table, cle)
            partirDe(k, v?.let { versionSuivie(k, it) })
        }
        val ecrites = ecriture.ecarts.filterKeys { it in portee }
                .flatMap { (table, e) -> e.filterValues { it != null }.keys.map { CleLigne(table, it) } }.toSet()
        for (k in serveur.keys + ecrites) {
            if (imposees[k.table]?.containsKey(k.cle) == true) continue
            val lue = versionsLues[k]
            val connueDIci = k in creesIci || k.table !in imposees && lue != null
            when {
                connueDIci -> partirDe(k, lue)
                k !in serveur -> Unit // nouvelle
                k.table !in imposees && k in ecrites -> lignes[k] = serveur.getValue(k)
                else -> touchee = true // ajoutée ailleurs depuis l'ouverture
            }
        }
        // Enregistrées par ce poste sans que la réponse soit arrivée : pas une modification faite ailleurs.
        sansReponse[racine]?.forEach { (k, envoyee) ->
            if (serveur[k]?.let { Fusion.memeLigne(k.table, it, envoyee) } == true) lignes[k] = serveur.getValue(k)
        }
        // Le reste de la fiche supprimée, tel qu'il était.
        if (haut != null) {
            val attachees = linkedSetOf(haut)
            for ((k, l) in magasin.supprimeesAvec(haut).entries.sortedBy { rang(it.key) }) {
                if (k != haut && Fusion.parent(k.table, l) !in attachees) continue
                attachees += k
                if (k !in lignes) lignes[k] = codec(k.table).canonique(l)
            }
        }
        return Depart(portee, lignes, serveur, touchee)
    }

    private fun rang(k: CleLigne): Int = TablesSynchronisees.requise(k.table).rang

    /** Fusionne l'[ecriture] d'une fiche avec la version du serveur ; null si rien n'a changé ailleurs. */
    private fun reunir(ecriture: EcritureEnLigne, racine: CleLigne, tables: Set<String>, parent: CleLigne?): Reunion? {
        if (ecriture.importees.isNotEmpty()) return null
        val depart = depart(ecriture, racine, tables, parent)
        if (!depart.touchee) return null
        val saisie = LinkedHashMap(depart.lignes)
        for ((table, ecart) in ecriture.ecarts) {
            if (table !in depart.tables) continue
            for ((cle, valeur) in ecart) {
                val k = CleLigne(table, cle)
                val nature = when {
                    valeur == null -> NatureModification.SUPPRESSION
                    k in depart.lignes -> NatureModification.MODIFICATION
                    else -> NatureModification.CREATION
                }
                if (!ecriture.filtre(table, nature)) continue
                if (valeur == null) saisie.remove(k) else saisie[k] = codec(table).ligne(valeur)
            }
        }
        val serveur = depart.serveur
        val rations = (serveur.entries + saisie.entries).filter { it.key.table == "RATIONS" }.map { it.value }
        val (cible, conflits) = Fusion.fusionner(depart.lignes, saisie, serveur, copieDeRation(rations))

        val versions = depart.tables.associateWith { t ->
            serveur.keys.filter { it.table == t }.associate { it.cle to magasin.ligne(t, it.cle)?.rowVersion }
        }
        val fusionnee = EcritureEnLigne(ecriture.versionsImposees + versions) { table, nature ->
            table in depart.tables || ecriture.filtre(table, nature)
        }
        for ((table, ecart) in ecriture.ecarts) if (table !in depart.tables) fusionnee.ecart(table).putAll(ecart)
        for (k in serveur.keys + cible.keys) {
            val voulue = cible[k]
            val actuelle = serveur[k]
            if (voulue != null && actuelle != null && Fusion.memeLigne(k.table, voulue, actuelle)) continue
            fusionnee.ecart(k.table)[k.cle] = voulue?.let { codec(k.table).entite(it) }
            if (voulue != null && actuelle == null) fusionnee.remises += k
        }
        val differente = cible.keys != saisie.keys || cible.any { (k, l) ->
            !Fusion.memeLigne(k.table, l, saisie.getValue(k))
        }
        return Reunion(fusionnee, saisie, conflits.map { noter(it, depart) }, differente)
    }

    /** Conflit [f] de la fusion, avec l'auteur et la date de la version écrite ailleurs. */
    private fun noter(f: ConflitFusion, depart: Depart): ConflitSync {
        // La dernière version écrite ailleurs, parmi les lignes en cause.
        val lignes = if (f.type == TypeConflit.RATION_DOUBLE || f.ligne.table == "RATIONS") {
            (depart.serveur.keys + depart.lignes.keys).filter { k ->
                Fusion.racineDeBloc(k.table, k.cle, depart.serveur[k] ?: depart.lignes[k]) == f.ligne &&
                        depart.serveur[k] != depart.lignes[k]
            }
        } else listOf(f.ligne)
        val source = lignes.mapNotNull { k ->
            magasin.ligne(k.table, k.cle)?.let { it.auteur to it.date }
                    ?: magasin.suppression(k)?.let { it.auteur to it.date }
        }.maxByOrNull { it.second ?: 0L }
        return ConflitSync(
                id = ++dernierConflit, table = f.ligne.table, cle = f.ligne.cle, type = f.type, gardee = f.gardee,
                ligneEcartee = f.ecartee?.toString(), suppressionEcartee = f.suppressionEcartee, detail = null,
                createdAt = maintenantMs(), vu = false, champs = f.champs, auteur = source?.first,
                dateAuteur = source?.second, copie = f.copie
        )
    }

    /**
     * Écritures demandées par l'utilisateur sur les lignes telles que le serveur les a (choix d'une
     * version dans un conflit). [bloc] est repris si une ligne change à cet instant.
     */
    suspend fun modifierLignes(bloc: suspend LignesModifiables.() -> Unit) = verrouEcriture.withLock {
        var essais = 0
        while (true) {
            val revision = magasin.revision
            val lignes = LignesDuServeur().also { it.bloc() }
            try {
                envoyer(
                        lignes.modifications(), suivre = false,
                        revisionDeBase = revision.takeIf { essais < ESSAIS_MAX - 1 }
                )
                break
            } catch (e: ConflitEnLigneException) {
                if (++essais >= ESSAIS_MAX) throw e
            }
        }
    }

    /** Lignes visibles de l'espace, base partagée et fiches de groupe comprises (affichage d'un conflit). */
    val lignesLisibles: LignesLisibles = object : LignesLisibles {
        override suspend fun lire(table: String, cle: String): JsonObject? {
            (magasin.ligne(table, cle) ?: magasin.ligneGroupe(table, cle))?.let { return it.row }
            val codec = codec(table)
            return if (codec.definition.catalogue) catalogue.contenu().table(codec)?.parCle?.get(cle)
                    ?.let { codec.ligne(it) } else null
        }

        override suspend fun lireEnfants(table: String, colonne: String, valeur: String): List<JsonObject> =
                magasin.lignes(table).filter { it.texte(colonne) == valeur }
    }

    /** Lignes du serveur, et ce que l'utilisateur y change ([modifications]). */
    private inner class LignesDuServeur : LignesModifiables {
        private val ecrites = LinkedHashMap<CleLigne, JsonObject?>()

        override suspend fun lire(table: String, cle: String): JsonObject? {
            val k = CleLigne(table, cle)
            return if (k in ecrites) ecrites[k] else magasin.ligne(table, cle)?.row
        }

        override suspend fun lireEnfants(table: String, colonne: String, valeur: String): List<JsonObject> {
            fun fille(l: JsonObject) = l.texte(colonne) == valeur
            return magasin.lignes(table)
                    .filter { fille(it) && CleLigne(table, CleSync.deLigne(table, it)) !in ecrites } +
                    ecrites.filterKeys { it.table == table }.values.filterNotNull().filter(::fille)
        }

        override suspend fun ecrire(table: String, ligne: JsonObject): String {
            val cle = CleSync.deLigne(table, ligne)
            ecrites[CleLigne(table, cle)] = ligne
            return cle
        }

        override suspend fun supprimer(table: String, cle: String): Boolean {
            val existait = lire(table, cle) != null
            ecrites[CleLigne(table, cle)] = null
            return existait
        }

        /** Parents d'abord ; suppressions ensuite, enfants d'abord. */
        fun modifications(): List<ModificationEnLigne> {
            val (retirees, gardees) = ecrites.entries.partition { it.value == null }
            return gardees.sortedBy { rang(it.key) }.map { (k, l) ->
                ModificationEnLigne(
                        k.table, l!!,
                        magasin.ligne(k.table, k.cle)?.rowVersion ?: magasin.versionSupprimee(k.table, k.cle)
                )
            } + retirees.sortedByDescending { rang(it.key) }.mapNotNull { (k, _) ->
                val l = magasin.ligne(k.table, k.cle) ?: return@mapNotNull null
                ModificationEnLigne(k.table, codec(k.table).ligneCle(l.row), l.rowVersion, supprimer = true)
            }
        }
    }

    /** Ce que l'écriture change réellement ; [retirees] : lignes supprimées, cascades du serveur comprises. */
    private class Changements(val modifications: List<ModificationEnLigne>, val retirees: Set<CleLigne>)

    private suspend fun changements(ecriture: EcritureEnLigne): Changements {
        val contenu = catalogue.contenu()
        val ecrites = ArrayList<ModificationEnLigne>()
        val suppressions = ArrayList<ModificationEnLigne>()
        val retirees = LinkedHashSet<CleLigne>()
        for (definition in TablesSynchronisees.tables) {
            for ((cle, valeur) in ecriture.ecarts[definition.nom].orEmpty()) {
                val k = CleLigne(definition.nom, cle)
                val connue = magasin.ligne(k.table, k.cle)
                when {
                    valeur != null -> ecrites += listOfNotNull(ligneEcrite(ecriture, contenu, k, valeur, connue))
                    connue != null -> {
                        retirees += k
                        // Fiche parente supprimée aussi : le serveur supprime ses lignes en cascade.
                        if (Fusion.parent(k.table, connue.row) !in retirees) {
                            suppressions += listOfNotNull(ligneSupprimee(ecriture, k, connue))
                        }
                    }
                    contenu.contient(k.table, k.cle) || magasin.ligneGroupe(k.table, k.cle) != null -> lectureSeule()
                }
            }
        }
        // Enfants supprimés avant leurs parents ; créations et modifications parents d'abord.
        return Changements(suppressions.asReversed() + ecrites, retirees)
    }

    /**
     * Suppression de la ligne [k] ; null si elle est gardée (ajoutée ailleurs, jamais lue ici) ou écartée
     * par le filtre.
     */
    private fun ligneSupprimee(ecriture: EcritureEnLigne, k: CleLigne, connue: LigneEnLigne): ModificationEnLigne? {
        val imposees = ecriture.versionsImposees[k.table]
        val version = when {
            imposees != null && k.cle in imposees -> versionImposee(imposees, k, connue)
            imposees != null && k !in creesIci -> {
                AppLog.d(TAG, "${k.table} ${k.cle} ajoutée ailleurs après l'ouverture : gardée.")
                null
            }
            k in versionsLues -> versionsLues[k]
            else -> {
                AppLog.d(TAG, "${k.table} ${k.cle} jamais lue ici : gardée.")
                null
            }
        } ?: return null
        if (!ecriture.filtre(k.table, NatureModification.SUPPRESSION)) return null
        return ModificationEnLigne(k.table, codec(k.table).ligneCle(connue.row), version, supprimer = true)
    }

    private fun versionImposee(imposees: Map<String, Long?>, k: CleLigne, connue: LigneEnLigne): Long? =
            imposees[k.cle]?.let { versionSuivie(k, it) } ?: connue.rowVersion

    /** Création ou modification de la ligne [k] ; null si rien n'est à envoyer. */
    private suspend fun ligneEcrite(
            ecriture: EcritureEnLigne,
            contenu: CatalogueEnLigne.Contenu,
            k: CleLigne,
            valeur: Any,
            connue: LigneEnLigne?
    ): ModificationEnLigne? {
        val codec = codec(k.table)
        val ligne = codec.ligne(valeur)
        if (connue == null) {
            lignePartagee(contenu, codec, k, valeur)?.let { partagee ->
                if (partagee != ligne) lectureSeule(partagee)
                return null
            }
            val supprimee = magasin.estSupprimee(k.table, k.cle)
            if (supprimee && k !in ecriture.remises && k !in supprimeesIci && k !in ecriture.importees) return null
            if (!ecriture.filtre(k.table, NatureModification.CREATION)) return null
            return ModificationEnLigne(k.table, ligne, magasin.versionSupprimee(k.table, k.cle))
        }
        val relue = codec.canonique(connue.row)
        if (memesLignes(relue, ligne) || !ecriture.filtre(k.table, NatureModification.MODIFICATION)) return null
        val imposees = ecriture.versionsImposees[k.table]
        val version =
                if (imposees != null && k.cle in imposees) versionImposee(imposees, k, connue)
                else versionsLues[k] ?: connue.rowVersion
        // Colonnes inchangées : valeur exacte du serveur (un "[]" écrit ailleurs reste "[]").
        val envoyee = JsonObject(ligne.mapValues { (colonne, v) ->
            if (memeValeur(colonne, relue[colonne], v)) connue.row[colonne] ?: v else v
        })
        return ModificationEnLigne(k.table, envoyee, version)
    }

    /** Ligne [k] de la base partagée ou d'un groupe ; null : elle n'y est pas. */
    private suspend fun lignePartagee(
            contenu: CatalogueEnLigne.Contenu,
            codec: CodecLigne<Any>,
            k: CleLigne,
            valeur: Any
    ): JsonObject? {
        // Valeurs nutritionnelles de la base partagée : index compact, hors des tables du catalogue.
        val partagee = if (valeur is NutrientValueEntity) {
            contenu.valeurs.pour(valeur.refAliment).firstOrNull { it.nutrientLabel == valeur.nutrientLabel }
        } else contenu.table(codec)?.parCle?.get(k.cle)
        return (partagee ?: magasin.ligneGroupe(k.table, k.cle)?.let { codec.entite(it.row) })?.let { codec.ligne(it) }
    }

    /**
     * Envoie ce que l'[ecriture] a changé. [fusionnable] : en cas de conflit, l'appelant relit la
     * fiche et la fusionne ; rien n'est signalé.
     */
    private suspend fun valider(ecriture: EcritureEnLigne, fusionnable: Boolean = false, revisionDeBase: Long? = null) {
        val changements = changements(ecriture)
        var aEnvoyer = changements.modifications
        var nouvellesVersions = 0
        while (aEnvoyer.isNotEmpty()) {
            try {
                // Une nouvelle version créée par le serveur fait avancer l'espace : ce n'est pas un
                // changement fait ailleurs.
                envoyer(aEnvoyer, revisionDeBase = revisionDeBase.takeIf { nouvellesVersions == 0 })
                aEnvoyer = emptyList()
            } catch (e: RefusEnLigneException) {
                val refusee = e.modification
                if (e.code != ApiException.FICHE_CITEE || refusee == null) {
                    val suivi = if (e.code == "id_unavailable") coroutineContext[SuiviImport] else null
                    if (suivi != null) suivi.espaceDuRefus = magasin.espace else signaler(e)
                    throw e
                }
                // Envoi tout ou rien : rien n'est écrit. La fiche citée devient une nouvelle
                // version (créée par le serveur avec le contenu saisi), le reste repart.
                val fiche = nouvelleVersion(ecriture, refusee)
                val restantes = aEnvoyer.filterNot { it.cle == fiche || Fusion.parent(it.table, it.row) == fiche }
                if (restantes.size == aEnvoyer.size) throw e
                aEnvoyer = restantes
                nouvellesVersions++
            } catch (e: ConflitEnLigneException) {
                if (fusionnable) throw e
                // La saisie suivante part de la version du serveur, relue et affichée.
                for (m in e.modifications) noterVersionActuelle(m.cle)
                signaler(e)
                throw e
            } catch (e: SyncException) {
                signaler(e)
                throw e
            }
        }
        supprimeesIci += changements.retirees.filter { magasin.ligne(it.table, it.cle) == null }
        if (nouvellesVersions > 0) UserErrors.report(translate("enLigne.nouvelleVersion"))
    }

    /** La version connue maintenant devient la base des saisies suivantes de la ligne [k]. */
    private fun noterVersionActuelle(k: CleLigne) {
        val actuelle = magasin.ligne(k.table, k.cle)
        if (actuelle == null) versionsLues.remove(k) else versionsLues[k] = actuelle.rowVersion
    }

    /**
     * Envoie [modifications] et note les versions obtenues (base des prochaines saisies de ce poste).
     * [suivre] faux : une saisie ouverte avant ne connaît pas ces modifications, elle sera fusionnée avec.
     */
    private suspend fun envoyer(
            modifications: List<ModificationEnLigne>,
            suivre: Boolean = true,
            revisionDeBase: Long? = null
    ) {
        val obtenues = magasin.enregistrer(modifications, revisionDeBase)
        for ((i, m) in modifications.withIndex()) {
            val k = m.cle
            if (!m.supprimer) {
                val avant = m.versionDeBase
                val obtenue = obtenues.getOrNull(i)
                if (avant == null) creesIci += k
                else if (suivre && obtenue != null) successeurs.getOrPut(k) { HashMap() }[avant] = obtenue
                supprimeesIci -= k
            }
            noterVersionActuelle(k)
        }
    }

    /**
     * Colonnes JSON de listes : une liste vide s'écrit `null`, `""` ou `"[]"` selon l'application qui
     * l'a enregistrée (le serveur les tient pour égales) ; ce n'est pas une modification.
     */
    private fun memeValeur(colonne: String, a: JsonElement?, b: JsonElement?): Boolean {
        if (a == b) return true
        if (!colonne.endsWith("Json")) return false
        fun vide(e: JsonElement?) =
                e == null || e is JsonNull || e is JsonPrimitive && e.isString && (e.content == "" || e.content == "[]")
        return vide(a) && vide(b)
    }

    private fun memesLignes(a: JsonObject, b: JsonObject): Boolean =
            (a.keys + b.keys).all { memeValeur(it, a[it], b[it]) }

    /** Refus d'une écriture dans la base partagée ou un groupe ; [fiche] : la ligne visée, pour la nommer. */
    private fun lectureSeule(fiche: JsonObject? = null): Nothing {
        val nom = listOf("name", "nom").firstNotNullOfOrNull { c ->
            (fiche?.get(c) as? JsonPrimitive)?.takeIf { it.isString }?.content
        }
        refuser(
                if (nom.isNullOrBlank()) translate("enLigne.lectureSeule")
                else translate("enLigne.lectureSeuleNommee", nom)
        )
    }

    private fun refuser(message: String): Nothing {
        val e = SyncException(message)
        signaler(e)
        throw e
    }

    private fun signaler(e: SyncException) {
        if (e is ApiException && e.authentificationRequise) return
        UserErrors.report(translate("commun.enregistrementImpossible", e.messageLisible()))
    }

    /**
     * Fiche personnelle citée (rations, consultations…) : le serveur crée une nouvelle version avec
     * le contenu saisi ; l'ancienne est dépréciée et remplacée par la nouvelle. Retourne l'ancienne.
     */
    private suspend fun nouvelleVersion(ecriture: EcritureEnLigne, refusee: ModificationEnLigne): CleLigne {
        val racine = TablesSynchronisees.racineCatalogue(refusee.table)
        val espaceId = magasin.espace
        if (racine == null || espaceId == null) refuser(translate("enLigne.ficheCitee"))
        val colonne = TablesSynchronisees.requise(refusee.table).parent?.colonne ?: racine.cle.single()
        val id = refusee.row.texte(colonne) ?: throw SyncException(translate("sync.erreur.ficheCitee"))
        val contenu = contenuDeFiche(racine.nom, id, withContext(ecriture) { fiche(racine.nom, id) })
        try {
            magasin.transport.nouvelleVersion(espaceId, racine.nom, id, contenu)
        } catch (e: SyncException) {
            signaler(e)
            throw e
        } finally {
            magasin.rafraichir()
        }
        return CleLigne(racine.nom, CleSync.simple(id))
    }

    /**
     * Portée (`TablesSynchronisees.PORTEE_…`) et colonnes serveur d'une fiche versionnée ; null si elle est
     * inconnue.
     */
    suspend fun infosServeur(table: String, id: String): Pair<String, InfosServeur?>? {
        val cle = CleSync.simple(id)
        magasin.ligne(table, cle)?.let { return TablesSynchronisees.PORTEE_ESPACE to it.server }
        magasin.ligneGroupe(table, cle)?.let { return TablesSynchronisees.PORTEE_GROUPE to it.server }
        val contenu = catalogue.contenu()
        if (contenu.contient(table, cle)) return TablesSynchronisees.PORTEE_PARTAGEE to contenu.serveur[table]?.get(id)
        return null
    }

    private companion object {
        const val TAG = "BaseEnLigne"

        /** Envois d'une fiche que d'autres modifient au même instant, avant de renoncer. */
        const val ESSAIS_MAX = 5

        /** Saisies fusionnées dont la fiche reste peut-être à l'écran. */
        const val SAISIES_GARDEES = 50
    }
}
