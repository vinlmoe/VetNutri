package fr.vetbrain.vetnutri_mp.View.SettingsSections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Settings
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.EchelleInterface
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.InfoSection
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.SettingsSection
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import kotlin.math.roundToInt

/** Paramètres > Interface : échelle de l'affichage. */
@Composable
fun InterfaceSettings(viewModel: SettingsViewModel, modifier: Modifier = Modifier) {
    val echelle = EchelleInterface.valeur
    SettingsSection(
        title = translate(Settings.SCALE_TITLE),
        subtitle = translate(Settings.SCALE_SUBTITLE),
        icon = Icons.Default.ZoomIn,
        modifier = modifier.verticalScroll(rememberScrollState())
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BoutonEchelle("-", echelle > EchelleInterface.MIN, viewModel::decrementUiScale)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        pourcent((echelle * 100).roundToInt()),
                        style = MaterialTheme.typography.h5,
                        color = VetNutriColors.Primary
                    )
                    Text(
                        translate(Settings.SCALE_CURRENT),
                        style = MaterialTheme.typography.caption,
                        color = couleurDiscrete()
                    )
                }
                BoutonEchelle("+", echelle < EchelleInterface.MAX, viewModel::incrementUiScale)
            }
            InfoSection(title = translate(Settings.SCALE_INFO_TITLE), message = translate(Settings.SCALE_INFO_MSG))
        }
    }
}

@Composable
private fun BoutonEchelle(signe: String, actif: Boolean, onClick: () -> Unit) = Button(
    onClick = onClick,
    enabled = actif,
    modifier = Modifier.size(AppSizes.buttonHeight),
    colors = ButtonDefaults.buttonColors(backgroundColor = VetNutriColors.Secondary)
) { Text(signe, style = MaterialTheme.typography.h6) }
