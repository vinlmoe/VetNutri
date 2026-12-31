package fr.vetbrain.vetnutri_mp.View.SettingsComponents

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Voile et cercle d'attente par-dessus l'écran, tant que [isVisible]. */
@Composable
fun FullScreenProgressIndicator(isVisible: Boolean, modifier: Modifier = Modifier) {
    if (isVisible) Box(
        modifier = modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center
    ) { CircularProgressIndicator(color = VetNutriColors.Primary) }
}
