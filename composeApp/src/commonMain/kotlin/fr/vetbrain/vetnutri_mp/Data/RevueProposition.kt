package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Sync.TablesSynchronisees
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Écart d'une case avec la fiche partagée actuelle. */
enum class NatureCellule { INCHANGEE, MODIFIEE, AJOUTEE, RETIREE }

/**
 * Une case de la revue d'une proposition : une colonne de la fiche ([colonne]), ou une ligne
 * enfant entière (sa seule colonne de valeur dans [colonne] ; null : la ligne ne vaut que par
 * sa présence, comme une espèce). [avant] : fiche partagée actuelle ; [apres] : proposition.
 */
data class CelluleRevue(
        val index: Int,
        val table: String,
        /** Clé de la ligne dans sa table ; vide pour la ligne de la fiche. */
        val cle: String,
        val ligne: JsonObject,
        val colonne: String?,
        val avant: JsonElement?,
        val apres: JsonElement?,
        val nature: NatureCellule,
        /** Faux : la case ne s'écarte pas seule (colonne d'une fiche nouvelle). */
        val refusable: Boolean,
        /** Fiche partagée modifiée directement : une valeur inchangée se corrige aussi. */
        val editable: Boolean = false
) {
    val changee: Boolean get() = nature != NatureCellule.INCHANGEE

    /** La valeur proposée peut être retouchée par l'administrateur. */
    val retouchable: Boolean
        get() = colonne != null && (editable || nature == NatureCellule.MODIFIEE || nature == NatureCellule.AJOUTEE)

    /** Écartée par l'administrateur ; une case non refusable ne l'est jamais. */
    internal fun ecartee(decision: DecisionCellule): Boolean = refusable && !decision.retenue

    /** Valeur retouchée, si la case se retouche et si elle diffère de la proposition. */
    internal fun retoucheUtile(decision: DecisionCellule): JsonElement? =
            decision.retouche?.takeIf { retouchable && !ComparaisonFiche.memeValeur(it, apres) }
}

/** Décision de l'administrateur sur une case : retenue ou écartée, valeur retouchée ou non. */
data class DecisionCellule(val retenue: Boolean = true, val retouche: JsonElement? = null)

/**
 * Revue d'une proposition par l'administrateur : toute la fiche proposée, case par case, avec
 * la valeur actuelle en regard. Chaque écart se retient, s'écarte ou se retouche ; [contenu]
 * donne la fiche finale à accepter. Calcul pur, à partir de la proposition ([propose]) et de
 * ses écarts avec la fiche partagée.
 */
class RevueProposition(
        val table: String,
        val rowId: String,
        val propose: LignesFiche,
        val cellules: List<CelluleRevue>
) {
    /** Cases par table, dans l'ordre de la fiche ; les écarts d'abord dans une table enfant. */
    val parTable: List<Pair<String, List<CelluleRevue>>> =
            cellules.groupBy { it.table }.map { (t, c) -> t to c }

    val changees: List<CelluleRevue> = cellules.filter { it.changee }

    /** Cases qu'une décision peut toucher : les écarts, et toute valeur d'une fiche en édition. */
    private val decidables: List<CelluleRevue> = cellules.filter { it.changee || it.editable }

    private fun decision(decisions: Map<Int, DecisionCellule>, cellule: CelluleRevue): DecisionCellule =
            decisions[cellule.index] ?: DecisionCellule()

    /** Écarts à appliquer à la proposition pour obtenir la fiche décidée. */
    private fun corrections(decisions: Map<Int, DecisionCellule>): List<ChangementFiche> = decidables.mapNotNull { c ->
        val d = decision(decisions, c)
        fun colonne(valeur: JsonElement?) =
                ChangementFiche(c.table, c.cle, NatureChangement.MODIFIEE, c.colonne, c.apres, valeur)
        fun ligne(nature: NatureChangement) = ChangementFiche(c.table, c.cle, nature, ligne = c.ligne)
        if (!c.ecartee(d)) c.retoucheUtile(d)?.let(::colonne)
        else when (c.nature) {
            NatureCellule.MODIFIEE -> colonne(c.avant)
            NatureCellule.AJOUTEE -> ligne(NatureChangement.RETIREE)
            NatureCellule.RETIREE -> ligne(NatureChangement.AJOUTEE)
            NatureCellule.INCHANGEE -> null
        }
    }

    /** La fiche décidée diffère de la proposition (un écart écarté ou une valeur retouchée). */
    fun retouchee(decisions: Map<Int, DecisionCellule>): Boolean = corrections(decisions).isNotEmpty()

    /** Tous les écarts sont écartés : il ne reste rien à accepter (la proposition se refuse). */
    fun rienRetenu(decisions: Map<Int, DecisionCellule>): Boolean =
            changees.isNotEmpty() && ecartees(decisions) == changees.size

    /** Nombre d'écarts écartés. */
    fun ecartees(decisions: Map<Int, DecisionCellule>): Int = changees.count { it.ecartee(decision(decisions, it)) }

    /** Nombre de valeurs retouchées parmi les cases retenues. */
    fun retouchees(decisions: Map<Int, DecisionCellule>): Int = decidables.count { c ->
        val d = decision(decisions, c)
        !c.ecartee(d) && c.retoucheUtile(d) != null
    }

    /** Lignes de la fiche décidée. */
    fun lignes(decisions: Map<Int, DecisionCellule>): LignesFiche =
            ComparaisonFiche.appliquer(table, propose, corrections(decisions))

    /** Fiche décidée au format du serveur (`content` d'une acceptation avec retouche). */
    fun contenu(decisions: Map<Int, DecisionCellule>): JsonObject = buildJsonObject {
        put("table", table)
        put("rowId", rowId)
        put("rows", JsonObject(lignes(decisions).mapValues { (_, l) -> JsonArray(l) }))
    }

    companion object {
        /** Posées par le serveur à chaque version, ou propres à une fiche personnelle : non éditables. */
        private val COLONNES_DU_SERVEUR = setOf("version", "deprecated", "remplacePar", "RefRation")

        /** Fiche partagée [lignes] ouverte pour être corrigée case par case, sans proposition. */
        fun edition(table: String, rowId: String, lignes: LignesFiche): RevueProposition {
            val cellules = construire(table, rowId, lignes, emptyList()).cellules
            return RevueProposition(table, rowId, lignes, cellules.map {
                it.copy(editable = it.colonne != null && it.colonne !in COLONNES_DU_SERVEUR)
            })
        }

        /**
         * Revue de [propose] dont [changements] sont les écarts avec la fiche partagée actuelle
         * (de l'actuelle vers la proposition ; pour une fiche nouvelle, tout est ajouté).
         */
        fun construire(
                table: String,
                rowId: String,
                propose: LignesFiche,
                changements: List<ChangementFiche>
        ): RevueProposition {
            val parTable = changements.groupBy { it.table }
            val cellules = ComparaisonFiche.tables(table, propose).flatMap { t ->
                val cases = casesDeTable(table, t, propose[t].orEmpty(), parTable[t].orEmpty())
                // La fiche garde l'ordre de ses colonnes ; une table enfant montre ses écarts d'abord
                if (t == table) cases else cases.sortedBy { !it.changee }
            }
            return RevueProposition(table, rowId, propose, cellules.mapIndexed { i, c -> c.copy(index = i) })
        }

        /**
         * Cases d'une table. La fiche elle-même ([t] = [racine]) a une case par colonne, et aucune ne
         * s'écarte seule si la fiche est nouvelle. Dans une table enfant, une ligne ajoutée, retirée
         * ou sans colonne de valeur tient en une case.
         */
        private fun casesDeTable(
                racine: String,
                t: String,
                lignes: List<JsonObject>,
                changements: List<ChangementFiche>
        ): List<CelluleRevue> {
            val modifiees = changements.filter { it.nature == NatureChangement.MODIFIEE }
                    .associateBy { it.cle to it.colonne }
            val ajoutees = changements.filter { it.nature == NatureChangement.AJOUTEE }.mapTo(HashSet()) { it.cle }
            val definition = TablesSynchronisees.table(t)
            val horsValeur = definition?.cle.orEmpty() + definition?.colonnesIgnorees.orEmpty()
            fun valeurs(ligne: JsonObject) = ligne.keys.filter { it !in horsValeur }

            val presentes = lignes.flatMap { ligne ->
                val cle = ComparaisonFiche.cle(racine, t, ligne)
                val nouvelle = cle in ajoutees
                val colonnes = valeurs(ligne)
                fun case(
                        colonne: String?,
                        avant: JsonElement?,
                        apres: JsonElement?,
                        nature: NatureCellule,
                        refusable: Boolean
                ) = CelluleRevue(0, t, cle, ligne, colonne, avant, apres, nature, refusable)
                when {
                    t != racine && nouvelle -> {
                        val seule = colonnes.singleOrNull()
                        listOf(case(seule, null, seule?.let { ligne[it] }, NatureCellule.AJOUTEE, true))
                    }
                    t != racine && colonnes.isEmpty() ->
                        listOf(case(null, null, null, NatureCellule.INCHANGEE, false))
                    else -> colonnes.map { colonne ->
                        val valeur = ligne[colonne]
                        val m = modifiees[cle to colonne]
                        when {
                            nouvelle -> case(colonne, null, valeur, NatureCellule.AJOUTEE, false)
                            m != null -> case(colonne, m.avant, m.apres, NatureCellule.MODIFIEE, true)
                            else -> case(colonne, valeur, valeur, NatureCellule.INCHANGEE, false)
                        }
                    }
                }
            }
            val retirees = changements.filter { it.nature == NatureChangement.RETIREE }.mapNotNull { c ->
                c.ligne?.let { ligne ->
                    val seule = valeurs(ligne).singleOrNull()
                    CelluleRevue(
                            0, t, c.cle, ligne, seule, seule?.let { ligne[it] }, null,
                            NatureCellule.RETIREE, refusable = t != racine
                    )
                }
            }
            return presentes + retirees
        }

        /**
         * Valeur saisie par l'administrateur pour une colonne dont [modele] est la valeur connue
         * (proposée, sinon actuelle) : un nombre reste un nombre, un texte un texte ; null si la
         * saisie ne convient pas (texte dans une colonne numérique).
         */
        fun valeurSaisie(texte: String, modele: JsonElement?): JsonElement? {
            val m = (modele as? JsonPrimitive)?.takeIf { it !is JsonNull }
            if (m != null && !m.isString) {
                val n = texte.trim().replace(",", ".")
                n.toLongOrNull()?.let { return JsonPrimitive(it) }
                return n.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { JsonPrimitive(it) }
            }
            if (m == null && texte.isBlank()) return JsonNull
            return JsonPrimitive(texte)
        }
    }
}
