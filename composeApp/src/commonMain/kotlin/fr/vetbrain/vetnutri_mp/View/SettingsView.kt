package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.AlertDialog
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
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.LocalCompteEnLigne
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.BarreOngletsParametres
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.OngletParametres
import fr.vetbrain.vetnutri_mp.View.SettingsSections.AdministrationSettings
import fr.vetbrain.vetnutri_mp.View.SettingsSections.CompteSynchronisationSettings
import fr.vetbrain.vetnutri_mp.View.SettingsSections.ImportExportSettings
import fr.vetbrain.vetnutri_mp.View.SettingsSections.InterfaceSettings
import fr.vetbrain.vetnutri_mp.View.SettingsSections.RecipeEditView
import fr.vetbrain.vetnutri_mp.ViewModel.ImportViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel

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
    Column(modifier.fillMaxSize()) {
        BarreOngletsParametres(
            choisi = onglet,
            indisponible = OngletParametres.RECETTES.takeIf { isExamMode },
            onChoix = { onglet = it }
        )
        Box(Modifier.fillMaxSize().padding(AppSizes.paddingMedium)) {
            val pleineLargeur = Modifier.fillMaxWidth()
            when (onglet) {
                OngletParametres.INTERFACE -> InterfaceSettings(viewModel, pleineLargeur)
                OngletParametres.PREFERENCES -> PreferencesSection(viewModel, pleineLargeur, onSpeciesClick)
                OngletParametres.IMPORTATION -> ImportExportSettings(
                    viewModel = viewModel,
                    importViewModel = importViewModel,
                    onImportAnimals = onImportAnimals,
                    onAnimalListRefresh = onAnimalListRefresh
                )
                OngletParametres.EXCEL -> {
                    val service = remember(viewModel) { viewModel.serviceCsvAliments() }
                    if (service == null) Text(translate("csvAliments.serviceAbsent"))
                    else ExcelImportExportSection(pleineLargeur, service, loadFoods = viewModel::getAllFoods)
                }
                OngletParametres.RECETTES -> SectionRecettes(viewModel, isExamMode)
                OngletParametres.ADMINISTRATION -> AdministrationSettings(
                    viewModel = viewModel,
                    onAnimalListRefresh = onAnimalListRefresh,
                    onBackupClick = onBackupClick,
                    onLegacyMigrationClick = onLegacyMigrationClick,
                    onBulkBiblioClick = onBulkBiblioClick,
                    modifier = pleineLargeur
                )
                OngletParametres.SYNCHRONISATION -> SectionSynchronisation()
                OngletParametres.DOCUMENTS -> LocalOutilDocuments.current?.Reglages()
            }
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
