package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Theme.AppSizes

/** Étiquette atténuée suivie de sa valeur. */
@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = AppSizes.paddingXSmall)) {
        Text(
            text = label + deuxPoints(),
            style = MaterialTheme.typography.subtitle1,
            color = couleurDiscrete(),
            // Largeur minimale commune pour aligner les valeurs ; une étiquette plus longue élargit sa colonne
            modifier = Modifier.widthIn(min = 180.dp).padding(end = AppSizes.paddingMedium)
        )
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.body1)
    }
}
