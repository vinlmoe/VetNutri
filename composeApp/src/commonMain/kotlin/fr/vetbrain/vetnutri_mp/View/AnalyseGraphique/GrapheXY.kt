package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.koalaplot.core.style.KoalaPlotTheme
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.util.VerticalRotation
import io.github.koalaplot.core.util.rotateVertically
import io.github.koalaplot.core.xygraph.AxisModel
import io.github.koalaplot.core.xygraph.XYGraph
import io.github.koalaplot.core.xygraph.XYGraphScope
import io.github.koalaplot.core.xygraph.rememberAxisContent

/**
 * Graphique XY quadrillé de tous les écrans d'analyse, dont les graduations et les titres d'axes sont des textes.
 *
 * Koala Plot doit suivre la version de Compose : compilé pour une autre version, il échoue à l'exécution dans la
 * version web (champs privés de Material 3).
 */
@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
fun <X, Y> GrapheXY(
    xAxisModel: AxisModel<X>,
    yAxisModel: AxisModel<Y>,
    modifier: Modifier = Modifier,
    xAxisLabels: (X) -> String = { it.toString() },
    xAxisTitle: String? = null,
    yAxisLabels: (Y) -> String = { it.toString() },
    yAxisTitle: String? = null,
    content: @Composable XYGraphScope<X, Y>.() -> Unit
) = XYGraph(
    xAxisModel = xAxisModel,
    yAxisModel = yAxisModel,
    xAxisContent = rememberAxisContent(
        labels = { Graduation(xAxisLabels(it)) },
        title = {
            if (xAxisTitle != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                TitreAxe(xAxisTitle)
            }
        }
    ),
    yAxisContent = rememberAxisContent(
        labels = { Graduation(yAxisLabels(it)) },
        title = {
            if (yAxisTitle != null) Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
                TitreAxe(
                    yAxisTitle,
                    Modifier.rotateVertically(VerticalRotation.COUNTER_CLOCKWISE)
                        .padding(bottom = KoalaPlotTheme.sizes.gap)
                )
            }
        }
    ),
    modifier = modifier,
    content = content
)

@Composable
private fun Graduation(texte: String) = Text(
    texte,
    color = MaterialTheme.colorScheme.onBackground,
    style = MaterialTheme.typography.bodySmall,
    modifier = Modifier.padding(top = 2.dp)
)

@Composable
private fun TitreAxe(texte: String, modifier: Modifier = Modifier) =
    Text(texte, modifier, color = MaterialTheme.colorScheme.onBackground, style = MaterialTheme.typography.titleMedium)
