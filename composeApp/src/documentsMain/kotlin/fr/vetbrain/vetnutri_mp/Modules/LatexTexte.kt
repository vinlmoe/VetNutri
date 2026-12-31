package fr.vetbrain.vetnutri_mp.Modules

/** Caractères que LaTeX réserve ou ne connaît pas, et leur écriture. */
private val SYMBOLES_LATEX: Map<String, String> = mapOf(
    "\\" to "\\textbackslash{}", "{" to "\\{", "}" to "\\}", "$" to "\\$", "&" to "\\&", "#" to "\\#", "%" to "\\%",
    "_" to "\\_", "^" to "\\textasciicircum{}", "~" to "\\textasciitilde{}", "<" to "\\textless{}",
    ">" to "\\textgreater{}", "\n" to "\\newline ", "\u000b" to "\\newline ", "\u2028" to "\\newline ",
    "\u2029" to "\\newline ", "\t" to " ", "\r" to "", "\u00a0" to "~", "\u202f" to "\\,", "≥" to "$\\geq$",
    "≤" to "$\\leq$", "\u2212" to "$-$", "↓" to "$\\downarrow$", "↑" to "$\\uparrow$", "→" to "$\\rightarrow$",
    "–" to "--", "—" to "---", "’" to "'", "‘" to "`", "“" to "``", "”" to "''", "…" to "\\dots{}",
    "€" to "\\texteuro{}", "µ" to "\\textmu{}", "μ" to "\\textmu{}", "°" to "\\textdegree{}", "×" to "$\\times$",
    "±" to "$\\pm$", "·" to "$\\cdot$", "•" to "\\textbullet{}", "≈" to "$\\approx$", "≠" to "$\\neq$",
    "²" to "\\textsuperscript{2}", "³" to "\\textsuperscript{3}", "¹" to "\\textsuperscript{1}",
    "⁰" to "\\textsuperscript{0}", "⁴" to "\\textsuperscript{4}", "⁵" to "\\textsuperscript{5}",
    "⁶" to "\\textsuperscript{6}", "⁷" to "\\textsuperscript{7}", "⁸" to "\\textsuperscript{8}",
    "⁹" to "\\textsuperscript{9}", "⁺" to "\\textsuperscript{+}", "⁻" to "\\textsuperscript{$-$}",
    "₀" to "\\textsubscript{0}", "₁" to "\\textsubscript{1}", "₂" to "\\textsubscript{2}",
    "₃" to "\\textsubscript{3}", "₄" to "\\textsubscript{4}", "₅" to "\\textsubscript{5}",
    "₆" to "\\textsubscript{6}", "₇" to "\\textsubscript{7}", "₈" to "\\textsubscript{8}",
    "₉" to "\\textsubscript{9}", "α" to "$\\alpha$", "β" to "$\\beta$", "γ" to "$\\gamma$", "δ" to "$\\delta$",
    "ε" to "$\\varepsilon$", "κ" to "$\\kappa$", "λ" to "$\\lambda$", "π" to "$\\pi$", "σ" to "$\\sigma$",
    "τ" to "$\\tau$", "ω" to "$\\omega$", "Δ" to "$\\Delta$", "Σ" to "$\\Sigma$", "Ω" to "$\\Omega$", "‐" to "-",
    "‑" to "-", "′" to "'", "″" to "''", "‰" to "\\textperthousand{}", "™" to "\\texttrademark{}", "ﬁ" to "fi",
    "ﬂ" to "fl", "\u2009" to "\\,"
)

/** Lettres latines absentes des polices de pdfLaTeX. */
private const val SANS_POLICE = "ĦħĸĿŀŉŦŧſ"

/** Caractère sans dessin : commande, sens d'écriture, liaison ou variante d'émoji. */
private fun invisible(code: Int): Boolean =
    code < 32 || code in 127..159 || code == 0xAD || code in 0x200B..0x200F || code in 0x2028..0x202E ||
        code in 0x2060..0x206F || code in 0xFE00..0xFE0F || code == 0xFEFF || code in 0xD800..0xDFFF

/** « C18:2 » : babel mettrait une espace devant ce deux-points. */
private val DEUX_POINTS_COLLES = Regex("""(?<=[^\s\u00a0\u202f]):(?=\S)""")

/**
 * Texte écrit pour LaTeX. Un caractère que pdfLaTeX ne sait pas écrire (émoji, chinois…) passe par `\vncaractere`, de
 * vetnutri.sty ; [seul] : le texte se colle dans un document qui ne le charge pas, et le choix entre ce caractère et
 * « ? » y est écrit en entier.
 */
internal fun echapperLatex(texte: String, seul: Boolean = false): String {
    val colles = DEUX_POINTS_COLLES.findAll(texte).mapTo(HashSet()) { it.range.first }
    val rares = StringBuilder()
    return buildString {
        // Le moteur est reconnu à \Umathchar, que pdfLaTeX n'a pas
        fun ecrireRares() {
            if (rares.isEmpty()) return
            append("\\ifdefined\\Umathchar ").append(rares)
            append("\\else ").append("?".repeat(rares.count { !it.isLowSurrogate() })).append("\\fi{}")
            rares.clear()
        }
        var i = 0
        while (i < texte.length) {
            val double = texte[i].isHighSurrogate() && i + 1 < texte.length && texte[i + 1].isLowSurrogate()
            val signe = texte.substring(i, if (double) i + 2 else i + 1)
            val code = if (!double) signe[0].code
            else 0x10000 + ((signe[0].code - 0xD800) shl 10) + (signe[1].code - 0xDC00)
            val connu = if (double) null else SYMBOLES_LATEX[signe]
            val rare = connu == null && i !in colles && (code > 383 || signe in SANS_POLICE)
            if (!rare || !seul) ecrireRares()
            when {
                i in colles -> append("\\string:")
                signe == "-" && texte.getOrNull(i + 1) == '-' -> append("-{}")
                connu != null -> append(connu)
                invisible(code) -> Unit
                rare -> if (seul) rares.append(signe) else append("\\vncaractere{${code.toString(16).uppercase()}}")
                else -> append(signe)
            }
            i += signe.length
        }
        ecrireRares()
    }
}

/** Premier texte après « \\ », qui prendrait un crochet ou une étoile pour une option. */
private fun apresSaut(code: String): String = if (code.startsWith('[') || code.startsWith('*')) "{}$code" else code

/**
 * Tableau « booktabs » à la largeur du texte ; au-delà de 25 lignes, coupé entre les pages. [seul] : voir
 * [echapperLatex].
 */
internal fun TableauModule.latex(seul: Boolean = false): String {
    fun echapper(texte: String) = echapperLatex(texte, seul)
    val n = colonnes.size
    val droites = colonnes.map { it.aDroite }
    val corps = lignes.flatMapIndexed { i, l ->
        buildList {
            intertitre(i)?.let {
                if (i > 0) add("\\addlinespace")
                add("\\multicolumn{$n}{@{}l}{\\textit{${echapper(it)}}} \\\\*")
            }
            if (l.gras && lignes.getOrNull(i - 1)?.gras != true) add("\\midrule")
            val cellules = l.cellules.joinToString(" & ") { if (l.gras) "\\textbf{${echapper(it)}}" else echapper(it) }
            add(apresSaut(cellules) + " \\\\")
        }
    }
    val entete = if (!avecEntetes) emptyList() else listOf(
        colonnes.withIndex().joinToString(" & ") { (j, c) -> enTete(c, j, seul) } + " \\\\", "\\midrule"
    )
    // Un simple numéro devant le nom : c'est le nom qui prend la place libre
    val nom = if (n > 2 && !droites[1] && lignes.isNotEmpty() && lignes.all { it.cellules[0].length <= 4 }) 1 else 0
    val style = when {
        n > 10 -> "{\\scriptsize\\setlength{\\tabcolsep}{2pt}"
        n > 6 -> "{\\footnotesize\\setlength{\\tabcolsep}{3pt}"
        else -> "{\\small"
    }
    fun large(part: String) = ">{\\raggedright\\arraybackslash}p{$part\\linewidth}"
    val formats = droites.mapTo(mutableListOf<String>()) { if (it) "r" else "l" }
    val long = lignes.size > 25
    val code = if (long) {
        formats[nom] = large(
            when {
                n > 10 -> "0.14"
                n > 6 -> "0.21"
                n > 4 -> "0.3"
                else -> "0.45"
            }
        )
        if (n > 6 && !droites.last()) formats[n - 1] = large("0.15")
        listOf(
            "$style\\setlength{\\LTleft}{0pt}\\setlength{\\LTright}{\\fill}",
            "\\begin{longtable}{@{}${formats.joinToString("")}@{}}", "\\toprule"
        ) + entete + listOf("\\endhead", "\\bottomrule", "\\endfoot") + corps + "\\end{longtable}}"
    } else {
        val souple = ">{\\raggedright\\arraybackslash}X"
        if (n == 2 && !avecEntetes) formats[1] = souple else formats[nom] = souple
        // Un texte long ailleurs qu'en première colonne se partage la largeur avec elle
        if (n > 2) {
            for (j in 1 until n) if (!droites[j] && lignes.any { it.cellules[j].length > 35 }) formats[j] = souple
        }
        if (n > 6 && !droites.last()) formats[n - 1] = large("0.15")
        listOf(
            "\\noindent", style, "\\begin{tabularx}{\\linewidth}{@{}${formats.joinToString("")}@{}}", "\\toprule"
        ) + entete + corps + listOf("\\bottomrule", "\\end{tabularx}}")
    }
    val bas = if (notes.isEmpty()) emptyList() else listOf(
        if (long) "" else "\\par\\smallskip",
        "{\\footnotesize\\noindent ${notes.joinToString(" ") { echapper(it) }}\\par}"
    )
    return (code + bas).joinToString("\n", postfix = "\n")
}

/** En-tête long ou de plusieurs lignes : empilé, pour ne pas élargir la colonne. */
private fun enTete(c: Colonne, rang: Int, seul: Boolean): String {
    val lignes = c.entete.split('\n').flatMap { ligne ->
        if (ligne.length <= 11 || rang == 0) listOf(ligne)
        else ligne.split(' ').fold(emptyList<String>()) { coupees, mot ->
            val derniere = coupees.lastOrNull()
            if (derniere == null || derniere.length + 1 + mot.length > 11) coupees + mot
            else coupees.dropLast(1) + "$derniere $mot"
        }
    }
    val textes = lignes.map { apresSaut(echapperLatex(it, seul)) }
    val contenu = textes.singleOrNull()
        ?: "\\shortstack[${if (c.aDroite) "r" else "l"}]{${textes.joinToString("\\\\")}}"
    return "\\textbf{$contenu}"
}
