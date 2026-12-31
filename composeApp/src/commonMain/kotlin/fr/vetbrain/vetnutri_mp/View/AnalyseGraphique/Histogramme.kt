package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.KoalaPlotExtensions
import io.github.koalaplot.core.bar.DefaultBar
import io.github.koalaplot.core.bar.VerticalBarPlot
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.xygraph.CategoryAxisModel
import io.github.koalaplot.core.xygraph.FloatLinearAxisModel

/**
 * Histogramme depuis zéro : une barre par catégorie, de la [couleur] de son rang et sous son [etiquette] éventuelle.
 * [categories] distinctes, écrites sous l'axe par [libelle] ; [axe] gradue l'axe vertical.
 */
@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
internal fun Histogramme(
    categories: List<String>,
    valeurs: List<Float>,
    titreY: String,
    libelle: (String) -> String = { it },
    axe: (ClosedFloatingPointRange<Float>) -> FloatLinearAxisModel = KoalaPlotExtensions::createSmartAxisModel,
    etiquette: (@Composable (Int) -> Unit)? = null,
    couleur: (Int) -> Color
) {
    val plage = remember(valeurs) { plageBarres(valeurs) }
    val axeX = remember(categories) { CategoryAxisModel(categories) }
    val place = remember { PlaceDuTrace() }
    Box(Modifier.fillMaxWidth().height(LocalHauteurGraphique.current).then(place.surCadre)) {
        GrapheXY(
            xAxisModel = axeX,
            xAxisLabels = libelle,
            yAxisModel = remember(plage) { axe(plage) },
            yAxisLabels = { GraphFormattingUtils.formatAxisTick(it, plage) },
            yAxisTitle = titreY,
            modifier = Modifier.fillMaxSize()
        ) {
            Spacer(place.surTrace)
            VerticalBarPlot(
                xData = categories,
                yData = valeurs,
                barWidth = largeurBarres(categories.size),
                bar = { rang, _, _ -> DefaultBar(couleur(rang)) }
            )
        }
        if (etiquette != null) categories.forEachIndexed { rang, categorie ->
            val hauteur = (valeurs[rang] / plage.endInclusive).coerceIn(0f, 1f)
            Box(place.etiquette(axeX.computeOffset(categorie), hauteur, DIAMETRE_NUMERO + 4.dp)) { etiquette(rang) }
        }
    }
}
