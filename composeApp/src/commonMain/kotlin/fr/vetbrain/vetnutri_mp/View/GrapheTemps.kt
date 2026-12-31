package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.*
import androidx.compose.material.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.MesureTemperature
import fr.vetbrain.vetnutri_mp.Data.ProfilThermique
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.nomEtape
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round

/** Une grandeur connue à chaque point du profil. */
internal class CourbeTemps(
    val nom: String,
    val valeurs: DoubleArray,
    val couleur: Color,
    val pointilles: Boolean = false
)

/** Relevés faits dans l'atelier : des points, jamais une courbe. */
internal class PointsMesures(val nom: String, val mesures: List<MesureTemperature>)

/** Valeur à atteindre, tracée en travers du graphique. */
internal class RepereHorizontal(val valeur: Double, val nom: String)

/** Place de chaque instant en largeur (de 0 à 1) : à l'échelle du temps, ou des étapes toutes aussi larges. */
internal class AxeTemps(val profil: ProfilThermique, private val tempsReel: Boolean) {
    private val etapes = profil.etapes

    /** Abscisse de chaque point du profil. */
    val abscisses = FloatArray(profil.points.size) { i -> profil.points[i].let { abscisse(it.temps, it.etape) } }

    private fun abscisse(temps: Double, etape: Int): Float =
        if (tempsReel) (temps / profil.dureeTotale).toFloat()
        else ((etape + (temps - profil.bornes[etape]) / etapes[etape].dureeTotale) / etapes.size).toFloat()

    /** Abscisse de l'instant [temps] (min). */
    fun abscisse(temps: Double): Float =
        abscisse(temps, if (tempsReel) 0 else etapes.indices.last { profil.bornes[it] <= temps })

    /** Abscisse du début de l'étape [i], ou de la fin du procédé. */
    fun borne(i: Int): Float =
        if (tempsReel) (profil.bornes[i] / profil.dureeTotale).toFloat() else i.toFloat() / etapes.size

    /** Point du profil le plus proche de l'abscisse [part]. */
    fun pointProche(part: Float): Int? = abscisses.indices.minByOrNull { abs(abscisses[it] - part) }
}

/** Bornes et pas des graduations de l'axe vertical. */
private class EchelleVerticale(val min: Double, val max: Double, val pas: Double)

/** Pas « rond » d'une échelle d'environ cinq graduations. */
private fun pasEchelle(etendue: Double): Double {
    val brut = etendue / 5.0
    val puissance = 10.0.pow(floor(log10(brut)))
    return puissance * listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * puissance >= brut * 0.999 }
}

/** Échelle qui contient toutes les [valeurs] ; [minimum] et [maximum] l'imposent. */
private fun echelleDe(valeurs: List<Double>, minimum: Double?, maximum: Double?): EchelleVerticale {
    val bas = minimum ?: valeurs.min()
    val haut = maximum ?: valeurs.max()
    val pas = pasEchelle((haut - bas).coerceAtLeast(1e-6))
    return EchelleVerticale(minimum ?: (floor(bas / pas) * pas), maximum ?: (ceil(haut / pas) * pas), pas)
}

/** « 45 min », ou « 2 h 05 » au-delà d'une heure. */
internal fun dureeLisible(minutes: Double): String {
    if (minutes < 60.0) return "${nombreCourt(minutes, 1)} min"
    val total = round(minutes).toLong()
    return "${total / 60} h ${(total % 60).toString().padStart(2, '0')}"
}

/**
 * Courbes en fonction du temps, bande par étape. Le survol (ou un appui) montre les valeurs de
 * l'instant pointé ([curseur] : rang du point du profil) dans la ligne de lecture au-dessus du graphique.
 */
@Composable
internal fun GrapheTemps(
    axe: AxeTemps,
    courbes: List<CourbeTemps>,
    unite: String,
    curseur: MutableState<Int?>,
    minimum: Double? = null,
    maximum: Double? = null,
    repere: RepereHorizontal? = null,
    mesures: PointsMesures? = null
) {
    val profil = axe.profil
    val releves = mesures?.mesures.orEmpty()
    val echelle = remember(courbes, minimum, maximum, repere?.valeur, releves) {
        val valeurs = courbes.flatMap { listOf(it.valeurs.min(), it.valeurs.max()) } +
            listOfNotNull(repere?.valeur) + releves.map { it.temperature }
        echelleDe(valeurs, minimum, maximum)
    }
    val lecture = curseur.value?.takeIf { it in profil.points.indices }

    Legende(courbes, mesures, lecture, unite)
    Text(
        if (lecture == null) translate("fabrication.courbes.survol")
        else profil.points[lecture].let {
            "${it.etape + 1}. ${nomEtape(profil.etapes[it.etape])} · ${dureeLisible(it.temps)}"
        },
        fontSize = 11.sp, color = couleurDiscrete()
    )

    val mesureur = rememberTextMeasurer()
    val encre = MaterialTheme.colors.onSurface
    val discret = couleurDiscrete()
    val fond = MaterialTheme.colors.surface
    Canvas(
        Modifier.fillMaxWidth().height(260.dp).pointerInput(axe) {
            fun viser(x: Float) {
                val gauche = MARGE_GAUCHE.toPx()
                val largeur = size.width - gauche - MARGE_DROITE.toPx()
                if (largeur > 0f) curseur.value = axe.pointProche(((x - gauche) / largeur).coerceIn(0f, 1f))
            }
            awaitEachGesture {
                // Le glissement vertical n'est pas capté : la page continue de défiler au doigt
                val evenement = awaitPointerEvent()
                when (evenement.type) {
                    PointerEventType.Exit -> curseur.value = null
                    PointerEventType.Move, PointerEventType.Enter, PointerEventType.Press ->
                        evenement.changes.firstOrNull()?.let { viser(it.position.x) }
                    else -> Unit
                }
            }
        }
    ) {
        val trace = TraceGraphe(this, axe, echelle, mesureur, encre, discret, fond)
        if (trace.vide) return@Canvas
        trace.etapes()
        trace.graduations(unite)
        repere?.takeIf { it.valeur in echelle.min..echelle.max }?.let(trace::repere)
        trace.courbes(courbes, releves)
        if (lecture != null) trace.curseur(lecture, courbes)
    }
}

/** Nom et trait de chaque courbe, avec sa valeur à l'instant pointé ([lecture]) ; le texte garde sa couleur. */
@Composable
private fun Legende(courbes: List<CourbeTemps>, mesures: PointsMesures?, lecture: Int?, unite: String) {
    @Composable
    fun Entree(texte: String, dessin: DrawScope.() -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.width(18.dp).height(10.dp), dessin)
        Spacer(Modifier.width(5.dp))
        Text(texte, fontSize = 12.sp)
    }
    FlowRow(mainAxisSpacing = 14.dp, crossAxisSpacing = 4.dp) {
        courbes.forEach { c ->
            Entree(c.nom + if (lecture == null) "" else " : ${nombreCourt(c.valeurs[lecture], 1)} $unite") {
                drawLine(
                    c.couleur, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 3.dp.toPx(),
                    pathEffect = if (c.pointilles) pointilles(5.dp, 3.dp) else null
                )
            }
        }
        if (mesures != null) {
            val trait = MaterialTheme.colors.onSurface
            Entree(mesures.nom) { drawCircle(trait, 4.dp.toPx(), style = Stroke(1.5.dp.toPx())) }
        }
    }
}

private fun DrawScope.pointilles(trait: Dp, vide: Dp): PathEffect =
    PathEffect.dashPathEffect(floatArrayOf(trait.toPx(), vide.toPx()))

private val MARGE_GAUCHE = 44.dp
private val MARGE_HAUT = 22.dp
private val MARGE_DROITE = 10.dp
private val MARGE_BAS = 24.dp

/** Dessin d'un graphique, couche par couche, dans les marges de la surface [dessin]. */
private class TraceGraphe(
    private val dessin: DrawScope,
    private val axe: AxeTemps,
    private val echelle: EchelleVerticale,
    private val mesureur: TextMeasurer,
    private val encre: Color,
    discret: Color,
    private val fond: Color
) {
    private val gauche = with(dessin) { MARGE_GAUCHE.toPx() }
    private val haut = with(dessin) { MARGE_HAUT.toPx() }
    private val largeur = with(dessin) { size.width - gauche - MARGE_DROITE.toPx() }
    private val hauteur = with(dessin) { size.height - haut - MARGE_BAS.toPx() }
    private val droite = gauche + largeur
    private val bas = haut + hauteur
    private val petit = TextStyle(fontSize = 10.sp, color = discret)

    /** Plus de place pour dessiner une fois les marges ôtées. */
    val vide: Boolean
        get() = largeur <= 0f || hauteur <= 0f

    private fun x(part: Float) = gauche + part * largeur

    private fun y(v: Double) = bas - ((v - echelle.min) / (echelle.max - echelle.min) * hauteur).toFloat()

    private fun mesurer(texte: String): TextLayoutResult = mesureur.measure(texte, petit)

    /** Bandes et numéros d'étapes, et l'instant de chaque limite s'il y a la place. */
    fun etapes() = with(dessin) {
        val style = TextStyle(fontSize = 11.sp, color = encre, fontWeight = FontWeight.Bold)
        var derniereBorne = Float.NEGATIVE_INFINITY
        axe.profil.etapes.indices.forEach { i ->
            val a = x(axe.borne(i))
            val b = x(axe.borne(i + 1))
            if (i % 2 == 1) drawRect(encre.copy(alpha = 0.04f), Offset(a, haut), Size(b - a, hauteur))
            val numero = mesureur.measure((i + 1).toString(), style)
            if (b - a >= numero.size.width)
                drawText(numero, topLeft = Offset((a + b - numero.size.width) / 2, 2.dp.toPx()))
            val borne = mesurer(dureeLisible(axe.profil.bornes[i]))
            if (a - derniereBorne >= 0f && a + borne.size.width <= size.width) {
                drawText(borne, topLeft = Offset(a, bas + 5.dp.toPx()))
                derniereBorne = a + borne.size.width + 6.dp.toPx()
            }
        }
    }

    /** Lignes horizontales chiffrées, et l'[unite] en haut à gauche. */
    fun graduations(unite: String) = with(dessin) {
        var v = ceil(echelle.min / echelle.pas - 1e-9) * echelle.pas
        while (v <= echelle.max + echelle.pas * 1e-6) {
            drawLine(encre.copy(alpha = 0.12f), Offset(gauche, y(v)), Offset(droite, y(v)), 1f)
            val texte = mesurer(nombreCourt(v, 2))
            drawText(
                texte, topLeft = Offset(gauche - texte.size.width - 5.dp.toPx(), y(v) - texte.size.height / 2)
            )
            v += echelle.pas
        }
        drawText(mesurer(unite), topLeft = Offset(2.dp.toPx(), 2.dp.toPx()))
    }

    /** Valeur à atteindre, en pointillés. */
    fun repere(r: RepereHorizontal) = with(dessin) {
        val hauteurRepere = y(r.valeur)
        drawLine(
            encre.copy(alpha = 0.7f), Offset(gauche, hauteurRepere), Offset(droite, hauteurRepere), 1.dp.toPx(),
            pathEffect = pointilles(4.dp, 4.dp)
        )
        val texte = mesureur.measure(r.nom, TextStyle(fontSize = 10.sp, color = encre, background = fond))
        drawText(texte, topLeft = Offset(gauche + 4.dp.toPx(), hauteurRepere - texte.size.height - 1.dp.toPx()))
    }

    /** Les courbes, puis les relevés par-dessus. */
    fun courbes(courbes: List<CourbeTemps>, releves: List<MesureTemperature>) = with(dessin) {
        val debord = 2.dp.toPx()
        clipRect(gauche, haut - debord, droite + debord, bas + debord) {
            courbes.forEach { c ->
                val trace = Path()
                axe.abscisses.forEachIndexed { i, part ->
                    if (i == 0) trace.moveTo(x(part), y(c.valeurs[i])) else trace.lineTo(x(part), y(c.valeurs[i]))
                }
                val trait = Stroke(
                    2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round,
                    pathEffect = if (c.pointilles) pointilles(6.dp, 5.dp) else null
                )
                drawPath(trace, c.couleur, style = trait)
            }
            releves.forEach { m ->
                val centre = Offset(x(axe.abscisse(m.temps)), y(m.temperature))
                drawCircle(fond, 4.dp.toPx(), centre)
                drawCircle(encre, 4.dp.toPx(), centre, style = Stroke(1.5.dp.toPx()))
            }
        }
    }

    /** Instant pointé (rang [i] du profil), et un point sur chaque courbe. */
    fun curseur(i: Int, courbes: List<CourbeTemps>) = with(dessin) {
        val px = x(axe.abscisses[i])
        drawLine(encre.copy(alpha = 0.5f), Offset(px, haut), Offset(px, bas), 1.dp.toPx())
        courbes.forEach { c ->
            val centre = Offset(px, y(c.valeurs[i]))
            drawCircle(fond, 6.dp.toPx(), centre)
            drawCircle(c.couleur, 4.dp.toPx(), centre)
        }
    }
}
