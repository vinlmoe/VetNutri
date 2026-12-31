package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay

/** [IconWithTooltip] dans une cible d'au moins 48 dp, comme `IconButton`. */
@Composable
fun IconButtonWithTooltip(
    imageVector: ImageVector,
    contentDescription: String?,
    tooltip: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = LocalContentColor.current,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier
) = IconWithTooltip(
    imageVector = imageVector,
    contentDescription = contentDescription,
    tooltip = tooltip,
    onClick = onClick,
    enabled = enabled,
    tint = tint,
    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).then(modifier),
    iconModifier = iconModifier
)

/** Icône cliquable et son infobulle, au survol (après une demi-seconde) ou à l'appui long (pendant deux secondes). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IconWithTooltip(
    imageVector: ImageVector,
    contentDescription: String?,
    tooltip: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = LocalContentColor.current,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier
) {
    var survol by remember { mutableStateOf(false) }
    var parSurvol by remember { mutableStateOf(false) }
    var parAppui by remember { mutableStateOf(false) }
    LaunchedEffect(survol) {
        // Le délai évite un clignotement quand la souris ne fait que passer
        if (survol) delay(500)
        parSurvol = survol
    }
    LaunchedEffect(parAppui) {
        if (parAppui) {
            delay(2000)
            parAppui = false
        }
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .combinedClickable(enabled = enabled, onClick = onClick, onLongClick = { parAppui = true })
            .auSurvol { survol = it }
    ) {
        Icon(imageVector, contentDescription = contentDescription, tint = tint, modifier = iconModifier)
        if (parSurvol || parAppui) TooltipBubble(tooltip) {
            parSurvol = false
            parAppui = false
        }
    }
}

/** Infobulle sur n'importe quel contenu, au survol seulement. */
@Composable
fun TooltipArea(tooltip: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    var survol by remember { mutableStateOf(false) }
    Box(modifier.auSurvol { survol = it }) {
        content()
        if (survol) TooltipBubble(tooltip) { survol = false }
    }
}

private fun Modifier.auSurvol(onSurvol: (Boolean) -> Unit): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            when (awaitPointerEvent().type) {
                PointerEventType.Enter -> onSurvol(true)
                PointerEventType.Exit -> onSurvol(false)
            }
        }
    }
}

/** La bulle seule, sous son parent : pour un graphique qui choisit lui-même quand l'afficher. */
@Composable
fun TooltipBubble(text: String, onDismiss: () -> Unit) {
    val decalage = with(LocalDensity.current) { 40.dp.roundToPx() }
    val forme = RoundedCornerShape(4.dp)
    Popup(
        alignment = Alignment.BottomCenter,
        offset = IntOffset(0, decalage),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false)
    ) {
        Box(Modifier.shadow(4.dp, forme).background(Color.DarkGray, forme).padding(8.dp)) {
            Text(text, style = MaterialTheme.typography.caption, color = Color.White)
        }
    }
}
