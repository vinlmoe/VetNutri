package fr.vetbrain.vetnutri_mp.Export

/**
 * Aliment, ration ou somme représenté sur les graphiques : [repere] est le numéro des points et des
 * barres (« 1 », « R2 », « Σ »), [detail] la marque d'un aliment ou le type d'une ration.
 */
data class ElementGraphiqueExporte(val repere: String, val nom: String, val detail: String)

/**
 * Tableau exporté (heatmap, analyse détaillée) : [entetes] commence par l'en-tête de la colonne
 * des libellés ; chaque ligne a autant de cellules que d'en-têtes. [note] explique les valeurs.
 */
data class TableauExporte(
    val titre: String,
    val note: String,
    val entetes: List<String>,
    val lignes: List<List<String>>
)

/** Libellés du document, dans la langue de l'interface. */
data class LibellesExportAliments(
    val graphiques: String,
    val elements: String,
    val numero: String,
    val detail: String,
    val statistiques: LibellesStatistiques
)

/** Contenu du document des graphiques d'aliments ; [comparaison] est null si la comparaison A/B n'est pas exportée. */
data class DocumentAliments(
    val titre: String,
    val sousTitre: String,
    val graphiques: List<GraphiqueExporte>,
    val elements: List<ElementGraphiqueExporte>,
    val tableaux: List<TableauExporte> = emptyList(),
    val comparaison: ComparaisonExportee?
)

/**
 * Document Markdown ou LaTeX des graphiques des aliments : les images, la liste des aliments et
 * rations numérotés comme sur les graphiques, et les statistiques des boîtes à moustaches quand la
 * comparaison A/B est exportée.
 */
object DocumentGraphiquesAliments {
    /** Colonnes de valeurs par bloc en LaTeX : au-delà, le tableau est coupé pour tenir dans la largeur de la page. */
    private const val COLONNES_PAR_BLOC_LATEX = 8

    fun markdown(doc: DocumentAliments, l: LibellesExportAliments): String = buildString {
        debutMarkdown(doc.titre, doc.sousTitre, l.graphiques, doc.graphiques)
        if (doc.elements.isNotEmpty()) {
            paragraphe("## ${l.elements}")
            appendLine("| ${l.numero} | ${l.statistiques.aliment} | ${l.detail} |")
            appendLine("|---:|---|---|")
            doc.elements.forEach { ligneMarkdown(listOf(it.repere, it.nom, it.detail)) }
            appendLine()
        }
        doc.tableaux.forEach { t ->
            paragraphe("## ${t.titre}")
            if (t.note.isNotBlank()) paragraphe(t.note)
            ligneMarkdown(t.entetes)
            appendLine("|---|" + "---:|".repeat(t.entetes.size - 1))
            t.lignes.forEach { ligneMarkdown(it) }
            appendLine()
        }
        doc.comparaison?.let { append(DocumentComparaisonGroupes.markdown(it, l.statistiques)) }
    }

    fun latex(doc: DocumentAliments, l: LibellesExportAliments): String = buildString {
        debutLatex(
            doc.titre, doc.sousTitre, l.statistiques.langueLatex, "1.8cm", l.graphiques, doc.graphiques, hauteur = 0.8
        )
        if (doc.elements.isNotEmpty()) {
            appendLine("\\section*{${tex(l.elements)}}")
            tableauLatex(
                "rp{0.55\\linewidth}p{0.3\\linewidth}",
                listOf(l.numero, l.statistiques.aliment, l.detail),
                doc.elements.map { listOf(it.repere, it.nom, it.detail) }
            )
            appendLine()
        }
        doc.tableaux.forEach { tableauEnBlocs(it) }
        doc.comparaison?.let { append(DocumentComparaisonGroupes.latex(it, l.statistiques)) }
        appendLine("\\end{document}")
    }

    /** Tableau coupé en blocs de [COLONNES_PAR_BLOC_LATEX] colonnes, celle des libellés étant répétée. */
    private fun StringBuilder.tableauEnBlocs(t: TableauExporte) {
        appendLine("\\section*{${tex(t.titre)}}")
        if (t.note.isNotBlank()) paragraphe(tex(t.note))
        val blocs = t.entetes.indices.drop(1).chunked(COLONNES_PAR_BLOC_LATEX).ifEmpty { listOf(emptyList()) }
        blocs.forEach { bloc ->
            val colonnes = listOf(0) + bloc
            appendLine("{\\small")
            tableauLatex(
                "p{0.28\\linewidth}" + "r".repeat(bloc.size),
                colonnes.map { t.entetes[it] },
                t.lignes.map { ligne -> colonnes.map { ligne.getOrElse(it) { "" } } }
            ) { if (it == "-") "--" else tex(it) }
            paragraphe("}")
        }
    }
}
