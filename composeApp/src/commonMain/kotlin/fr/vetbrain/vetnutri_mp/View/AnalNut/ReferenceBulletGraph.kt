package fr.vetbrain.vetnutri_mp.View.AnalNut

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Data.ContributionIngredient
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ValeurNutritionnelle
import fr.vetbrain.vetnutri_mp.Data.calculerContributionsIngredients
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import io.github.koalaplot.core.bar.BulletGraphs
import io.github.koalaplot.core.bar.FixedFraction
import io.github.koalaplot.core.bar.HorizontalBarIndicator
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.xygraph.FloatLinearAxisModel

/** Part de la hauteur du repère que prend la barre de l'apport. */
private const val EPAISSEUR_APPORT = 0.33f

/**
 * Repère d'un nutriment : l'apport, découpé par ingrédient, sur les zones du référentiel, et les seuils des
 * référentiels de maladie. Rien s'il n'y a rien à tracer. [onClick] ouvre le détail.
 */
@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
internal fun ReferenceBulletGraph(
    valeur: ValeurNutritionnelle,
    contexte: ContexteBesoins,
    ration: Ration,
    equations: EquationSource?,
    onClick: (() -> Unit)? = null
) {
    val nutriment = valeur.nutriment
    val repere = remember(valeur, contexte) { contexte.repere(valeur) } ?: return
    val seuilsMaladies = remember(nutriment, contexte) { contexte.seuilsMaladies(nutriment) }
    val apports by produceState(
        emptyList<ContributionIngredient>(), ration, nutriment, contexte.reference, equations, repere.apport
    ) {
        value = emptyList()
        if (repere.apport > 0.0) {
            value = calculerContributionsIngredients(ration, nutriment, contexte.reference, equations)
        }
    }
    Column(Modifier.fillMaxWidth()) {
        if (onClick != null) InvitationAuClic()
        BulletGraphs(
            Modifier.fillMaxWidth().height(60.dp)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
        ) {
            labelWidth = FixedFraction(0f)
            bullet(FloatLinearAxisModel(0f..repere.maxAxis.toFloat())) {
                axis {
                    labels {
                        Text(
                            GraphFormattingUtils.formatSmartDecimal(it.toDouble()),
                            style = MaterialTheme.typography.caption,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                featuredMeasureBar(repere.apport.toFloat()) {
                    if (apports.isEmpty()) {
                        HorizontalBarIndicator(SolidColor(Color.Gray), fraction = EPAISSEUR_APPORT)
                    } else {
                        BarreParIngredient(apports)
                    }
                }
                ranges(0f) {
                    repere.zones().forEach { zone ->
                        range(zone.fin.toFloat()) { HorizontalBarIndicator(SolidColor(zone.niveau.couleur)) }
                    }
                }
                (repere.seuils + seuilsMaladies).forEach { comparativeMeasure(it.toFloat()) }
            }
        }
    }
}

@Composable
private fun BarreParIngredient(apports: List<ContributionIngredient>) {
    Row(Modifier.fillMaxWidth().fillMaxHeight(EPAISSEUR_APPORT), verticalAlignment = Alignment.CenterVertically) {
        apports.forEach { (index, apport) ->
            Box(
                Modifier.weight(apport.toFloat()).fillMaxHeight().background(VetNutriColors.getFeedColor(index))
            )
        }
    }
}

@Composable
private fun InvitationAuClic() {
    val couleur = VetNutriColors.Primary.copy(alpha = 0.7f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = translate(AnalNut.CLICK_DETAILS),
            tint = couleur,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(translate(AnalNut.CLICK_DETAILS), style = MaterialTheme.typography.caption, color = couleur)
    }
    Spacer(Modifier.height(4.dp))
}
