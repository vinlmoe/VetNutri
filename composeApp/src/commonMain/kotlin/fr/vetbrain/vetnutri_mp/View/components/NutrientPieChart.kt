package fr.vetbrain.vetnutri_mp.View.Components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.Camembert
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.NutrientPieData
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Chart
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils

/** Constituants représentés, dans l'ordre des parts, avec la clé de leur nom. */
private val CONSTITUANTS = listOf(
    NutrientMain.HUMIDITE to Chart.MOISTURE,
    NutrientMain.PROTEINE to Chart.PROTEIN,
    NutrientMain.LIPIDE to Chart.FAT,
    NutrientMain.ENA to Chart.ENA,
    NutrientMain.CENDRE to Chart.ASH,
    NutrientMain.CELLULOSE to Chart.FIBER
)

/** Répartition des constituants de [aliment], complétés par les équations de [referenceEv] si la fiche les ignore. */
@Composable
fun NutrientPieChart(
    aliment: AlimentEv,
    referenceEv: ReferenceEv? = null,
    equations: EquationSource? = null,
    modifier: Modifier = Modifier
) {
    val parts by produceState<List<NutrientPieData>?>(null, aliment, referenceEv, equations) {
        value = null
        value = calculerRepartition(aliment, referenceEv, equations)
    }
    val chargees = parts
    if (chargees.isNullOrEmpty()) {
        val attente = "auto.view.analysegraphiquealimentsview.chargement_des_donnees"
        CarteMessage(translate(if (chargees == null) attente else Chart.NO_DATA), modifier)
    } else {
        CarteRepartition(chargees, modifier)
    }
}

/** Camembert et sa légende. */
@Composable
private fun CarteRepartition(parts: List<NutrientPieData>, modifier: Modifier) =
    Card(modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
        Column(
            modifier = Modifier.padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            Text(
                translate(Chart.DISTRIBUTION_TITLE),
                style = MaterialTheme.typography.subtitle1,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary
            )
            Camembert(
                valeurs = parts.map { it.value.toFloat() },
                couleurs = parts.map { it.couleur },
                modifier = Modifier.size(200.dp).align(Alignment.CenterHorizontally)
            )
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) { parts.forEach { LigneLegende(it) } }
        }
    }

private val NutrientPieData.couleur: Color get() = Color(colorValue.toULong())

@Composable
private fun CarteMessage(texte: String, modifier: Modifier) = Card(
    modifier = modifier.fillMaxWidth(),
    elevation = AppSizes.elevationSmall,
    backgroundColor = MaterialTheme.colors.surface.copy(alpha = 0.5f)
) {
    Box(Modifier.fillMaxWidth().padding(AppSizes.paddingMedium), contentAlignment = Alignment.Center) {
        Text(
            texte,
            style = MaterialTheme.typography.body2,
            color = couleurDiscrete()
        )
    }
}

@Composable
private fun LigneLegende(part: NutrientPieData) = Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(12.dp).background(part.couleur, MaterialTheme.shapes.small))
        Text(part.name, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium)
    }
    Text(
        "${TextUtils.formatDecimal(part.value, 1)} g (${pourcent(TextUtils.formatDecimal(part.percentage, 1))})",
        style = MaterialTheme.typography.body2,
        color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
    )
}

/** Part de chaque constituant connu et non nul, pour 100 g ; vide si la fiche n'en renseigne aucun. */
private suspend fun calculerRepartition(
    aliment: AlimentEv,
    referenceEv: ReferenceEv?,
    equations: EquationSource?
): List<NutrientPieData> {
    val cent = AlimentRation(
        aliment = aliment, quantite = 100.0, proportion = 100.0, weight = 100.0, densiteEnergetique = 0.0
    )
    val teneurs = CONSTITUANTS.mapNotNull { (constituant, cle) ->
        cent.getNutrientWithComplementary(constituant, equations, referenceEv)
            ?.takeIf { it > 0 }?.let { Triple(constituant, cle, it) }
    }
    val total = teneurs.sumOf { it.third }
    return teneurs.map { (constituant, cle, teneur) ->
        NutrientPieData(translate(cle), teneur, couleurDe(constituant).value.toLong(), teneur / total * 100.0)
    }
}

/** Couleur opaque du constituant, écrite « #RRVVBB » dans l'énumération. */
private fun couleurDe(constituant: NutrientMain): Color =
    Color(constituant.color.removePrefix("#").toLong(16) or 0xFF000000L)
