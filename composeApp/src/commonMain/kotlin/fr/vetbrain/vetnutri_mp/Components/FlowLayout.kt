package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.FlowRow as FlowRowCompose

/** Rangées avec retour à la ligne, sur toute la largeur : celles de Compose, réduites à leurs deux espacements. */
@Composable
fun FlowRow(
    modifier: Modifier = Modifier,
    mainAxisSpacing: Dp = 0.dp,
    crossAxisSpacing: Dp = 0.dp,
    content: @Composable () -> Unit
) = FlowRowCompose(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(mainAxisSpacing),
    verticalArrangement = Arrangement.spacedBy(crossAxisSpacing)
) { content() }
