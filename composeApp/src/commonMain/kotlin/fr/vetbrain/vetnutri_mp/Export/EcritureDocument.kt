package fr.vetbrain.vetnutri_mp.Export

import fr.vetbrain.vetnutri_mp.Utils.TextUtils

// Écriture commune aux documents Markdown et LaTeX des graphiques : début du document, tableaux, échappement, nombres.

/** Titre, sous-titre s'il y en a un, puis les images. */
internal fun StringBuilder.debutMarkdown(
    titre: String,
    sousTitre: String,
    titreGraphiques: String,
    graphiques: List<GraphiqueExporte>
) {
    paragraphe("# $titre")
    if (sousTitre.isNotBlank()) paragraphe(sousTitre)
    if (graphiques.isEmpty()) return
    paragraphe("## $titreGraphiques")
    graphiques.forEach { g ->
        paragraphe("![${g.titre}](${g.fichier})")
        paragraphe("*${g.titre}*")
    }
}

/** Ligne suivie d'une ligne vide. */
internal fun StringBuilder.paragraphe(texte: String) {
    appendLine(texte)
    appendLine()
}

/** Ligne d'un tableau Markdown, cellules échappées. */
internal fun StringBuilder.ligneMarkdown(cellules: List<String>) {
    appendLine(cellules.joinToString(" | ", "| ", " |") { md(it) })
}

/** Préambule, titre, puis les images hautes au plus de [hauteur] fois la page. [marge] : marges de la page. */
internal fun StringBuilder.debutLatex(
    titre: String,
    sousTitre: String,
    langue: String,
    marge: String,
    titreGraphiques: String,
    graphiques: List<GraphiqueExporte>,
    hauteur: Double
) {
    appendLine("\\documentclass[11pt,a4paper]{article}")
    appendLine("\\usepackage[utf8]{inputenc}")
    appendLine("\\usepackage[T1]{fontenc}")
    appendLine("\\usepackage[$langue]{babel}")
    appendLine("\\usepackage[margin=$marge]{geometry}")
    listOf("graphicx", "booktabs", "longtable", "float").forEach { appendLine("\\usepackage{$it}") }
    appendLine()
    appendLine("\\title{${tex(titre)}}")
    appendLine("\\author{}")
    paragraphe("\\date{${tex(sousTitre)}}")
    appendLine("\\begin{document}")
    paragraphe("\\maketitle")
    if (graphiques.isEmpty()) return
    paragraphe("\\section*{${tex(titreGraphiques)}}")
    graphiques.forEach { g ->
        appendLine("\\begin{figure}[H]")
        appendLine("  \\centering")
        appendLine("  \\includegraphics[width=\\linewidth,height=$hauteur\\textheight,keepaspectratio]{${g.fichier}}")
        appendLine("  \\caption*{${tex(g.titre)}}")
        paragraphe("\\end{figure}")
    }
}

/**
 * Tableau LaTeX à filets, une ligne par élément de [lignes], dont [cellule] écrit chaque cellule. [repete] : les
 * [entetes] reviennent en haut de chaque page.
 */
internal fun StringBuilder.tableauLatex(
    colonnes: String,
    entetes: List<String>,
    lignes: List<List<String>>,
    repete: Boolean = true,
    cellule: (String) -> String = ::tex
) {
    appendLine("\\begin{longtable}{@{}$colonnes@{}}")
    appendLine("\\toprule")
    ligneLatex(entetes.map(::tex))
    appendLine("\\midrule")
    if (repete) appendLine("\\endhead")
    lignes.forEach { ligne -> ligneLatex(ligne.map(cellule)) }
    appendLine("\\bottomrule")
    appendLine("\\end{longtable}")
}

/** Ligne d'un tableau LaTeX, cellules déjà échappées. */
internal fun StringBuilder.ligneLatex(cellules: List<String>) {
    appendLine(cellules.joinToString(" & ", postfix = " \\\\"))
}

/** Texte sûr dans une cellule de tableau Markdown. */
internal fun md(texte: String): String = texte.replace("|", "\\|").replace("\n", " ")

/** Texte sûr en LaTeX (caractères spéciaux échappés). */
internal fun tex(texte: String): String = buildString {
    texte.forEach { c ->
        when (c) {
            '\\' -> append("\\textbackslash{}")
            '&', '%', '$', '#', '_', '{', '}' -> append('\\').append(c)
            '~' -> append("\\textasciitilde{}")
            '^' -> append("\\textasciicircum{}")
            'Σ' -> append("\$\\Sigma\$")
            '\n' -> append(' ')
            else -> append(c)
        }
    }
}

/** Nombre arrondi à [decimales] chiffres, à virgule si la langue du document le veut. */
internal fun nombreExporte(valeur: Double, decimales: Int, virgule: Boolean): String =
    TextUtils.formatDecimal(valeur, decimales).let { if (virgule) it.replace('.', ',') else it }
