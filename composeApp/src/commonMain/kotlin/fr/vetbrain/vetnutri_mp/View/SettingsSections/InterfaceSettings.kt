package fr.vetbrain.vetnutri_mp.View.SettingsSections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.ChoixDeLangue
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Settings
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.EchelleInterface
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.SettingsSection
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import kotlin.math.roundToInt

/** Paramètres > Interface : langue et échelle de l'affichage. */
@Composable
fun InterfaceSettings(viewModel: SettingsViewModel, modifier: Modifier = Modifier) = Column(
    modifier = modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(16.dp)
) {
    SettingsSection(title = translate(Settings.LANGUAGE), icon = Icons.Default.Language) { ChoixDeLangue() }
    val echelle = EchelleInterface.valeur
    SettingsSection(
        title = translate(Settings.SCALE_TITLE),
        subtitle = translate(Settings.SCALE_SUBTITLE),
        icon = Icons.Default.ZoomIn
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            BoutonEchelle("−", translate("settings.scale.reduire"), echelle > EchelleInterface.MIN) {
                viewModel.decrementUiScale()
            }
            Text(
                pourcent((echelle * 100).roundToInt()),
                style = MaterialTheme.typography.h5,
                color = VetNutriColors.PrimaryVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(min = 88.dp)
            )
            BoutonEchelle("+", translate("settings.scale.agrandir"), echelle < EchelleInterface.MAX) {
                viewModel.incrementUiScale()
            }
            if (echelle != 1f) BoutonTexte(translate("settings.scale.normale"), onClick = viewModel::resetUiScale)
        }
    }
}

@Composable
private fun BoutonEchelle(signe: String, action: String, actif: Boolean, onClick: () -> Unit) = OutlinedButton(
    onClick = onClick,
    enabled = actif,
    contentPadding = PaddingValues(0.dp),
    modifier = Modifier.size(48.dp).semantics { contentDescription = action }
) { Text(signe, style = MaterialTheme.typography.h6) }
