package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate

/** Avant un export : remplacer les noms (non par défaut) et chiffrer le fichier (oui par défaut). */
@Composable
fun AnonymizationDialog(
    onConfirm: (shouldAnonymize: Boolean, shouldEncrypt: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var anonymiser by remember { mutableStateOf(false) }
    var chiffrer by remember { mutableStateOf(true) }
    val style = MaterialTheme.typography.body2

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Info, contentDescription = null)
                Text(translate("anonymizationDialog.title"))
            }
        },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(translate("anonymizationDialog.question"), style = MaterialTheme.typography.body1)
                Text(translate("anonymizationDialog.replacementIntro"), style = style, fontWeight = FontWeight.Bold)
                Text(translate("anonymizationDialog.replacementDetails"), style = style)
                Divider()
                LigneACocher(translate("anonymizationDialog.anonymizeData"), anonymiser, { anonymiser = it })
                Divider()
                Text(translate("anonymizationDialog.encryptQuestion"), style = style, fontWeight = FontWeight.Bold)
                LigneACocher(translate("anonymizationDialog.encryptRecommended"), chiffrer, { chiffrer = it })
                if (!chiffrer) Text(
                    translate("anonymizationDialog.noEncryptionWarning"),
                    style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.error
                )
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(anonymiser, chiffrer) }) {
                Text(translate("commun.continuer"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(translate(General.CANCEL)) } }
    )
}
