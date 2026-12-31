package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import fr.vetbrain.vetnutri_mp.Theme.AppSizes

/**
 * Courte phrase grise au milieu d'un panneau sans contenu, sous une [icone] facultative ; pour un écran entier et son
 * premier geste : [EtatVide].
 */
@Composable
fun CenteredMessage(message: String, modifier: Modifier = Modifier, icone: ImageVector? = null) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            icone?.let {
                Icon(it, contentDescription = null, Modifier.size(AppSizes.iconSizeLarge), tint = Color.Gray)
            }
            Text(message, style = MaterialTheme.typography.body1, color = Color.Gray, textAlign = TextAlign.Center)
        }
    }
}
