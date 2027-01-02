package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material.AlertDialog
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.LocalCompteEnLigne
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.MenuParametres
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.OngletParametres
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.SelecteurParametres
import fr.vetbrain.vetnutri_mp.View.SettingsSections.AdministrationSettings
import fr.vetbrain.vetnutri_mp.View.SettingsSections.CompteSynchronisationSettings
import fr.vetbrain.vetnutri_mp.View.SettingsSections.ImportExportSettings
import fr.vetbrain.vetnutri_mp.View.SettingsSections.InterfaceSettings
import fr.vetbrain.vetnutri_mp.View.SettingsSections.RecipeEditView
import fr.vetbrain.vetnutri_mp.ViewModel.ImportViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel

/** À partir de cette largeur, les sections restent affichées à gauche. */
private val AVEC_MENU = 900.dp

/** Une section de réglages reste à portée de lecture ; le compte, sur deux colonnes, et les recettes prennent la place. */
private val OngletParametres.largeur: Dp
    get() = when (this) {
        OngletParametres.SYNCHRONISATION, OngletParametres.RECETTES -> 1200.dp
        else -> 760.dp
    }

/** Paramètres de l'application, un onglet par section ; [ongletInitial] s'ouvre d'abord. */
@Composable
fun SettingsView(
    viewModel: SettingsViewModel,
    importViewModel: ImportViewModel,
    onImportAnimals: () -> Unit,
    onAnimalListRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onSpeciesClick: (Espece) -> Unit = {},
    onBackupClick: () -> Unit = {},
    onLegacyMigrationClick: () -> Unit = {},
    onBulkBiblioClick: () -> Unit = {},
    isExamMode: Boolean = false,
    ongletInitial: OngletParametres = OngletParametres.INTERFACE
) {
    var onglet by remember { mutableStateOf(ongletInitial) }
    val indisponible = OngletParametres.RECETTES.takeIf { isExamMode }
    val section = @Composable {
        val pleineLargeur = Modifier.fillMaxWidth()
        when (onglet) {
            OngletParametres.INTERFACE -> InterfaceSettings(viewModel, pleineLargeur)
            OngletParametres.PREFERENCES -> PreferencesSection(viewModel, pleineLargeur, onSpeciesClick)
            OngletParametres.IMPORTATION -> ImportExportSettings(
                viewModel = viewModel,
                importViewModel = importViewModel,
                onImportAnimals = onImportAnimals,
                onLegacyMigrationClick = onLegacyMigrationClick,
                onAnimalListRefresh = onAnimalListRefresh
            )
            OngletParametres.RECETTES -> SectionRecettes(viewModel, isExamMode)
            OngletParametres.ADMINISTRATION -> AdministrationSettings(
                viewModel = viewModel,
                onAnimalListRefresh = onAnimalListRefresh,
                onBackupClick = onBackupClick,
                onBulkBiblioClick = onBulkBiblioClick,
                modifier = pleineLargeur
            )
            OngletParametres.SYNCHRONISATION -> SectionSynchronisation()
            OngletParametres.DOCUMENTS -> LocalOutilDocuments.current?.Reglages()
        }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth >= AVEC_MENU) Row(Modifier.fillMaxSize()) {
            MenuParametres(onglet, indisponible, { onglet = it }, Modifier.width(248.dp).fillMaxHeight())
            Divider(Modifier.fillMaxHeight().width(1.dp))
            Box(
                Modifier.weight(1f).fillMaxHeight().padding(24.dp).wrapContentWidth(Alignment.Start)
                    .widthIn(max = onglet.largeur)
            ) { section() }
        } else Column(Modifier.fillMaxSize()) {
            SelecteurParametres(onglet, indisponible, { onglet = it })
            Box(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(bottom = 8.dp)) { section() }
        }
    }
    ResultatImportReferentiels(importViewModel)
}

@Composable
private fun SectionRecettes(viewModel: SettingsViewModel, enExamen: Boolean) {
    if (enExamen) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(translate("auto.view.settingsview.recettes_indisponibles_en_mode_examen"))
        }
    } else {
        val recettes = rememberViewModel(viewModel) { viewModel.editeurDeRecettes() }
        RecipeEditView(viewModel = recettes, modifier = Modifier.fillMaxWidth())
    }
}

/** Compte de la version web (session, espace, déconnexion) ou synchronisation de l'appareil. */
@Composable
private fun SectionSynchronisation() {
    val compteEnLigne = LocalCompteEnLigne.current
    val synchronisation = LocalSynchronisation.current
    when {
        compteEnLigne != null -> compteEnLigne()
        synchronisation != null -> CompteSynchronisationSettings(synchronisation, Modifier.fillMaxWidth())
        else -> Text(translate("sync.indisponible"))
    }
}

/** Fin d'un import de référentiels, annoncée quel que soit l'onglet ouvert. */
@Composable
private fun ResultatImportReferentiels(importViewModel: ImportViewModel) {
    val message by importViewModel.nutritionalRequirementImportResultMessage.collectAsState()
    val resultat = message?.takeIf { it.reussite || it.echec } ?: return
    AlertDialog(
        onDismissRequest = importViewModel::resetImportResult,
        title = {
            Text(
                translate("dialog.resultImportAnimals.title"),
                style = MaterialTheme.typography.h6,
                color = if (resultat.reussite) VetNutriColors.Primary else VetNutriColors.Error
            )
        },
        text = { Text(resultat, style = MaterialTheme.typography.body2) },
        confirmButton = { BoutonPrincipal(translate("general.ok"), onClick = importViewModel::resetImportResult) }
    )
}

// L'issue d'un import de référentiels est portée par le premier caractère de son message
internal val String.reussite: Boolean get() = startsWith("✅")
internal val String.echec: Boolean get() = startsWith("❌")
