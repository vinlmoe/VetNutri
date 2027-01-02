package fr.vetbrain.vetnutri_mp.View.SettingsComponents

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Tab
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ImportExport
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Settings as Cles
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Groupe de sections : ce qui règle l'application, puis ce qui agit sur les données. */
enum class GroupeParametres(internal val cle: String) {
    APPLICATION("settings.groupeApplication"),
    DONNEES("settings.groupeDonnees")
}

/** Sections des paramètres, dans l'ordre affiché. [DOCUMENTS] n'existe que sur ordinateur. */
enum class OngletParametres(
    internal val groupe: GroupeParametres,
    internal val cle: String,
    internal val icone: ImageVector
) {
    INTERFACE(GroupeParametres.APPLICATION, Cles.TAB_INTERFACE, Icons.Default.Settings),
    PREFERENCES(GroupeParametres.APPLICATION, Cles.TAB_PREFERENCES, Icons.Default.Person),
    SYNCHRONISATION(GroupeParametres.APPLICATION, "settings.tabSync", Icons.Default.Sync),
    DOCUMENTS(GroupeParametres.APPLICATION, "settings.tabDocuments", Icons.Default.Description),
    RECETTES(GroupeParametres.DONNEES, Cles.TAB_RECIPES, Icons.Default.Restaurant),
    IMPORTATION(GroupeParametres.DONNEES, Cles.TAB_IMPORT, Icons.Default.ImportExport),
    ADMINISTRATION(GroupeParametres.DONNEES, Cles.TAB_ADMINISTRATION, Icons.Default.AdminPanelSettings)
}

/** Sections proposées ici : [OngletParametres.DOCUMENTS] seulement si l'application a des réglages à y montrer. */
@Composable
private fun ongletsProposes(): Map<GroupeParametres, List<OngletParametres>> {
    val avecDocuments = LocalOutilDocuments.current?.aDesReglages == true
    return OngletParametres.entries.filter { it != OngletParametres.DOCUMENTS || avecDocuments }.groupBy { it.groupe }
}

@Composable
private fun TitreDeGroupe(groupe: GroupeParametres) = Text(
    translate(groupe.cle),
    style = MaterialTheme.typography.body2,
    color = couleurDiscrete(),
    modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 4.dp).semantics { heading() }
)

/** Écran large : les sections l'une sous l'autre ; [indisponible] (recettes pendant un examen) est grisé. */
@Composable
internal fun MenuParametres(
    choisi: OngletParametres,
    indisponible: OngletParametres?,
    onChoix: (OngletParametres) -> Unit,
    modifier: Modifier = Modifier
) = Column(modifier.verticalScroll(rememberScrollState()).selectableGroup().padding(12.dp)) {
    ongletsProposes().forEach { (groupe, onglets) ->
        TitreDeGroupe(groupe)
        onglets.forEach { onglet ->
            val actif = onglet != indisponible
            val estChoisi = onglet == choisi
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (estChoisi) VetNutriColors.Primary.copy(alpha = 0.12f) else Color.Transparent)
                    .selectable(estChoisi, enabled = actif, role = Role.Tab) { onChoix(onglet) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) { NomDeSection(onglet, estChoisi, actif) }
        }
    }
}

/** Écran étroit : la section ouverte, qui déroule la liste de toutes les autres. */
@Composable
internal fun SelecteurParametres(
    choisi: OngletParametres,
    indisponible: OngletParametres?,
    onChoix: (OngletParametres) -> Unit,
    modifier: Modifier = Modifier
) = BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
    var ouvert by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { ouvert = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        NomDeSection(choisi, choisi = true, actif = true)
        Spacer(Modifier.weight(1f))
        Icon(
            Icons.Default.ArrowDropDown,
            contentDescription = translate("settings.autresSections"),
            tint = VetNutriColors.Primary
        )
    }
    DropdownMenu(ouvert, onDismissRequest = { ouvert = false }, modifier = Modifier.width(maxWidth)) {
        ongletsProposes().forEach { (groupe, onglets) ->
            TitreDeGroupe(groupe)
            onglets.forEach { onglet ->
                val actif = onglet != indisponible
                DropdownMenuItem(
                    onClick = {
                        ouvert = false
                        onChoix(onglet)
                    },
                    enabled = actif
                ) { NomDeSection(onglet, onglet == choisi, actif) }
            }
        }
    }
}

@Composable
private fun RowScope.NomDeSection(onglet: OngletParametres, choisi: Boolean, actif: Boolean) {
    Icon(
        onglet.icone,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
        tint = if (actif) VetNutriColors.Primary else Color.Gray
    )
    Spacer(Modifier.width(12.dp))
    Text(
        translate(onglet.cle),
        style = MaterialTheme.typography.body2,
        fontWeight = if (choisi) FontWeight.Bold else FontWeight.Normal,
        color = when {
            !actif -> Color.Gray
            choisi -> VetNutriColors.PrimaryVariant
            else -> MaterialTheme.colors.onSurface
        }
    )
}
