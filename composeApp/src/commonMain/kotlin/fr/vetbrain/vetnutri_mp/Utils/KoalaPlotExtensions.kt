package fr.vetbrain.vetnutri_mp.Utils

import androidx.compose.ui.unit.dp
import io.github.koalaplot.core.xygraph.FloatLinearAxisModel

/**
 * Axes des graphiques XY : espacement des graduations selon l'étendue de l'axe. Leurs libellés s'écrivent avec
 * [GraphFormattingUtils.formatAxisTick], sinon les erreurs de représentation des Float s'affichent.
 */
object KoalaPlotExtensions {

    /** Écart minimal entre deux graduations principales : un graphique plus grand n'en multiplie pas les lignes. */
    private val ESPACEMENT_GRADUATIONS = 64.dp

    /** Une graduation secondaire entre deux principales (4 par défaut chargent la grille). */
    private const val GRADUATIONS_SECONDAIRES = 1

    /** Axe d'une grandeur quelconque. */
    fun createSmartAxisModel(range: ClosedFloatingPointRange<Float>): FloatLinearAxisModel =
        axe(range, 1f to 0.1f, 5f to 0.5f, 20f to 2f, 100f to 10f, 500f to 50f, auDela = 100f)

    /** Axe en pourcentages (0 à 100). */
    fun createSmartPercentageAxisModel(range: ClosedFloatingPointRange<Float>): FloatLinearAxisModel =
        axe(range, 10f to 1f, 50f to 5f, auDela = 10f)

    /** Axe des densités énergétiques (kcal pour 100 g). */
    fun createSmartDensityAxisModel(range: ClosedFloatingPointRange<Float>): FloatLinearAxisModel =
        axe(range, 50f to 10f, 200f to 25f, auDela = 50f)

    /**
     * Axe dont l'écart minimal entre graduations est celui du premier des [paliers] (étendue maximale → écart) qui
     * contient l'étendue, [auDela] ensuite. KoalaPlot refuse un écart plus grand que l'étendue.
     */
    private fun axe(
        range: ClosedFloatingPointRange<Float>,
        vararg paliers: Pair<Float, Float>,
        auDela: Float
    ): FloatLinearAxisModel {
        val etendue = range.endInclusive - range.start
        val ecart = paliers.firstOrNull { (maximum, _) -> etendue <= maximum }?.second ?: auDela
        return FloatLinearAxisModel(
            range = range,
            minimumMajorTickIncrement = ecart.coerceAtMost(etendue),
            minimumMajorTickSpacing = ESPACEMENT_GRADUATIONS,
            minorTickCount = GRADUATIONS_SECONDAIRES
        )
    }
}
