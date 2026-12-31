package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.PlatformUrlOpener
import fr.vetbrain.vetnutri_mp.Utils.UpdateChecker
import fr.vetbrain.vetnutri_mp.Utils.UserErrors

/** Nouvelle version de l'application : numéros de version et page de téléchargement. */
@Composable
fun UpdateDialog(updateResult: UpdateChecker.UpdateCheckResult, onDismiss: () -> Unit) = AppAlertDialog(
    onDismissRequest = onDismiss,
    title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Default.Download, contentDescription = null, tint = VetNutriColors.Primary)
            Text(
                translate("update.app_available_title"),
                style = MaterialTheme.typography.h6,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary
            )
        }
    },
    text = {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CarteVersions(updateResult)
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = 1.dp,
                backgroundColor = VetNutriColors.Primary.copy(alpha = 0.1f)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = VetNutriColors.Primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        translate("update.app_info_message"),
                        style = MaterialTheme.typography.body2,
                        color = MaterialTheme.colors.onSurface
                    )
                }
            }
            CarteTelechargement(updateResult.downloadUrl)
        }
    },
    confirmButton = {
        Button(
            onClick = onDismiss,
            colors = ButtonDefaults.buttonColors(backgroundColor = VetNutriColors.Secondary)
        ) { Text(translate(General.CLOSE)) }
    }
)

@Composable
private fun CarteVersions(resultat: UpdateChecker.UpdateCheckResult) = Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            translate("update.app_versions_available"),
            style = MaterialTheme.typography.subtitle2,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Secondary
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                LibelleDiscret("update.app_current_version_label")
                Text(
                    resultat.currentVersion,
                    style = MaterialTheme.typography.body1,
                    fontWeight = FontWeight.Medium
                )
            }
            Column {
                LibelleDiscret("update.app_new_version_label")
                Text(
                    resultat.newVersion ?: translate("update.app_version_na"),
                    style = MaterialTheme.typography.body1,
                    fontWeight = FontWeight.Bold,
                    color = VetNutriColors.Primary
                )
            }
        }
    }
}

@Composable
private fun LibelleDiscret(cle: String, gras: FontWeight? = null) = Text(
    translate(cle),
    style = MaterialTheme.typography.caption,
    fontWeight = gras,
    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
)

/** Adresse de téléchargement, à copier ou à ouvrir dans le navigateur. */
@Composable
private fun CarteTelechargement(adresse: String) = Card(
    modifier = Modifier.fillMaxWidth(),
    elevation = 2.dp,
    backgroundColor = VetNutriColors.Primary.copy(alpha = 0.05f)
) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            translate("update.app_download_title"),
            style = MaterialTheme.typography.subtitle2,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        Text(
            translate("update.app_download_instructions"),
            style = MaterialTheme.typography.body2,
            color = MaterialTheme.colors.onSurface
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            elevation = 1.dp,
            backgroundColor = MaterialTheme.colors.surface.copy(alpha = 0.8f)
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LibelleDiscret("update.app_download_url_label", gras = FontWeight.Bold)
                SelectionContainer {
                    Text(
                        adresse,
                        style = MaterialTheme.typography.body2,
                        fontFamily = FontFamily.Monospace,
                        color = VetNutriColors.Primary,
                        modifier = Modifier.fillMaxWidth()
                            .background(MaterialTheme.colors.background.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                            .padding(8.dp)
                    )
                }
            }
        }
        BoutonPrincipal(
            onClick = {
                try {
                    PlatformUrlOpener.openUrl(adresse)
                } catch (e: Exception) {
                    // Pas de navigateur : l'adresse reste à recopier
                    UserErrors.report(adresse, e)
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                Icons.AutoMirrored.Default.OpenInNew,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(translate("update.app_open_download_page"), fontWeight = FontWeight.Medium)
        }
    }
}
