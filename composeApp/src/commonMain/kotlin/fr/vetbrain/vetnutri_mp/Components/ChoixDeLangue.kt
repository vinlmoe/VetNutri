package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Langues proposées : code et nom, écrit dans la langue elle-même pour qui ne lit pas l'écran. */
private val LANGUES = listOf("fr" to "Français", "en" to "English", "zh" to "中文")

/** Langue de l'application, appliquée et gardée aussitôt. */
@Composable
fun ChoixDeLangue() = Row(
    modifier = Modifier.selectableGroup(),
    horizontalArrangement = Arrangement.spacedBy(8.dp)
) {
    LANGUES.forEach { (code, nom) ->
        val choisie = LocalizationManager.currentLocale == code
        Text(
            nom,
            style = MaterialTheme.typography.body2,
            color = if (choisie) VetNutriColors.PrimaryVariant else VetNutriColors.Secondary,
            fontWeight = if (choisie) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .background(if (choisie) VetNutriColors.Primary.copy(alpha = 0.12f) else Color.Transparent)
                .selectable(selected = choisie, role = Role.RadioButton) { LocalizationManager.setLocale(code) }
                .heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 14.dp)
        )
    }
}
