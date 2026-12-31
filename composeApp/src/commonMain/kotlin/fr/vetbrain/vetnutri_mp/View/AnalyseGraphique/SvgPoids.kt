package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import io.github.koalaplot.core.xygraph.Point
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Espacement (kg) de la grille de poids du graphique exporté, dont une ligne sur [labelEvery] est écrite : assez fin
 * pour suivre les variations de poids, sans encombrer le PDF de libellés.
 */
data class ExportWeightGrid(val step: Float, val labelEvery: Int)

/** Trait d'une ligne de la grille. */
data class ExportWeightGridLineStyle(val color: String, val strokeWidth: Float)

/** Grille d'un axe des poids couvrant [rangeSpan] kg : un trait par kg, ou plus sur une petite étendue. */
fun exportWeightGridFor(rangeSpan: Float): ExportWeightGrid = when {
    !rangeSpan.isFinite() || rangeSpan <= 0f -> ExportWeightGrid(1f, 1)
    rangeSpan < 10f -> ExportWeightGrid(0.1f, 5)
    rangeSpan <= 20f -> ExportWeightGrid(1f, 2)
    rangeSpan <= 50f -> ExportWeightGrid(1f, 5)
    else -> ExportWeightGrid(1f, 10)
}

/** Trait à [weight] kg : appuyé tous les 5 kg, puis à chaque kg. */
fun exportWeightGridLineStyle(weight: Float, grid: ExportWeightGrid): ExportWeightGridLineStyle {
    val dixiemes = (weight * 10f).roundToInt()
    return when {
        dixiemes % 50 == 0 -> ExportWeightGridLineStyle("#909090", 1.1f)
        dixiemes % 10 == 0 -> ExportWeightGridLineStyle("#B8B8B8", 0.7f)
        grid.step <= 0.1f -> ExportWeightGridLineStyle("#E8E8E8", 0.2f)
        else -> ExportWeightGridLineStyle("lightgray", 0.5f)
    }
}

/** Graphique de [suivi] en SVG, pour un document : [titreX] sous l'axe des semaines. */
internal fun svgPoidsParSemaine(suivi: PoidsParSemaine, titreX: String): String =
    SvgPoids(suivi.plageX, suivi.plageY).apply {
        cadre(titreX)
        suivi.cone?.let(::cone)
        suivi.references.forEach { (nom, points) -> centile(points, median = nom == MEDIANE) }
        suivi.points.forEach(::pesee)
    }.fermer()

private const val LARGEUR = 600
private const val HAUTEUR = 400

/** Marge autour du tracé, où s'écrivent les axes. */
private const val MARGE = 40.0
private const val DROITE = LARGEUR - MARGE
private const val BAS = HAUTEUR - MARGE

/** Dessin d'un graphique du poids, dont les axes couvrent [plageX] semaines et [plageY] kg. */
private class SvgPoids(
    private val plageX: ClosedFloatingPointRange<Float>,
    private val plageY: ClosedFloatingPointRange<Float>
) {
    private val svg = StringBuilder(
        "<svg width='100%' height='100%' viewBox='0 0 $LARGEUR $HAUTEUR' xmlns='http://www.w3.org/2000/svg' " +
            "version='1.1'>"
    )

    fun fermer(): String = svg.append("</svg>").toString()

    private fun x(semaine: Float): Double = MARGE + (semaine - plageX.start) / plageX.etendue * (DROITE - MARGE)

    private fun y(poids: Float): Double = BAS - (poids - plageY.start) / plageY.etendue * (BAS - MARGE)

    private fun ligne(
        x1: Double, y1: Double, x2: Double, y2: Double, couleur: String, trait: Number, tirets: String? = null
    ) {
        svg.append("<line x1='$x1' y1='$y1' x2='$x2' y2='$y2' stroke='$couleur' stroke-width='$trait' ")
        if (tirets != null) svg.append("stroke-dasharray='$tirets' ")
        svg.append("/>")
    }

    private fun texte(x: Any, y: Any, taille: Int, contenu: String, attributs: String = "text-anchor='middle'") {
        svg.append("<text x='$x' y='$y' font-family='Arial' font-size='$taille' $attributs>$contenu</text>")
    }

    /** Fond blanc, axes gradués, grille et titres. */
    fun cadre(titreX: String) {
        svg.append("<rect width='$LARGEUR' height='$HAUTEUR' fill='white' />")
        ligne(MARGE, BAS, DROITE, BAS, "black", 1)
        ligne(MARGE, MARGE, MARGE, BAS, "black", 1)
        grilleDesPoids()
        grilleDesSemaines()
        texte(LARGEUR / 2, HAUTEUR - 5, 12, titreX)
        val milieu = HAUTEUR / 2
        texte(
            10, milieu, 12, translate(LocalizationKeys.Graph.AXIS_WEIGHT),
            "text-anchor='middle' transform='rotate(-90 10 $milieu)'"
        )
    }

    private fun grilleDesPoids() {
        val grille = exportWeightGridFor(plageY.etendue)
        graduations(plageY, grille.step).forEachIndexed { rang, poids ->
            val hauteur = y(poids)
            if (hauteur !in MARGE - 1..BAS + 1) return@forEachIndexed
            val style = exportWeightGridLineStyle(poids, grille)
            ligne(MARGE, hauteur, DROITE, hauteur, style.color, style.strokeWidth)
            if (rang % grille.labelEvery == 0) texte(
                MARGE - 5, hauteur, 10, GraphFormattingUtils.formatDecimal(poids.toDouble(), 1),
                "text-anchor='end' dominant-baseline='middle'"
            )
        }
    }

    /** Une ligne toutes les deux semaines. */
    private fun grilleDesSemaines() = graduations(plageX, 2f).forEach { semaine ->
        val abscisse = x(semaine)
        if (abscisse !in MARGE - 1..DROITE + 1) return@forEach
        ligne(abscisse, MARGE, abscisse, BAS, "lightgray", 0.5)
        ligne(abscisse, BAS, abscisse, BAS + 5, "black", 1)
        texte(abscisse, BAS + 15, 10, semaine.toInt().toString())
    }

    /** Multiples de [pas] dans [plage], bornes comprises à l'arrondi près. */
    private fun graduations(plage: ClosedFloatingPointRange<Float>, pas: Float): List<Float> =
        generateSequence(ceil(plage.start / pas) * pas) { it + pas }
            .takeWhile { it <= plage.endInclusive + pas * 0.01f }.toList()

    /** Poids visé en noir, bords lent en vert et rapide en orange. */
    fun cone(cone: ConeTrace) {
        cone.objectif?.let(::y)?.let { ligne(MARGE, it, DROITE, it, "black", 1.5, "5,5") }
        listOf(cone.lent to "#4CAF50", cone.rapide to "#FF5722").forEach { (bord, couleur) ->
            val (depart, fin) = bord
            ligne(x(depart.x), y(depart.y), x(fin.x), y(fin.y), couleur, 2, "10,5")
        }
    }

    /** Centile de la courbe de croissance ; la médiane ressort. */
    fun centile(points: List<Point<Float, Float>>, median: Boolean) {
        val places = points.map { "${x(it.x)},${y(it.y)}" }
        val style = if (median) "stroke='#444444' stroke-width='2.0'" else "stroke='#AAAAAA' stroke-width='1.0'"
        svg.append("<path d='M${places.first()} ${places.joinToString(" ") { "L$it" }}' fill='none' $style />")
    }

    fun pesee(point: Point<Float, Float>) {
        svg.append("<circle cx='${x(point.x)}' cy='${y(point.y)}' r='4' fill='blue' />")
    }
}
