package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.ui.graphics.Color
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.arrondirA
import kotlin.math.roundToInt

/** Logiciel où l'on colle : chacun lit autre chose. */
internal enum class Destination(val cle: String) {
    OFFICE("office"), LATEX("latex"), R("r");

    val libelle: String get() = translate("documents.copie.$cle")
}

/** Ce qui part dans le presse-papiers. */
internal sealed interface Copie {
    /** [largeur] (cm) : celle qu'aura l'image dans le document. */
    class Image(val figure: FigureModule, val largeur: Double) : Copie {
        /** 300 points par pouce à cette largeur. */
        val pointsParPouce: Int get() = (300 * largeur / figure.largeur).roundToInt()
    }

    /** [html] : le même contenu mis en forme, pour un traitement de texte. */
    class Texte(val texte: String, val html: String? = null) : Copie
}

/**
 * Met [copie] dans le presse-papiers et dit s'il l'a prise. Le navigateur n'accepte que pendant un clic : à appeler
 * directement du bouton, sans coroutine.
 */
internal expect fun copier(copie: Copie, fini: (Boolean) -> Unit)

/** Faux si [destination] ne ferait rien de ce qui est montré, ou si ce n'est déjà plus ce qui est choisi. */
internal fun EtatChoix.sePrete(destination: Destination): Boolean = aJour && when (val a = apercu) {
    is Apercu.Image -> destination != Destination.R || a.donnees != null
    is Apercu.Tableau, is Apercu.Texte -> true
    else -> false
}

/** Contenu montré, écrit pour [destination], sans lien avec le logiciel ; null si elle ne [sePrete] pas. */
internal fun EtatChoix.copie(destination: Destination): Copie? = when (val a = apercu) {
    is Apercu.Image -> when (destination) {
        Destination.OFFICE -> Copie.Image(a.figure, largeur)
        Destination.LATEX -> Copie.Texte(a.figure.tikz(largeur))
        Destination.R -> a.donnees?.let { Copie.Texte(it.codeR()) }
    }
    is Apercu.Tableau -> when (destination) {
        Destination.OFFICE -> Copie.Texte(a.tableau.texte(), a.tableau.html())
        Destination.LATEX ->
            Copie.Texte(preambule("array,booktabs,longtable,tabularx") + a.tableau.latex(seul = true))
        Destination.R -> Copie.Texte((a.donnees ?: a.tableau).codeR())
    }
    is Apercu.Texte -> Copie.Texte(
        when (destination) {
            Destination.OFFICE -> a.texte
            Destination.LATEX -> echapperLatex(a.texte, seul = true)
            Destination.R -> a.valeur?.let { nombreBrut(it) } ?: texteR(a.texte)
        }
    )
    else -> null
}

/** Commentaire LaTeX qui rappelle les paquets à charger. */
private fun preambule(paquets: String): String =
    "% ${translate("documents.copie.preambule", "\\usepackage{$paquets}")}\n"

/** Filets en haut, sous l'en-tête et en bas, comme dans un document : les styles suivent quand on le colle. */
internal fun TableauModule.html(): String = buildString {
    // Guillemets et apostrophes restent tels quels : le texte n'entre dans aucun attribut
    fun ecrire(x: String) = x.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace(INSECABLE, "&nbsp;").replace("\n", "<br>")
    val trait = "1px solid #191919"
    fun rangee(cellules: List<String>, style: String) {
        append("<tr>")
        cellules.forEachIndexed { i, x ->
            val cote = if (colonnes[i].aDroite) "right" else "left"
            append("<td style=\"text-align:$cote;padding:2px 8px;$style\">${ecrire(x)}</td>")
        }
        append("</tr>")
    }
    append("<table style=\"border-collapse:collapse;border-top:$trait;border-bottom:$trait;font-size:10pt\">")
    if (avecEntetes) rangee(colonnes.map { it.entete }, "font-weight:bold;border-bottom:$trait")
    lignes.forEachIndexed { i, l ->
        intertitre(i)?.let {
            append("<tr><td colspan=\"${colonnes.size}\" style=\"padding:6px 8px 2px;font-style:italic\">")
            append(ecrire(it)).append("</td></tr>")
        }
        val filet = if (i > 0 && !lignes[i - 1].gras) ";border-top:$trait" else ""
        rangee(l.cellules, if (l.gras) "font-weight:bold$filet" else "")
    }
    append("</table>")
    if (notes.isNotEmpty()) append("<p style=\"font-size:8pt\">${notes.joinToString("<br>") { ecrire(it) }}</p>")
}

/** Colonnes séparées par des tabulations, pour un tableur. */
internal fun TableauModule.texte(): String = buildList {
    if (avecEntetes) add(colonnes.joinToString("\t") { it.entete })
    lignes.forEachIndexed { i, l ->
        intertitre(i)?.let { add(it) }
        add(l.cellules.joinToString("\t"))
    }
    addAll(notes)
}.joinToString("\n")

private fun texteR(x: String) = "\"" + x.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""

/**
 * Valeurs d'un vecteur, à la ligne tous les cent caractères : la console de R coupe une ligne de plus de 4095 octets.
 */
private fun surPlusieursLignes(valeurs: List<String>): String = buildString {
    var debut = 0
    valeurs.forEachIndexed { i, v ->
        if (i > 0) append(if (length + v.length - debut > 100) ",\n    ".also { debut = length + 2 } else ", ")
        append(v)
    }
}

/** Nombre écrit dans un tableau, « ≥ » compris ; null si ce n'en est pas un. */
private fun lireNombre(x: String): Double? =
    x.removePrefix("≥").replace(INSECABLE, "").replace(" ", "").replace(',', '.').replace('−', '-')
        .takeIf { NOMBRE.matches(it) }?.toDouble()

private val NOMBRE = Regex("""-?\d+(\.\d+)?([eE]-?\d+)?""")

/**
 * Tableau écrit en R : une colonne de nombres devient un vecteur de nombres, « — » devient NA. Un apport qui n'est
 * qu'un minimum (« ≥ ») est signalé dans une colonne à côté.
 */
internal fun TableauModule.codeR(): String {
    val colonnesR = mutableListOf<Pair<String, List<String>>>()
    if (lignes.any { it.groupe != null }) {
        val groupes = lignes.runningFold("") { avant, l -> l.groupe ?: avant }.drop(1)
        colonnesR += translate("documents.copie.groupe") to groupes.map { texteR(it) }
    }
    colonnes.forEachIndexed { j, c ->
        val nom = surUneLigne(c.entete).ifBlank { "V${j + 1}" }
        val cellules = lignes.map { it.cellules[j].trim() }
        val nombres = cellules.map { lireNombre(it) }
        val chiffree = nombres.any { it != null } &&
            cellules.indices.all { nombres[it] != null || cellules[it] == ABSENT || cellules[it].isEmpty() }
        colonnesR += nom to if (chiffree) nombres.map { x -> x?.let { nombreBrut(it) } ?: "NA" }
        else cellules.map { if (it == ABSENT) "NA" else texteR(it) }
        if (chiffree && cellules.any { it.startsWith("≥") }) {
            colonnesR += "$nom (${translate("documents.copie.minimum")})" to
                cellules.map { if (it.startsWith("≥")) "TRUE" else "FALSE" }
        }
    }
    val entete = (listOf(titre) + notes).joinToString("\n") { "# " + surUneLigne(it) }
    val vecteurs = colonnesR.joinToString(",\n") { (nom, valeurs) ->
        "  ${texteR(nom)} = c(${surPlusieursLignes(valeurs)})"
    }
    return "$entete\nvetnutri <- data.frame(\n$vecteurs,\n  check.names = FALSE\n)\n"
}

private fun surUneLigne(x: String): String = x.replace("\n", " ").replace(INSECABLE, " ")

/** Figure en code LaTeX, large de [cm] : vectorielle, dans les polices du document, sans fichier à joindre. */
internal fun FigureModule.tikz(cm: Double): String {
    val trace = ToileTikz(l, h).also { it.dessiner() }
    return preambule("tikz") + "\\resizebox{${decimal(cm)}cm}{!}{%\n" +
        "\\begin{tikzpicture}[x=1pt,y=-1pt,line join=round]\n" + trace.code() + "\\end{tikzpicture}}\n"
}

/** Mesure au centième, dans l'unité de la figure. */
private fun decimal(x: Double): String = nombreBrut(arrondirA(x, 2))

/** Figure tracée en commandes TikZ ; les couleurs sont définies au fur et à mesure. */
private class ToileTikz(largeur: Double, hauteur: Double) : Toile(largeur, hauteur) {
    private val lignes = StringBuilder()
    private val couleurs = LinkedHashMap<String, String>()

    fun code(): String = couleurs.entries.joinToString("") { (rgb, nom) -> "\\definecolor{$nom}{HTML}{$rgb}\n" } +
        "\\useasboundingbox (0,0) rectangle (${decimal(largeur)},${decimal(hauteur)});\n" + lignes

    private fun nom(c: Color): String {
        fun deux(x: Float) = (x * 255).roundToInt().toString(16).padStart(2, '0').uppercase()
        return couleurs.getOrPut(deux(c.red) + deux(c.green) + deux(c.blue)) {
            "vetnutri${'a' + couleurs.size / 26}${'a' + couleurs.size % 26}"
        }
    }

    private fun point(x: Double, y: Double) = "(${decimal(x)},${decimal(y)})"

    override fun ligneDeTexte(
        x: Double, y: Double, texte: String, corps: Double, couleur: Color, gras: Boolean, cale: Cale, debout: Boolean
    ) {
        val ancre = when (cale) {
            Cale.GAUCHE -> "base west"
            Cale.CENTRE -> "base"
            Cale.DROITE -> "base east"
        }
        val base = corps * BASE
        val graisse = if (gras) "\\bfseries" else ""
        val police = "\\sffamily$graisse\\fontsize{${decimal(corps)}}{${decimal(corps * INTERLIGNE)}}\\selectfont"
        val sens = if (debout) ",rotate=90" else ""
        val ou = if (debout) point(x + base, y) else point(x, y + base)
        lignes.append("\\node[anchor=$ancre,inner sep=0pt,text=${nom(couleur)}$sens,font=$police] at $ou")
            .append(" {").append(echapperLatex(texte, seul = true)).append("};\n")
    }

    override fun chemin(points: List<Pair<Double, Double>>, couleur: Color, epaisseur: Double, tirets: Boolean) {
        val motif = if (!tirets) "" else ",dash pattern=" + TIRETS.withIndex().joinToString(" ") { (i, t) ->
            (if (i % 2 == 0) "on " else "off ") + decimal(t.toDouble()) + "pt"
        }
        lignes.append("\\draw[${nom(couleur)},line width=${decimal(epaisseur)}pt$motif] ${trajet(points)};\n")
    }

    private fun trajet(points: List<Pair<Double, Double>>): String =
        points.joinToString(" -- ") { (x, y) -> point(x, y) }

    private fun aplat(fond: Color, bord: Color?, epaisseur: Double): String {
        val contour = bord?.let { ",draw=${nom(it)},line width=${decimal(epaisseur)}pt" }.orEmpty()
        return "\\path[fill=${nom(fond)}$contour] "
    }

    override fun rond(x: Double, y: Double, rayon: Double, fond: Color, bord: Color?, epaisseur: Double) {
        lignes.append(aplat(fond, bord, epaisseur)).append("${point(x, y)} circle[radius=${decimal(rayon)}pt];\n")
    }

    override fun polygone(points: List<Pair<Double, Double>>, fond: Color, bord: Color?, epaisseur: Double) {
        lignes.append(aplat(fond, bord, epaisseur)).append("${trajet(points)} -- cycle;\n")
    }
}
