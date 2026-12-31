package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Service.ShareLink
import fr.vetbrain.vetnutri_mp.Utils.rememberCopierTexte
import kotlin.time.Clock
import kotlin.time.Instant

/** Après un partage en ligne : code QR à scanner (identifiant, clé de déchiffrement), durée de vie, avertissements. */
@Composable
fun ShareLinkDialog(
    shareLink: ShareLink,
    onDismiss: () -> Unit,
    onShare: (() -> Unit)? = null
) {
    val donneesQr = shareLink.qrCodeData
    val copier = rememberCopierTexte()
    var copie by remember { mutableStateOf(false) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Share, contentDescription = null)
                Text(translate("shareDialog.exportSuccessTitle"))
            }
        },
        text = { ContenuPartage(shareLink) },
        confirmButton = {
            val primaire = MaterialTheme.colors.primary
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (donneesQr != null) Button(
                    onClick = {
                        copier(donneesQr)
                        copie = true
                    },
                    colors = ButtonDefaults.buttonColors(if (copie) primaire.copy(alpha = 0.7f) else primaire)
                ) {
                    IconeEtTexte(
                        if (copie) Icons.Default.Check else Icons.Default.ContentCopy,
                        translate(if (copie) "shareDialog.copiedConfirmation" else "shareDialog.copyQrJson")
                    )
                }
                onShare?.let {
                    Button(onClick = it) { IconeEtTexte(Icons.Default.Share, translate("shareDialog.share")) }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(translate(General.CLOSE)) } }
    )
}

@Composable
private fun IconeEtTexte(icone: ImageVector, texte: String) {
    Icon(icone, contentDescription = null)
    Spacer(Modifier.width(4.dp))
    Text(texte)
}

/** Corps de [ShareLinkDialog]. */
@Composable
private fun ContenuPartage(shareLink: ShareLink) {
    val donneesQr = shareLink.qrCodeData
    val petit = MaterialTheme.typography.caption
    val courant = MaterialTheme.typography.body2
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(translate("shareDialog.uploadSuccess"), style = courant)
        Text(
            translate(if (donneesQr != null) "shareDialog.scanQrEncrypted" else "shareDialog.scanQrId"),
            style = courant,
            fontWeight = FontWeight.Bold
        )
        if (donneesQr != null && "\"key\"" in donneesQr) {
            Text(translate("shareDialog.decryptionKeyWarning"), style = petit, color = MaterialTheme.colors.error)
        }
        CodeQrView(
            texte = donneesQr ?: shareLink.binId,
            description = translate("qrCodeView.contentDescription"),
            modifier = Modifier.padding(16.dp).size(256.dp)
        )
        if (donneesQr != null) {
            Text(translate("shareDialog.qrDataLabel"), style = courant, fontWeight = FontWeight.Bold)
            SelectionContainer {
                ChampTexte(
                    value = donneesQr,
                    onValueChange = {},
                    readOnly = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(translate("shareDialog.qrJsonFieldLabel")) },
                    maxLines = 3
                )
            }
        }
        val duree = shareLink.expiresAt?.let { Instant.fromEpochMilliseconds(it) - Clock.System.now() }
        Text(
            text = duree?.let { translate("shareDialog.expiresInHours", it.inWholeHours.toString()) }
                ?: translate("shareDialog.noAutoExpiration"),
            style = petit,
            color = MaterialTheme.colors.secondary
        )
        // Sans clé d'API, l'envoi a des limites que le service signale
        shareLink.warnings.forEach { avertissement ->
            Text(
                translate("shareDialog.warningPrefix", avertissement),
                style = petit,
                color = MaterialTheme.colors.error
            )
        }
    }
}
