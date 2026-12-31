package fr.vetbrain.vetnutri_mp.View.AnalNut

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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.Camembert
import fr.vetbrain.vetnutri_mp.Data.PartNutriment
import fr.vetbrain.vetnutri_mp.Data.ValeurNutritionnelle
import fr.vetbrain.vetnutri_mp.Data.calculerComposition
import fr.vetbrain.vetnutri_mp.Data.calculerOrigineEnergetique
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils

/** Composition de la ration et origine de son énergie, côte à côte. */
@Composable
internal fun CamembertsRation(valeurs: Map<String, ValeurNutritionnelle>) {
    val camemberts = remember(valeurs) {
        listOf(
            AnalNut.COMPOSITION to calculerComposition(valeurs),
            AnalNut.ENERGY_ORIGIN to calculerOrigineEnergetique(valeurs)
        ).filter { (_, parts) -> parts.isNotEmpty() }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        camemberts.forEach { (cleTitre, parts) -> CarteCamembert(translate(cleTitre), parts, Modifier.weight(1f)) }
    }
}

@Composable
private fun CarteCamembert(titre: String, parts: List<PartNutriment>, modifier: Modifier) {
    Card(modifier, elevation = AppSizes.elevationSmall) {
        Column(
            modifier = Modifier.padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = titre,
                style = MaterialTheme.typography.subtitle2,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary
            )
            Camembert(
                valeurs = parts.map { it.quantite.toFloat() },
                couleurs = parts.map { it.nutriment.couleur },
                modifier = Modifier.size(140.dp)
            )
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 150.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                parts.forEach { LegendePart(it) }
            }
        }
    }
}

@Composable
private fun LegendePart(part: PartNutriment) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(12.dp).background(part.nutriment.couleur, MaterialTheme.shapes.small))
            Text(
                text = part.nutriment.translateEnum(),
                style = MaterialTheme.typography.caption,
                fontWeight = FontWeight.Medium
            )
        }
        Text(
            text = pourcent(TextUtils.formatDecimal(part.pourcentage, 1)),
            style = MaterialTheme.typography.caption,
            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
        )
    }
}
