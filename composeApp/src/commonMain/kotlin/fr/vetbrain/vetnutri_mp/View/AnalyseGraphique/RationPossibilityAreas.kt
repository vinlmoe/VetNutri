package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.RationAggregator
import fr.vetbrain.vetnutri_mp.Data.sortedForDisplay
import fr.vetbrain.vetnutri_mp.Enumer.RationAnalysisScope
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.xygraph.Point
import io.github.koalaplot.core.xygraph.XYGraphScope

/**
 * Consultations à tracer, leurs rations dans l'ordre d'affichage : la consultation choisie seule ([currentOnly]) ou
 * toutes. [selected] remplace sa version de la liste, plus ancienne. [includeSums] : avec la somme des rations
 * actuelles et celle des proposées.
 */
internal fun prepareGraphConsultations(
    consultations: List<ConsultationEv>,
    selected: ConsultationEv?,
    currentOnly: Boolean,
    includeSums: Boolean
): List<ConsultationEv> {
    val sources = if (currentOnly) listOfNotNull(selected)
    else consultations.map { if (it.uuid == selected?.uuid) selected else it }
    return sources.map { consultation ->
        val sommes = if (includeSums) {
            listOf(RationAnalysisScope.GROUPE_ACTUELLES, RationAnalysisScope.GROUPE_PROPOSEES)
                .mapNotNull { RationAggregator.agreger(consultation, it) }
                .map { it.copy(uuid = "${it.uuid}-${consultation.uuid}", name = "Σ ${it.name}") }
        } else emptyList()
        consultation.copy(rations = (consultation.rations + sommes).sortedForDisplay().toMutableList())
    }
}

/** Contour convexe des [points], quel que soit leur ordre ; des points alignés restent un segment. */
internal fun rationEnvelope(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
    val tries = points.filter { it.first.isFinite() && it.second.isFinite() }
        .distinct().sortedWith(compareBy({ it.first }, { it.second }))
    if (tries.size <= 2) return tries
    // Positif si l'on tourne à gauche de o vers b en passant par a
    fun rotation(o: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>): Double =
        (a.first.toDouble() - o.first) * (b.second.toDouble() - o.second) -
            (a.second.toDouble() - o.second) * (b.first.toDouble() - o.first)
    fun moitie(suite: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val contour = mutableListOf<Pair<Float, Float>>()
        suite.forEach { p ->
            while (contour.size >= 2 && rotation(contour[contour.lastIndex - 1], contour.last(), p) <= 0.0) {
                contour.removeAt(contour.lastIndex)
            }
            contour.add(p)
        }
        return contour.dropLast(1)
    }
    return moitie(tries) + moitie(tries.reversed())
}

/** Ration placée sur un nuage de points, avec sa consultation et son statut. */
internal data class RationPlacee(
    val x: Float,
    val y: Float,
    val consultationId: String,
    val actuelle: Boolean,
    val estSomme: Boolean
)

/**
 * Aire entre les rations de même consultation et de même statut : les mélanges possibles entre elles. Leur somme est
 * cerclée.
 */
@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
internal fun XYGraphScope<Float, Float>.AiresDesRations(rations: List<RationPlacee>) {
    val groupes = remember(rations) {
        rations.groupBy { it.consultationId to it.actuelle }.map { (groupe, membres) ->
            val (sommes, reelles) = membres.partition { it.estSomme }
            Triple(groupe.second, rationEnvelope(reelles.map { it.x to it.y }), sommes)
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        clipRect {
            groupes.forEach { (actuelles, contour, sommes) ->
                val couleur = if (actuelles) VetNutriColors.RationActuelle else VetNutriColors.Primary
                val trace = Path()
                contour.map { (x, y) -> scale(Point(x, y), size) }.forEachIndexed { rang, place ->
                    if (rang == 0) trace.moveTo(place.x, place.y) else trace.lineTo(place.x, place.y)
                }
                if (contour.size >= 3) {
                    trace.close()
                    drawPath(trace, couleur.copy(alpha = 0.16f))
                }
                drawPath(trace, couleur.copy(alpha = 0.7f), style = Stroke(2f))
                sommes.filter { it.x.isFinite() && it.y.isFinite() }.forEach {
                    drawCircle(couleur, radius = 10f, center = scale(Point(it.x, it.y), size), style = Stroke(3f))
                }
            }
        }
    }
}
