package fr.vetbrain.vetnutri_mp.Export

import fr.vetbrain.vetnutri_mp.Localization.deuxPoints

/** Un aliment d'une ration exportée : quantité par jour, en grammes. */
data class AlimentExporte(val nom: String, val marque: String, val quantite: Double)

/**
 * Une ration exportée. [repere] est le numéro affiché sur les graphiques (« 1 », « 2 »…, ou « Σ »
 * pour une somme), pour relier les tableaux aux points et aux barres.
 */
data class RationExportee(
    val repere: String,
    val nom: String,
    val consultation: String,
    val actuelle: Boolean,
    val aliments: List<AlimentExporte>
)

/** Image d'un graphique, enregistrée dans l'archive sous [fichier] (chemin relatif). */
data class GraphiqueExporte(val fichier: String, val titre: String)

/** Libellés du document, dans la langue de l'interface. [langueLatex] : langue babel (french, english…). */
data class LibellesExport(
    val graphiques: String,
    val rations: String,
    val aliment: String,
    val marque: String,
    val quantite: String,
    val part: String,
    val total: String,
    val rationActuelle: String,
    val rationProposee: String,
    val consultation: String,
    val virguleDecimale: Boolean,
    val langueLatex: String
)

/** Contenu du document des graphiques de rations. */
data class DocumentGraphiques(
    val titre: String,
    val sousTitre: String,
    val graphiques: List<GraphiqueExporte>,
    val rations: List<RationExportee>
)

/** Document Markdown ou LaTeX des graphiques de rations et des tableaux de leurs aliments. */
object DocumentGraphiquesRations {

    fun markdown(doc: DocumentGraphiques, l: LibellesExport): String = buildString {
        debutMarkdown(doc.titre, doc.sousTitre, l.graphiques, doc.graphiques)
        paragraphe("## ${l.rations}")
        doc.rations.forEach { r ->
            paragraphe("### ${titreRation(r)}")
            paragraphe("${l.consultation}${deuxPoints()} ${r.consultation} — ${etat(r, l)}")
            appendLine("| ${l.aliment} | ${l.marque} | ${l.quantite} | ${l.part} |")
            appendLine("|---|---|---:|---:|")
            lignes(r, l).forEach { ligneMarkdown(it) }
            val (total, part) = totaux(r, l)
            paragraphe("| **${l.total}** | | **$total** | **$part** |")
        }
    }

    fun latex(doc: DocumentGraphiques, l: LibellesExport): String = buildString {
        debutLatex(doc.titre, doc.sousTitre, l.langueLatex, "2cm", l.graphiques, doc.graphiques, hauteur = 0.42)
        paragraphe("\\section*{${tex(l.rations)}}")
        doc.rations.forEach { r ->
            appendLine("\\subsection*{${tex(titreRation(r))}}")
            paragraphe("${tex(l.consultation)}${deuxPoints()} ${tex(r.consultation)} --- ${tex(etat(r, l))}")
            appendLine("\\begin{longtable}{@{}p{0.42\\linewidth}p{0.25\\linewidth}rr@{}}")
            appendLine("\\toprule")
            ligneLatex(listOf(l.aliment, l.marque, l.quantite, l.part).map(::tex))
            appendLine("\\midrule")
            lignes(r, l).forEach { ligne -> ligneLatex(ligne.map(::tex)) }
            appendLine("\\midrule")
            val (total, part) = totaux(r, l)
            appendLine("\\textbf{${tex(l.total)}} & & \\textbf{$total} & \\textbf{$part} \\\\")
            appendLine("\\bottomrule")
            paragraphe("\\end{longtable}")
        }
        appendLine("\\end{document}")
    }

    private fun titreRation(r: RationExportee): String = if (r.repere == "Σ") r.nom else "${r.repere}. ${r.nom}"

    private fun etat(r: RationExportee, l: LibellesExport): String =
        if (r.actuelle) l.rationActuelle else l.rationProposee

    /** Nom, marque, quantité (g/j) et part (%) de chaque aliment. */
    private fun lignes(r: RationExportee, l: LibellesExport): List<List<String>> {
        val total = r.aliments.sumOf { it.quantite }
        return r.aliments.map { a ->
            val part = if (total > 0) a.quantite * 100.0 / total else 0.0
            listOf(a.nom, a.marque, nombre(a.quantite, 1, l), nombre(part, 1, l))
        }
    }

    /** Quantité totale et part totale : 100 % pour une ration non vide, 0 pour une ration sans aliment. */
    private fun totaux(r: RationExportee, l: LibellesExport): Pair<String, String> {
        val total = r.aliments.sumOf { it.quantite }
        return nombre(total, 1, l) to nombre(if (total > 0) 100.0 else 0.0, 0, l)
    }

    private fun nombre(valeur: Double, decimales: Int, l: LibellesExport): String =
        nombreExporte(valeur, decimales, l.virguleDecimale)
}
