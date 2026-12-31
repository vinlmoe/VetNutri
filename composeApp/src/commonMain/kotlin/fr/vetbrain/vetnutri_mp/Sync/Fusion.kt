package fr.vetbrain.vetnutri_mp.Sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/** Identité d'une ligne : table et clé ([CleSync]). */
data class CleLigne(val table: String, val cle: String) {
    companion object {
        fun animal(uuid: String) = CleLigne("ANIMALS", CleSync.simple(uuid))

        fun consultation(uuid: String) = CleLigne("CONSULTATIONS", CleSync.simple(uuid))
    }
}

/** Lignes d'une fiche (ou d'une partie de fiche), au format de l'API. */
typealias Lignes = Map<CleLigne, JsonObject>

/**
 * Point où les deux versions ne se fusionnent pas. [gardee] : version laissée en place (`server` ou
 * `local`) ; [ecartee] : ligne de l'autre version (null : une suppression, [suppressionEcartee]).
 */
data class ConflitFusion(
        val type: String,
        val ligne: CleLigne,
        val gardee: String,
        val ecartee: JsonObject?,
        val suppressionEcartee: Boolean = false,
        /** Colonnes modifiées des deux côtés ([TypeConflit.MODIFICATION]). */
        val champs: List<String> = emptyList(),
        /** Clé de la seconde ration, qui garde la version écartée ([TypeConflit.RATION_DOUBLE]). */
        val copie: String? = null
)

/** [cible] : lignes à garder (une ligne connue d'un côté et absente ici est supprimée). */
data class ResultatFusion(val cible: Lignes, val conflits: List<ConflitFusion>)

/**
 * Fusion à trois versions, commune aux applications installées et au site : l'état de départ
 * (base), la version de cet appareil ou de cette saisie (locale) et celle du serveur.
 *
 * - Animaux et consultations : champ par champ. Un champ modifié d'un seul côté garde cette
 *   modification ; un champ modifié différemment des deux côtés garde la valeur du serveur et
 *   l'autre est rendue dans [ResultatFusion.conflits], pour que l'utilisateur choisisse. Aucune
 *   date n'intervient. Des champs qui n'ont de sens qu'ensemble ([groupes]) ne se séparent pas.
 * - Rations et recettes : un bloc. Aliments, quantités et réglages de calcul viennent toujours
 *   d'une seule version, jamais d'un mélange que personne n'a composé ; si les deux côtés les ont
 *   modifiés, les deux rations sont gardées ([TypeConflit.RATION_DOUBLE]).
 * - Autres lignes : la ligne entière.
 * - Suppression contre modification : la modification est gardée.
 *
 * Sans état de départ (ligne jamais synchronisée présente des deux côtés), la version du serveur
 * est gardée et l'autre est rendue dans les conflits.
 */
object Fusion {

    /** Fabrique des identifiants et du nom d'une ration gardée en double. */
    class Copie(
            val nouvelId: () -> String,
            val nom: (nom: String) -> String,
            /** Numéro libre dans la consultation de la ration donnée. */
            val numero: (racine: JsonObject) -> Long
    )

    /**
     * Valeurs équivalentes : nombres et booléens comparés comme des nombres, texte vide = absent,
     * liste JSON vide = absente (sauf les types d'un troupeau : vide = troupeau, absent = individu).
     */
    fun memeValeur(table: String, colonne: String, a: JsonElement?, b: JsonElement?): Boolean =
            a == b || canon(table, colonne, a) == canon(table, colonne, b)

    private fun canon(table: String, colonne: String, e: JsonElement?): Any? {
        if (e == null || e is JsonNull) return null
        val p = e as? JsonPrimitive ?: return e
        if (!p.isString) {
            p.booleanOrNull?.let { return if (it) 1.0 else 0.0 }
            return p.content.toDoubleOrNull() ?: p.content
        }
        val texte = p.content
        if (texte.isEmpty()) return null
        if (colonne.endsWith("Json") && (texte[0] == '[' || texte[0] == '{')) {
            val videAbsent = !(table == "ANIMALS" && colonne == "herdTypesJson")
            if (videAbsent && (texte == "[]" || texte == "{}")) return null
            // Même contenu écrit dans un autre ordre de clés : égal.
            return try {
                Json.parseToJsonElement(texte)
            } catch (_: IllegalArgumentException) {
                texte
            }
        }
        return texte
    }

    /** Lignes de même contenu (colonnes propres à l'appareil exclues). */
    fun memeLigne(table: String, a: JsonObject, b: JsonObject): Boolean =
            colonnes(table, a, b).all { memeValeur(table, it, a[it], b[it]) }

    private fun colonnes(table: String, vararg lignes: JsonObject): List<String> {
        val ignorees = TablesSynchronisees.table(table)?.colonnesIgnorees.orEmpty()
        return lignes.flatMapTo(LinkedHashSet()) { it.keys }.filter { it !in ignorees }
    }

    /** Champs qui n'ont de sens qu'ensemble : modifiés des deux côtés, ils forment un seul conflit. */
    private val GROUPES: Map<String, List<Set<String>>> = mapOf(
            "ANIMALS" to listOf(
                    setOf("specieId", "race", "herdTypesJson"),
                    setOf("exam", "examStudentId", "examStudentNumber", "examExerciseId")
            ),
            "CONSULTATIONS" to listOf(
                    // Le besoin énergétique : référentiel et coefficients choisis pour lui.
                    setOf("referenceGeneraleId", "coefficientAjustement") +
                            (1..5).flatMap { listOf("k${it}Id", "k${it}Value") },
                    setOf("typeConsultation", "profilEvolutif")
            )
    )

    /** Tables fusionnées champ par champ ; les autres le sont ligne entière. */
    private val PAR_CHAMP = setOf("ANIMALS", "CONSULTATIONS", "RATIONS", "RECETTES")

    /** Champs techniques : la valeur du serveur est gardée sans question. */
    private val SANS_QUESTION =
            mapOf("ANIMALS" to setOf("jsonbinId"), "RATIONS" to setOf("number"), "RECETTES" to setOf("number"))

    private fun groupes(table: String, colonnes: List<String>): List<List<String>> {
        if (table !in PAR_CHAMP) return listOf(colonnes)
        val lies = GROUPES[table].orEmpty().map { g -> colonnes.filter { it in g } }.filter { it.isNotEmpty() }
        val pris = lies.flatten().toSet()
        return lies + colonnes.filter { it !in pris }.map { listOf(it) }
    }

    /**
     * Fusionne une ligne présente des deux côtés. Retourne la ligne et les colonnes en conflit (la
     * valeur du serveur y est gardée).
     */
    fun fusionnerLigne(
            table: String,
            base: JsonObject?,
            locale: JsonObject,
            serveur: JsonObject
    ): Pair<JsonObject, List<String>> =
            fusionnerColonnes(table, colonnes(table, serveur, locale), base, locale, serveur)

    private fun fusionnerColonnes(
            table: String,
            colonnes: List<String>,
            base: JsonObject?,
            locale: JsonObject,
            serveur: JsonObject
    ): Pair<JsonObject, List<String>> {
        val cible = LinkedHashMap<String, JsonElement>(serveur)
        val conflits = mutableListOf<String>()
        for (groupe in groupes(table, colonnes)) {
            fun differe(a: JsonObject, b: JsonObject) = groupe.filter { !memeValeur(table, it, a[it], b[it]) }
            val ecarts = differe(locale, serveur)
            if (ecarts.isEmpty()) continue
            if (base != null && differe(locale, base).isEmpty()) continue // modifié seulement sur le serveur
            if (base != null && differe(serveur, base).isEmpty()) {
                for (c in groupe) locale[c]?.let { cible[c] = it }
                continue
            }
            conflits += ecarts.filter { it !in SANS_QUESTION[table].orEmpty() }
        }
        return JsonObject(cible) to conflits
    }

    /**
     * Colonnes qui se choisissent avec [colonne] : un groupe de champs, ou toute la ligne hors des fiches
     * de patients.
     */
    fun colonnesLiees(table: String, colonne: String, ligne: JsonObject): Set<String> {
        val cles = TablesSynchronisees.table(table)?.let { it.cle + listOfNotNull(it.parent?.colonne) }.orEmpty()
        val toutes = colonnes(table, ligne).filter { it !in cles }
        return groupes(table, toutes).firstOrNull { colonne in it }?.toSet() ?: setOf(colonne)
    }

    /**
     * Table rattachée à un bloc par sa colonne [parent] ; [element] : ce qui y identifie une ligne pour
     * l'utilisateur.
     */
    private class LignesDeBloc(val table: String, val parent: String, val element: String)

    /** Ration ou recette. [nutrition] : colonnes de la ligne principale qui changent le calcul de la ration. */
    private class DefinitionBloc(val racine: String, val nutrition: Set<String>, val lignes: List<LignesDeBloc>) {
        fun lignes(table: String): LignesDeBloc = lignes.first { it.table == table }
    }

    private val BLOCS = listOf(
            DefinitionBloc(
                    "RATIONS", setOf("coef", "poids", "espece", "etapeEvolutive", "refRationParente"),
                    listOf(
                            LignesDeBloc("ALIMENTS", "refRation", "refAlimUnif"),
                            LignesDeBloc("RATION_SUPPLEMENTAL_VARIABLES", "idRation", "variableKind")
                    )
            ),
            DefinitionBloc(
                    "RECETTES", setOf("espece"), listOf(LignesDeBloc("ALIMENTS_RECETTES", "refRecipe", "refAlimUnif"))
            )
    )

    private fun definition(racine: String): DefinitionBloc? = BLOCS.firstOrNull { it.racine == racine }

    /** Ligne principale du bloc (ration, recette) auquel appartient la ligne ; null hors d'un bloc. */
    fun racineDeBloc(table: String, cle: String, ligne: JsonObject?): CleLigne? {
        for (b in BLOCS) {
            if (table == b.racine) return CleLigne(table, cle)
            val enfant = b.lignes.firstOrNull { it.table == table } ?: continue
            val id = ligne?.texte(enfant.parent)
                    ?: TablesSynchronisees.requise(table).cle.indexOf(enfant.parent).takeIf { it >= 0 }
                            ?.let { CleSync.valeurs(cle).getOrNull(it)?.toString() }
                    ?: return null
            return CleLigne(b.racine, CleSync.simple(id))
        }
        return null
    }

    /** Tables des lignes d'un bloc, avec leur colonne vers la ligne principale. */
    fun lignesDeBloc(racine: String): List<Pair<String, String>> =
            definition(racine)?.lignes.orEmpty().map { it.table to it.parent }

    private class Bloc(
            val definition: DefinitionBloc,
            val cle: String,
            val racine: JsonObject,
            lignes: List<Pair<CleLigne, JsonObject>>
    ) {
        /**
         * Lignes par (table, aliment ou variable) : deux lignes du même aliment sont la même, quel que soit
         * leur identifiant.
         */
        val elements: Map<Pair<String, String>, Pair<CleLigne, JsonObject>> = lignes.associateBy { (k, l) ->
            k.table to (l.texte(definition.lignes(k.table).element) ?: k.cle)
        }

        fun lignes(): Lignes = mapOf(CleLigne(definition.racine, cle) to racine) + elements.values
    }

    private fun memeElement(
            definition: DefinitionBloc,
            a: Pair<CleLigne, JsonObject>,
            b: Pair<CleLigne, JsonObject>
    ): Boolean {
        val table = a.first.table
        val hors = setOf("uuid", definition.lignes(table).parent)
        return colonnes(table, a.second, b.second).all {
            it in hors || memeValeur(table, it, a.second[it], b.second[it])
        }
    }

    /** Vrai si tout ce que [version] change dans la composition de [base] est aussi dans [autre]. */
    private fun compositionContenue(base: Bloc, version: Bloc, autre: Bloc): Boolean {
        val d = base.definition
        for (c in d.nutrition) {
            if (memeValeur(d.racine, c, version.racine[c], base.racine[c])) continue
            if (!memeValeur(d.racine, c, version.racine[c], autre.racine[c])) return false
        }
        for (e in base.elements.keys + version.elements.keys) {
            val avant = base.elements[e]
            val ici = version.elements[e]
            if (avant == null && ici == null || avant != null && ici != null && memeElement(d, avant, ici)) continue
            val la = autre.elements[e]
            if (ici == null && la == null || ici != null && la != null && memeElement(d, ici, la)) continue
            return false
        }
        return true
    }

    private fun memeComposition(a: Bloc, b: Bloc): Boolean =
            a.definition.nutrition.all { memeValeur(a.definition.racine, it, a.racine[it], b.racine[it]) } &&
                    a.elements.keys == b.elements.keys &&
                    a.elements.all { (k, l) -> memeElement(a.definition, l, b.elements.getValue(k)) }

    private fun memeBloc(a: Bloc, b: Bloc): Boolean =
            memeComposition(a, b) && memeLigne(a.definition.racine, a.racine, b.racine)

    private fun fusionnerBloc(
            base: Bloc?,
            locale: Bloc,
            serveur: Bloc,
            copie: Copie,
            cible: MutableMap<CleLigne, JsonObject>,
            conflits: MutableList<ConflitFusion>
    ) {
        val d = serveur.definition
        val id = CleLigne(d.racine, serveur.cle)
        val descriptives = colonnes(d.racine, serveur.racine, locale.racine).filter { it !in d.nutrition }
        val (racine, champs) = fusionnerColonnes(d.racine, descriptives, base?.racine, locale.racine, serveur.racine)

        val garderServeur = if (base == null) memeComposition(locale, serveur)
        else compositionContenue(base, locale, serveur)
        val garderLocale = !garderServeur && base != null && compositionContenue(base, serveur, locale)
        if (garderLocale) {
            cible[id] = JsonObject(racine + d.nutrition.mapNotNull { c -> locale.racine[c]?.let { c to it } })
            cible += alignerLignes(locale, serveur, copie.nouvelId)
        } else {
            cible[id] = racine
            serveur.elements.values.forEach { (k, l) -> cible[k] = l }
        }
        if (!garderServeur && !garderLocale) {
            // Composée des deux côtés : la ration du serveur reste, celle d'ici est gardée à côté.
            val (cleCopie, lignes) = dupliquer(locale, copie)
            cible += lignes
            conflits += ConflitFusion(TypeConflit.RATION_DOUBLE, id, "server", locale.racine, copie = cleCopie)
        } else if (champs.isNotEmpty()) {
            conflits += ConflitFusion(TypeConflit.MODIFICATION, id, "server", locale.racine, champs = champs)
        }
    }

    /**
     * Lignes de la composition d'ici, avec l'identifiant du serveur pour un aliment qu'il connaît
     * déjà : la même ligne n'est pas supprimée puis recréée sous un autre identifiant.
     */
    private fun alignerLignes(locale: Bloc, serveur: Bloc, nouvelId: () -> String): Lignes {
        val resultat = LinkedHashMap<CleLigne, JsonObject>()
        val restantes = mutableListOf<Pair<CleLigne, JsonObject>>()
        for ((element, ligne) in locale.elements) {
            val connue = serveur.elements[element]
            if (connue == null) restantes += ligne
            else resultat[connue.first] = JsonObject(connue.second + ligne.second.filterKeys { it != "uuid" })
        }
        for ((k, l) in restantes) {
            if (k !in resultat) resultat[k] = l
            else {
                val id = nouvelId()
                resultat[CleLigne(k.table, CleSync.simple(id))] = JsonObject(l + ("uuid" to JsonPrimitive(id)))
            }
        }
        return resultat
    }

    /**
     * La ration (ou recette) [racine] avec la composition, les réglages et la description de sa
     * seconde version [copie] : elle garde son nom, son numéro et son rôle, et un aliment qu'elle
     * avait déjà garde sa ligne. [lignes] : les deux rations. Null si l'une manque.
     */
    fun reprendreComposition(racine: CleLigne, copie: CleLigne, lignes: Lignes, nouvelId: () -> String): Lignes? {
        val blocs = blocs(lignes)
        val originale = blocs[racine] ?: return null
        val seconde = blocs[copie] ?: return null
        val d = originale.definition
        val id = originale.racine["uuid"] ?: return null
        val deplacees = seconde.elements.values.map { (k, l) -> rattacher(d, k.table, l, id, nouvelId) }
        val principale = JsonObject(
                originale.racine + (d.nutrition + "description").associateWith { seconde.racine[it] ?: JsonNull }
        )
        return mapOf(racine to principale) +
                alignerLignes(Bloc(d, racine.cle, principale, deplacees), originale, nouvelId)
    }

    /** Copie de la [ligne] d'un bloc, rattachée à la ligne principale [idRacine], sous un nouvel identifiant. */
    private fun rattacher(
            d: DefinitionBloc, table: String, ligne: JsonObject, idRacine: JsonElement, nouvelId: () -> String
    ): Pair<CleLigne, JsonObject> {
        val definition = TablesSynchronisees.requise(table)
        val copie = LinkedHashMap<String, JsonElement>(ligne)
        copie[d.lignes(table).parent] = idRacine
        if ("uuid" in definition.cle) copie["uuid"] = JsonPrimitive(nouvelId())
        val rattachee = JsonObject(copie)
        return CleLigne(table, CleSync.deLigne(definition, rattachee)) to rattachee
    }

    /** Colonnes de la ligne principale qui changent le calcul d'une ration ou d'une recette. */
    fun reglagesDeBloc(racine: String): Set<String> = definition(racine)?.nutrition.orEmpty()

    /**
     * La ration (ou recette) [bloc] sous de nouveaux identifiants : clé de la ligne principale, et toutes
     * ses lignes.
     */
    private fun dupliquer(bloc: Bloc, copie: Copie): Pair<String, Lignes> {
        val d = bloc.definition
        val id = copie.nouvelId()
        val valeurId = JsonPrimitive(id)
        val racine = LinkedHashMap<String, JsonElement>(bloc.racine)
        racine["uuid"] = valeurId
        racine["name"] = JsonPrimitive(copie.nom(bloc.racine.texte("name").orEmpty()))
        if (d.racine == "RATIONS") {
            // La ration en cours de l'animal reste celle du serveur.
            racine["actual"] = JsonPrimitive(false)
            racine["number"] = JsonPrimitive(copie.numero(bloc.racine))
            if (bloc.racine.texte("refRationParente") != null) {
                // Étape d'un plan évolutif : son nom affiché vient de son libellé.
                racine["nomLibre"] = JsonPrimitive(copie.nom(bloc.racine.texte("nomLibre").orEmpty()).trim())
            }
        }
        val cle = CleSync.simple(id)
        val lignes = bloc.elements.values.map { (k, l) -> rattacher(d, k.table, l, valeurId, copie.nouvelId) }
        return cle to mapOf(CleLigne(d.racine, cle) to JsonObject(racine)) + lignes
    }

    /**
     * Fusionne les lignes d'une fiche (un animal et ses pesées, une consultation et ses rations, une
     * seule ligne…). Les trois états portent sur les mêmes lignes : une ligne absente d'un état y
     * est supprimée ou n'y est pas encore créée.
     */
    fun fusionner(base: Lignes, locale: Lignes, serveur: Lignes, copie: Copie): ResultatFusion {
        val cible = LinkedHashMap<CleLigne, JsonObject>()
        val conflits = mutableListOf<ConflitFusion>()
        val racines = LinkedHashSet<CleLigne>()
        for (k in base.keys + serveur.keys + locale.keys) {
            val racine = racineDeBloc(k.table, k.cle, serveur[k] ?: locale[k] ?: base[k])
            if (racine != null) {
                racines += racine
                continue
            }
            val b = base[k]
            val l = locale[k]
            val s = serveur[k]
            if (l != null && s != null) {
                val (ligne, champs) = fusionnerLigne(k.table, b, l, s)
                cible[k] = ligne
                if (champs.isNotEmpty()) {
                    conflits += ConflitFusion(TypeConflit.MODIFICATION, k, "server", l, champs = champs)
                }
                continue
            }
            // Créée d'un seul côté, ou supprimée de l'autre : la suppression ne l'emporte que sur une ligne intacte.
            val restante = l ?: s ?: continue
            if (b != null && memeLigne(k.table, b, restante)) continue
            cible[k] = restante
            if (b != null) conflits += suppressionEcartee(k, if (l == null) "server" else "local")
        }
        val (deBase, locaux, duServeur) = listOf(base, locale, serveur).map(::blocs)
        for (r in racines) {
            val b = deBase[r]
            val l = locaux[r]
            val s = duServeur[r]
            if (l != null && s != null) {
                fusionnerBloc(b, l, s, copie, cible, conflits)
                continue
            }
            val restant = l ?: s ?: continue
            if (b != null && memeBloc(b, restant)) continue
            cible += restant.lignes()
            if (b != null) conflits += suppressionEcartee(r, if (l == null) "server" else "local")
        }
        // Ligne gardée malgré sa suppression de l'autre côté : tout ce qui en dépend l'est avec elle.
        for (c in conflits) {
            if (c.type == TypeConflit.SUPPRESSION) {
                remettre(c.ligne, if (c.gardee == "local") locale else serveur, cible)
            }
        }
        remettreParents(cible, conflits, locale, serveur)
        return ResultatFusion(cible, conflits)
    }

    private fun suppressionEcartee(ligne: CleLigne, gardee: String) =
            ConflitFusion(TypeConflit.SUPPRESSION, ligne, gardee, ecartee = null, suppressionEcartee = true)

    /** Rations et recettes de [lignes], par ligne principale. */
    private fun blocs(lignes: Lignes): Map<CleLigne, Bloc> = buildMap {
        for ((racine, membres) in lignes.entries.groupBy { (k, l) -> racineDeBloc(k.table, k.cle, l) }) {
            val definition = racine?.let { definition(it.table) } ?: continue
            val principale = lignes[racine] ?: continue
            val rattachees = membres.filter { it.key != racine }.map { it.key to it.value }
            put(racine, Bloc(definition, racine.cle, principale, rattachees))
        }
    }

    /**
     * Une ligne gardée dont la ligne parente a été supprimée de l'autre côté (ration modifiée dans
     * une consultation supprimée) : la fiche parente est remise avec tout ce qu'elle contenait.
     */
    private fun remettreParents(
            cible: MutableMap<CleLigne, JsonObject>,
            conflits: MutableList<ConflitFusion>,
            locale: Lignes,
            serveur: Lignes
    ) {
        while (true) {
            val manquant = cible.entries.firstNotNullOfOrNull { (k, l) ->
                parent(k.table, l)?.takeIf { it !in cible && (it in locale || it in serveur) }
            } ?: return
            val (version, gardee) = if (manquant in locale) locale to "local" else serveur to "server"
            val remises = remettre(manquant, version, cible)
            conflits.removeAll { it.type == TypeConflit.SUPPRESSION && it.ligne in remises }
            conflits += suppressionEcartee(manquant, gardee)
        }
    }

    /** Remet dans [cible] la ligne [racine] de [version] et toutes celles qui en dépendent ; retourne leurs clés. */
    private fun remettre(racine: CleLigne, version: Lignes, cible: MutableMap<CleLigne, JsonObject>): Set<CleLigne> {
        val remises = linkedSetOf(racine)
        // Table par table, dans l'ordre topologique.
        for ((k, l) in version.entries.sortedBy { TablesSynchronisees.requise(it.key.table).rang }) {
            if (parent(k.table, l) in remises) remises += k
        }
        for (k in remises) if (k !in cible) version[k]?.let { cible[k] = it }
        return remises
    }

    /** Ligne parente (lien d'appartenance) ; null pour une ligne sans parent. */
    fun parent(table: String, ligne: JsonObject): CleLigne? {
        val lien = TablesSynchronisees.table(table)?.parent ?: return null
        val id = ligne.texte(lien.colonne) ?: return null
        return CleLigne(lien.table, CleSync.simple(id))
    }
}
