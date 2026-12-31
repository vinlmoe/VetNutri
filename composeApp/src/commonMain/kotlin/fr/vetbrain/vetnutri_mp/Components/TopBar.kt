package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes

/**
 * Barre du haut d'un écran : titre, puis [actions]. [onBackClick] ajoute la flèche de retour et répond au geste
 * retour du système ([RetourSysteme]) ; [onSettingsClick] ajoute le bouton Paramètres.
 */
@Composable
fun TopBar(
    title: String,
    onBackClick: (() -> Unit)? = null,
    onSettingsClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) {
    if (onBackClick != null) RetourSysteme(onBackClick)
    val espacement = Arrangement.spacedBy(AppSizes.paddingSmall)
    Row(
        modifier = modifier.fillMaxWidth().padding(AppSizes.paddingMedium),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Le titre cède la place aux boutons (sinon ils sont écrasés sur un téléphone)
        Row(
            modifier = Modifier.weight(1f, fill = false),
            horizontalArrangement = espacement,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBackClick != null) {
                BoutonBarre(Icons.AutoMirrored.Default.ArrowBack, translate("commun.retour"), onBackClick)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.h5,
                maxLines = if (onBackClick == null) 1 else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis
            )
        }
        Row(horizontalArrangement = espacement, verticalAlignment = Alignment.CenterVertically) {
            actions()
            if (onSettingsClick != null) {
                BoutonBarre(Icons.Default.Settings, translate("topBar.settings"), onSettingsClick)
            }
        }
    }
}

/** [TopBar] des écrans secondaires : titre et retour, sans Paramètres. */
@Composable
fun TopBarSimple(
    title: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) = TopBar(title, onBackClick = onNavigateBack, modifier = modifier, actions = actions)

@Composable
private fun BoutonBarre(icone: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(AppSizes.iconSizeLarge)) {
        Icon(icone, contentDescription = description, modifier = Modifier.size(AppSizes.iconSizeMedium))
    }
}
