package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.vetbrain.vetnutri_mp.Theme.AppSizes

/**
 * Dialogue dont le contenu défile entre un titre et des boutons toujours visibles ; plein écran
 * sous [AppSizes.breakpointCompact].
 */
@Composable
fun DialogueAdaptatif(
    titre: String,
    onDismiss: () -> Unit,
    boutons: @Composable () -> Unit,
    contenu: @Composable () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val compact = maxWidth < AppSizes.breakpointCompact
            Surface(
                shape = if (compact) RoundedCornerShape(0.dp) else MaterialTheme.shapes.medium,
                elevation = 8.dp,
                modifier = if (compact) Modifier.fillMaxSize()
                else Modifier.widthIn(max = 640.dp).fillMaxWidth(0.9f).heightIn(max = maxHeight * 0.9f)
            ) {
                Column(Modifier.padding(AppSizes.paddingMedium)) {
                    Text(
                        titre, style = MaterialTheme.typography.h6,
                        modifier = Modifier.padding(bottom = AppSizes.paddingSmall)
                    )
                    Column(
                        modifier = Modifier.weight(1f, fill = compact).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
                    ) { contenu() }
                    Divider(Modifier.padding(vertical = AppSizes.paddingSmall))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) { boutons() }
                }
            }
        }
    }
}
