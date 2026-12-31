package fr.vetbrain.vetnutri_mp.Utils

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import fr.vetbrain.vetnutri_mp.R

@Composable
actual fun AppLogo(modifier: Modifier, size: Dp, tint: Color, contentDescription: String?) {
    Image(
        // Pas `ic_launcher` : painterResource ne lit pas les icônes adaptatives (XML), il faut une image
        painter = painterResource(R.mipmap.icon),
        contentDescription = contentDescription,
        modifier = modifier.size(size)
    )
}
