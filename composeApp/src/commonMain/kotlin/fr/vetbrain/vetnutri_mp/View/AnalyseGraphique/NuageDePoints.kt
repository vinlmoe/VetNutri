package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.KoalaPlotExtensions
import io.github.koalaplot.core.line.LinePlot
import io.github.koalaplot.core.style.LineStyle
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.xygraph.FloatLinearAxisModel
import io.github.koalaplot.core.xygraph.Point
import io.github.koalaplot.core.xygraph.XYGraphScope

/** Point d'un nuage et l'[etiquette] posée dessus. */
internal class PointNuage(val x: Float, val y: Float, val couleur: Color, val etiquette: @Composable () -> Unit)

/** Droite repère d'un nuage de points, y = [pente] × x + [ordonnee], et son nom dans la légende. */
internal class DroiteRepere(val couleur: Color, val libelle: String, val pente: Float, val ordonnee: Float = 0f)

/** Droites où protéines (x) et lipides (y) laissent 20, 40 et 60 % de l'énergie à l'ENA, nommées par [libelles]. */
internal fun droitesEna(libelles: List<String>): List<DroiteRepere> =
    listOf(Color.Magenta to 80f, Color.Cyan to 60f, Color.Yellow to 40f)
        .zip(libelles) { (couleur, reste), libelle -> DroiteRepere(couleur, libelle, pente = -1f, ordonnee = reste) }

/** Ce qui se dessine avec les points d'un nuage : [aires] derrière eux et [droites], devant eux si [droitesDevant]. */
internal class DecorNuage(
    val droites: List<DroiteRepere> = emptyList(),
    val droitesDevant: Boolean = false,
    val aires: @Composable XYGraphScope<Float, Float>.() -> Unit = {}
)

/**
 * Nuage de points à zoomer et à déplacer, chaque point portant son étiquette [hauteurEtiquette] plus haut.
 * [plageX] et [plageY] sont les étendues de départ ; le zoom y revient quand [cleZoom] change. [axe] gradue un axe.
 */
@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
internal fun NuageDePoints(
    points: List<PointNuage>,
    plageX: ClosedFloatingPointRange<Float>,
    plageY: ClosedFloatingPointRange<Float>,
    titreX: String,
    titreY: String,
    cleZoom: Any?,
    axe: (ClosedFloatingPointRange<Float>) -> FloatLinearAxisModel = KoalaPlotExtensions::createSmartAxisModel,
    taillePoint: Dp = 12.dp,
    hauteurEtiquette: Dp = 0.dp,
    decor: DecorNuage = DecorNuage()
) {
    var zoom by remember(cleZoom) { mutableStateOf(ZoomNuage()) }
    val visibleX = zoom.plageX(plageX)
    val visibleY = zoom.plageY(plageY)
    val visibles = points.filter { it.x in visibleX && it.y in visibleY }

    val axeX = remember(visibleX) { axe(visibleX) }
    val axeY = remember(visibleY) { axe(visibleY) }
    val place = remember { PlaceDuTrace() }

    BoutonsDeZoom(zoom) { zoom = it }
    Box(
        Modifier.fillMaxWidth().height(LocalHauteurGraphique.current).clipToBounds().then(place.surCadre)
            .zoomDeplacementGraphique { pan, facteur, taille ->
                zoom = zoom.zoome(facteur).deplace(
                    dx = pan.x / taille.width * zoom.plageX(plageX).etendue,
                    dy = -pan.y / taille.height * zoom.plageY(plageY).etendue
                )
            }
    ) {
        GrapheXY(
            xAxisLabels = { GraphFormattingUtils.formatAxisTick(it, visibleX) },
            yAxisLabels = { GraphFormattingUtils.formatAxisTick(it, visibleY) },
            xAxisModel = axeX,
            yAxisModel = axeY,
            xAxisTitle = titreX,
            yAxisTitle = titreY,
            modifier = Modifier.fillMaxSize()
        ) {
            Spacer(place.surTrace)
            decor.aires(this)
            if (!decor.droitesDevant) TracerDroites(decor.droites, visibleX)
            visibles.forEach { point ->
                LinePlot(data = listOf(Point(point.x, point.y)), symbol = { Pastille(point.couleur, taillePoint) })
            }
            if (decor.droitesDevant) TracerDroites(decor.droites, visibleX)
        }
        visibles.forEach { point ->
            val x = axeX.computeOffset(point.x)
            val y = axeY.computeOffset(point.y)
            Box(place.etiquette(x, y, hauteurEtiquette + DIAMETRE_NUMERO / 2)) { point.etiquette() }
        }
    }
}

/** Zoom là où l'on ne peut pas pincer ; le retour à l'étendue de départ n'apparaît qu'une fois utile. */
@Composable
private fun BoutonsDeZoom(zoom: ZoomNuage, onZoom: (ZoomNuage) -> Unit) = Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.End,
    verticalAlignment = Alignment.CenterVertically
) {
    val eloigner = translate(LocalizationKeys.Graph.ZOOM_OUT)
    IconButtonWithTooltip(Icons.Default.ZoomOut, eloigner, eloigner, onClick = { onZoom(zoom.zoome(0.9f)) })
    val approcher = translate(LocalizationKeys.Graph.ZOOM_IN)
    IconButtonWithTooltip(Icons.Default.ZoomIn, approcher, approcher, onClick = { onZoom(zoom.zoome(1.1f)) })
    if (zoom != ZoomNuage()) TextButton(onClick = { onZoom(ZoomNuage()) }) {
        Text(translate("general.reset"), fontSize = 12.sp)
    }
}

@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
private fun XYGraphScope<Float, Float>.TracerDroites(
    droites: List<DroiteRepere>,
    plageX: ClosedFloatingPointRange<Float>
) = droites.forEach { droite ->
    LinePlot(
        data = listOf(plageX.start, plageX.endInclusive).map { Point(it, droite.pente * it + droite.ordonnee) },
        lineStyle = LineStyle(SolidColor(droite.couleur.copy(alpha = 0.7f)), strokeWidth = 2.dp)
    )
}

/** Trait de couleur et nom de chaque droite repère ; le texte reste sombre, lisible quelle que soit la couleur. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LegendeDroites(droites: List<DroiteRepere>) = FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium, Alignment.CenterHorizontally),
    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
) {
    droites.forEach { droite ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            Canvas(Modifier.size(20.dp, 3.dp)) { drawRect(droite.couleur.copy(alpha = 0.7f)) }
            Text(
                droite.libelle,
                style = MaterialTheme.typography.caption,
                color = MaterialTheme.colors.onSurface.copy(alpha = 0.8f)
            )
        }
    }
}
