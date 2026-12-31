package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.Divider
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.GrapheXY
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.ConsultationItem
import fr.vetbrain.vetnutri_mp.ViewModel.ExamAnalysisMetricId
import fr.vetbrain.vetnutri_mp.ViewModel.ExamGradingViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.MetricDistribution
import io.github.koalaplot.core.bar.DefaultBar
import io.github.koalaplot.core.bar.VerticalBarPlot
import io.github.koalaplot.core.bar.verticalBarPlotEntry
import io.github.koalaplot.core.line.LinePlot
import io.github.koalaplot.core.style.LineStyle
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.xygraph.FloatLinearAxisModel
import io.github.koalaplot.core.xygraph.Point
import kotlin.math.abs

/** En deçà, deux valeurs sont tenues pour égales. */
private const val NEGLIGEABLE = 1e-9

/** Copies en deçà desquelles la forme d'une distribution ne veut rien dire. */
private const val COPIES_A_INTERPRETER = 3

/** Critère en cours de saisie : ses bornes et ses points, tels qu'ils sont tapés. */
private data class SaisieCritere(val min: String = "", val max: String = "", val points: String = "1") {
    val borneMin: Double? get() = min.enNombre()
    val borneMax: Double? get() = max.enNombre()
    val pointsLus: Double get() = points.enNombre() ?: 1.0

    /** Nombre de [valeurs] entre les bornes saisies. */
    fun compter(valeurs: List<Double>): Int {
        val min = borneMin
        val max = borneMax
        return valeurs.count { (min == null || it >= min) && (max == null || it <= max) }
    }
}

/** Étape « Analyse » : distribution de chaque mesure dans les copies, pour choisir les seuils du barème. */
@Composable
internal fun EtapeAnalyse(gradingViewModel: ExamGradingViewModel, copies: List<ConsultationItem>, nbCopies: Int) {
    val distributions by gradingViewModel.metricDistributions.collectAsState()
    val sansProposition by gradingViewModel.copiesSansProposition.collectAsState()
    val saisies = remember { mutableStateMapOf<ExamAnalysisMetricId, SaisieCritere>() }
    fun saisie(d: MetricDistribution) =
        saisies[d.metricId] ?: SaisieCritere(pts(d.suggestedLow), pts(d.suggestedHigh))

    CarteTitree(
        translate("auto.view.crossconsultationgradingview.analyse_type_rmd_distribution"),
        aide = translate("notation.analyseAide", nbCopies.toString()),
        action = {
            TextButton(
                onClick = {
                    distributions.forEach { d ->
                        saisies[d.metricId] = saisie(d).copy(min = pts(d.p10), max = pts(d.p90))
                    }
                },
                enabled = distributions.isNotEmpty()
            ) {
                Text(translate("auto.view.crossconsultationgradingview.appliquer_seuil_robuste"), fontSize = 12.sp)
            }
        }
    ) {
        if (copies.isEmpty()) Text(
            translate("notation.aucuneCopie"), fontSize = 13.sp, color = VetNutriColors.Avertissement
        )
        if (sansProposition > 0) Text(
            translate("notation.sansProposition", sansProposition.toString()), fontSize = 13.sp,
            color = VetNutriColors.Avertissement
        )
        distributions.forEach { d ->
            Divider()
            Text(d.label, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            AnalyseDUneMesure(d, saisie(d), onSaisie = { saisies[d.metricId] = it }) { s ->
                gradingViewModel.applyAnalysisMetricAsCriterion(d.metricId, s.borneMin, s.borneMax, s.pointsLus)
            }
        }
    }

    CritereNutrimentLibre(gradingViewModel, copies)
}

@Composable
private fun AnalyseDUneMesure(
    distribution: MetricDistribution,
    saisie: SaisieCritere,
    onSaisie: (SaisieCritere) -> Unit,
    onAppliquer: (SaisieCritere) -> Unit
) {
    val nombre = distribution.count.toString()
    // Valeur identique sur toutes les copies : rien à départager, pas de graphique
    if (distribution.max - distribution.min <= NEGLIGEABLE * (1.0 + abs(distribution.max))) {
        Text(
            translate("notation.valeurUnique", pts(distribution.min), nombre), fontSize = 12.sp,
            color = couleurDiscrete()
        )
        return
    }
    Text(
        translate(
            "notation.resumeDistribution", nombre, pts(distribution.min), pts(distribution.p10),
            pts(distribution.median), pts(distribution.p90), pts(distribution.max)
        ),
        fontSize = 12.sp, color = couleurDiscrete()
    )
    LectureDeLaDistribution(distribution)
    HistogrammeDesValeurs(distribution, listOfNotNull(saisie.borneMin, saisie.borneMax))
    FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 6.dp) {
        ChampsCritere(saisie, onSaisie)
        BoutonPrincipal(
            translate("auto.view.crossconsultationgradingview.appliquer_critere"),
            onClick = { onAppliquer(saisie) }, modifier = Modifier.padding(top = 8.dp), taille = 12.sp
        )
    }
    // Effet immédiat du seuil : combien de copies le valideraient
    val dans = saisie.compter(distribution.values)
    Text(
        translate("notation.copiesDansSeuils", dans.toString(), nombre), fontSize = 12.sp,
        color = if (dans == 0 || dans == distribution.count) VetNutriColors.Avertissement else VetNutriColors.Conforme
    )
}

/** Bornes et points d'un critère, à placer dans une rangée. */
@Composable
private fun ChampsCritere(saisie: SaisieCritere, onSaisie: (SaisieCritere) -> Unit) {
    ChampSeuil(translate("notation.min"), saisie.min) { onSaisie(saisie.copy(min = it)) }
    ChampSeuil(translate("notation.max"), saisie.max) { onSaisie(saisie.copy(max = it)) }
    ChampSeuil(translate("auto.view.crossconsultationgradingview.pts"), saisie.points, largeur = 80.dp) {
        onSaisie(saisie.copy(points = it))
    }
}

@Composable
private fun ChampSeuil(label: String, valeur: String, largeur: Dp = 110.dp, onChange: (String) -> Unit) {
    ChampTexte(
        value = valeur,
        onValueChange = onChange,
        label = { Text(label, fontSize = 11.sp) },
        singleLine = true,
        isError = valeur.isNotBlank() && valeur.enNombre() == null,
        modifier = Modifier.width(largeur)
    )
}

/** Ajoute au barème un critère sur un nutriment quelconque des copies. */
@Composable
private fun CritereNutrimentLibre(gradingViewModel: ExamGradingViewModel, copies: List<ConsultationItem>) {
    val nutriments = remember(copies) { nutrimentsDesCopies(copies) }
    if (nutriments.isEmpty()) return
    var choisi by remember { mutableStateOf<String?>(null) }
    var saisie by remember { mutableStateOf(SaisieCritere()) }
    CarteTitree(
        translate("auto.view.crossconsultationgradingview.critere_numerique_sur_n_importe_quel_nutriment"),
        aide = translate("notation.nutrimentAide")
    ) {
        DropdownField(
            label = translate("nutrientComponents.columnNutrient"),
            selectedValue = choisi,
            options = nutriments.keys.toList(),
            onValueChange = { choisi = it },
            valueToString = { nutriments[it] ?: it },
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 6.dp) {
            ChampsCritere(saisie) { saisie = it }
            BoutonPrincipal(
                translate("auto.view.crossconsultationgradingview.ajouter_critere_nutriment"),
                onClick = {
                    choisi?.let {
                        gradingViewModel.applyNutrientCriterion(
                            it, saisie.borneMin, saisie.borneMax, saisie.pointsLus
                        )
                    }
                },
                enabled = choisi != null && (saisie.borneMin != null || saisie.borneMax != null),
                modifier = Modifier.padding(top = 8.dp),
                taille = 12.sp
            )
        }
    }
}

/** Histogramme d'une mesure ; un trait pointillé marque chacun des [seuils]. */
@Composable
@OptIn(ExperimentalKoalaPlotApi::class)
private fun HistogrammeDesValeurs(distribution: MetricDistribution, seuils: List<Double>) {
    val classes = distribution.histogram
    if (classes.isEmpty()) return
    val debut = classes.first().from.toFloat()
    val fin = classes.last().to.toFloat()
    val xRange = if (debut == fin) (debut - 1f)..(fin + 1f) else debut..fin
    val yRange = 0f..(classes.maxOf { it.count } * 1.15f).coerceAtLeast(1.15f)
    val barres = remember(classes) {
        classes.map { verticalBarPlotEntry(((it.from + it.to) / 2.0).toFloat(), 0f, it.count.toFloat()) }
    }

    GrapheXY(
        xAxisLabels = { GraphFormattingUtils.formatAxisTick(it, xRange) },
        yAxisLabels = { GraphFormattingUtils.formatAxisTick(it, yRange) },
        xAxisModel = FloatLinearAxisModel(
            xRange,
            minimumMajorTickIncrement = ((xRange.endInclusive - xRange.start) / 5f).coerceAtLeast(0.1f)
        ),
        yAxisModel = FloatLinearAxisModel(yRange, minimumMajorTickIncrement = 1f),
        xAxisTitle = distribution.label,
        yAxisTitle = translate("notation.nombreCopies"),
        modifier = Modifier.fillMaxWidth().height(200.dp)
    ) {
        VerticalBarPlot(data = barres, bar = { _, _, _ ->
            DefaultBar(
                brush = SolidColor(VetNutriColors.Primary.copy(alpha = 0.70f)), modifier = Modifier.fillMaxSize()
            )
        }, barWidth = 0.92f)
        seuils.forEach {
            val x = it.toFloat()
            LinePlot(
                data = listOf(Point(x, yRange.start), Point(x, yRange.endInclusive)),
                lineStyle = LineStyle(
                    brush = SolidColor(VetNutriColors.Avertissement), strokeWidth = 2.dp,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                )
            )
        }
    }
}

/** Dispersion, asymétrie et valeurs extrêmes en mots, puis seuils conseillés. */
@Composable
private fun LectureDeLaDistribution(d: MetricDistribution) {
    if (d.count < COPIES_A_INTERPRETER) {
        Text(
            translate(
                "auto.view.crossconsultationgradingview." +
                    "analyse_reflexive_effectif_trop_faible_pour_inte"
            ),
            fontSize = 12.sp, color = couleurDiscrete()
        )
        return
    }
    Text(
        translate(
            "auto.view.crossconsultationgradingview.reflective_analysis",
            translate(dispersion(d)), translate(forme(d)), translate(extremes(d))
        ),
        fontSize = 12.sp, color = couleurDiscrete()
    )
    Text(
        translate(
            "auto.view.crossconsultationgradingview.threshold_advice", pts(d.p10), pts(d.p90),
            pts(d.suggestedLow), pts(d.suggestedHigh)
        ),
        fontSize = 12.sp, color = couleurDiscrete()
    )
}

/** Écart entre les 10e et 90e centiles. */
private val MetricDistribution.ecart: Double get() = (p90 - p10).coerceAtLeast(0.0)

private fun dispersion(d: MetricDistribution): String {
    val relative = d.ecart / abs(d.median)
    return when {
        abs(d.median) <= NEGLIGEABLE -> "notation.dispersion.inconnue"
        relative < 0.25 -> "notation.dispersion.faible"
        relative < 0.60 -> "notation.dispersion.moderee"
        else -> "notation.dispersion.elevee"
    }
}

/** Compare l'étendue au-dessus de la médiane à celle au-dessous. */
private fun forme(d: MetricDistribution): String {
    val basse = d.median - d.min
    val rapport = if (basse > NEGLIGEABLE) (d.max - d.median) / basse else Double.POSITIVE_INFINITY
    return when {
        rapport > 1.6 -> "notation.forme.droite"
        rapport < 0.62 -> "notation.forme.gauche"
        else -> "notation.forme.centree"
    }
}

private fun extremes(d: MetricDistribution): String {
    val hauts = d.max > d.p90 + 1.5 * d.ecart
    val bas = d.min < d.p10 - 1.5 * d.ecart
    return when {
        hauts && bas -> "notation.extremes.deux"
        hauts -> "notation.extremes.hauts"
        bas -> "notation.extremes.bas"
        else -> "notation.extremes.aucun"
    }
}
