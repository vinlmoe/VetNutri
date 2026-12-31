package fr.vetbrain.vetnutri_mp.View.SettingsComponents

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Tab
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AdaptiveTabRow
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Settings as Cles
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Onglets des paramètres, dans l'ordre affiché. [DOCUMENTS] reste le dernier : il n'existe que sur ordinateur. */
enum class OngletParametres(internal val cle: String, internal val icone: ImageVector) {
    INTERFACE(Cles.TAB_INTERFACE, Icons.Default.Settings),
    PREFERENCES(Cles.TAB_PREFERENCES, Icons.Default.Person),
    IMPORTATION(Cles.TAB_IMPORT, Icons.Default.Build),
    EXCEL(Cles.TAB_EXCEL, Icons.Default.TableChart),
    RECETTES(Cles.TAB_RECIPES, Icons.Default.Restaurant),
    ADMINISTRATION(Cles.TAB_ADMINISTRATION, Icons.Default.AdminPanelSettings),
    SYNCHRONISATION("settings.tabSync", Icons.Default.Sync),
    DOCUMENTS("settings.tabDocuments", Icons.Default.Description)
}

/** Barre des onglets des paramètres ; [indisponible] (recettes pendant un examen) est grisé et ne s'ouvre pas. */
@Composable
internal fun BarreOngletsParametres(
    choisi: OngletParametres,
    indisponible: OngletParametres?,
    onChoix: (OngletParametres) -> Unit
) {
    val avecDocuments = LocalOutilDocuments.current?.aDesReglages == true
    val onglets = OngletParametres.entries.filter { it != OngletParametres.DOCUMENTS || avecDocuments }
    AdaptiveTabRow(
        selectedTabIndex = onglets.indexOf(choisi).coerceAtLeast(0),
        tabCount = onglets.size,
        backgroundColor = MaterialTheme.colors.surface,
        contentColor = VetNutriColors.Primary,
        // Icône et libellé côte à côte : plus large qu'un onglet ordinaire
        minTabWidth = 160.dp
    ) {
        onglets.forEach { onglet ->
            OngletAnime(onglet, onglet == choisi, onglet != indisponible, onClick = { onChoix(onglet) })
        }
    }
    Divider(color = VetNutriColors.Primary.copy(alpha = 0.2f), thickness = 1.dp)
}

/** Onglet qui grossit légèrement quand il est [choisi]. */
@Composable
private fun OngletAnime(onglet: OngletParametres, choisi: Boolean, actif: Boolean, onClick: () -> Unit) {
    val echelle by animateFloatAsState(if (choisi) 1.05f else 1f, tween(durationMillis = 200))
    Tab(
        selected = choisi,
        onClick = { if (actif) onClick() },
        modifier = Modifier.padding(vertical = 8.dp).scale(echelle)
    ) {
        Row(
            // Marge latérale : en mode défilant, les onglets ne se touchent pas
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                onglet.icone,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (actif) VetNutriColors.Primary else Color.Gray
            )
            Text(
                translate(onglet.cle),
                style = MaterialTheme.typography.body2,
                fontWeight = if (choisi) FontWeight.Medium else FontWeight.Normal,
                color = if (actif) MaterialTheme.colors.onSurface else Color.Gray
            )
        }
    }
}
