package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.padding
import androidx.compose.material.AlertDialog
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate

/** Question à deux réponses ; [isDestructive] met le bouton de confirmation en rouge. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmText: String = translate(General.CONFIRM),
    dismissText: String = translate(General.CANCEL),
    isDestructive: Boolean = false,
    onDismissRequest: () -> Unit = onDismiss,
    modifier: Modifier = Modifier
) = AlertDialog(
    onDismissRequest = onDismissRequest,
    title = { Text(title, style = MaterialTheme.typography.h6) },
    text = { Text(message, style = MaterialTheme.typography.body2) },
    confirmButton = {
        BoutonPrincipal(
            confirmText, Modifier.padding(horizontal = 8.dp), destructif = isDestructive, onClick = onConfirm
        )
    },
    dismissButton = {
        OutlinedButton(onClick = onDismiss, modifier = Modifier.padding(horizontal = 8.dp)) { Text(dismissText) }
    },
    modifier = modifier
)
