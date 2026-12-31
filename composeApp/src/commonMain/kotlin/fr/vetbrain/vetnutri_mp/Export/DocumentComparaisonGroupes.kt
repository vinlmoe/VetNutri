package fr.vetbrain.vetnutri_mp.Export

import fr.vetbrain.vetnutri_mp.Data.StatistiquesBoite
import kotlin.math.abs

/** Statistiques d'une mesure (densité, protéines…) pour les deux groupes ; null = aucune valeur. */
data class MesureStatistiques(val titre: String, val groupeA: StatistiquesBoite?, val groupeB: StatistiquesBoite?)

/** Aliments d'un groupe : nom et marque. */
data class GroupeExporte(val nom: String, val aliments: List<Pair<String, String>>)

/** Libellés des statistiques, dans la langue de l'interface. [langueLatex] : langue babel (french, english…). */
data class LibellesStatistiques(
    val statistiques: String,
    val mesure: String,
    val groupe: String,
    val moyenne: String,
    val ecartType: String,
    val minimum: String,
    val mediane: String,
    val maximum: String,
    val aliments: String,
    val aliment: String,
    val marque: String,
    val virguleDecimale: Boolean,
    val langueLatex: String
)

/** Comparaison de deux groupes d'aliments : statistiques de chaque mesure des boîtes à moustaches. */
data class ComparaisonExportee(
    val mesures: List<MesureStatistiques>,
    val groupeA: GroupeExporte,
    val groupeB: GroupeExporte
)

/**
 * Sections Markdown ou LaTeX de la comparaison de deux groupes d'aliments (tableau des statistiques,
 * puis les aliments de chaque groupe), insérées dans le document des graphiques des aliments.
 */
object DocumentComparaisonGroupes {
    private const val VALEUR_ABSENTE = "—"

    fun markdown(c: ComparaisonExportee, l: LibellesStatistiques): String = buildString {
        paragraphe("## ${l.statistiques}")
        appendLine(colonnes(l).joinToString(" | ", "| ", " |"))
        appendLine("|---|---|" + "---:|".repeat(8))
        lignes(c, l).forEach { ligneMarkdown(it) }
        appendLine()
        listOf(c.groupeA, c.groupeB).forEach { g ->
            paragraphe("## ${l.aliments} — ${g.nom}")
            appendLine("| ${l.aliment} | ${l.marque} |")
            appendLine("|---|---|")
            g.aliments.forEach { ligneMarkdown(it.toList()) }
            appendLine()
        }
    }

    fun latex(c: ComparaisonExportee, l: LibellesStatistiques): String = buildString {
        appendLine("\\section*{${tex(l.statistiques)}}")
        appendLine("{\\small")
        tableauLatex("p{0.2\\linewidth}l" + "r".repeat(8), colonnes(l), lignes(c, l)) {
            if (it == VALEUR_ABSENTE) "---" else tex(it)
        }
        paragraphe("}")
        listOf(c.groupeA, c.groupeB).forEach { g ->
            appendLine("\\section*{${tex(l.aliments)} --- ${tex(g.nom)}}")
            tableauLatex(
                "p{0.6\\linewidth}p{0.35\\linewidth}", listOf(l.aliment, l.marque), g.aliments.map { it.toList() },
                repete = false
            )
            appendLine()
        }
    }

    private fun colonnes(l: LibellesStatistiques) =
        listOf(l.mesure, l.groupe, "n", l.moyenne, l.ecartType, l.minimum, "Q1", l.mediane, "Q3", l.maximum)

    /** Une ligne par mesure et par groupe ; [VALEUR_ABSENTE] quand le groupe n'a pas de valeur. */
    private fun lignes(c: ComparaisonExportee, l: LibellesStatistiques): List<List<String>> = c.mesures.flatMap { m ->
        listOf(c.groupeA.nom to m.groupeA, c.groupeB.nom to m.groupeB).map { (groupe, s) ->
            val valeurs = if (s == null) List(8) { VALEUR_ABSENTE }
            else listOf(s.n.toString()) +
                listOf(s.moyenne, s.ecartType, s.minimum, s.q1, s.mediane, s.q3, s.maximum).map { nombre(it, l) }
            listOf(m.titre, groupe) + valeurs
        }
    }

    /** Trois chiffres significatifs environ : 1234, 123, 12,3, 1,23. */
    internal fun nombre(valeur: Double, l: LibellesStatistiques): String {
        val decimales = when {
            abs(valeur) >= 100 -> 0
            abs(valeur) >= 10 -> 1
            else -> 2
        }
        return nombreExporte(valeur, decimales, l.virguleDecimale)
    }
}
