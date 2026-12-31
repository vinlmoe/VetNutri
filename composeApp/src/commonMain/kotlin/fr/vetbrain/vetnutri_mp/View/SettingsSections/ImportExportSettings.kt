package fr.vetbrain.vetnutri_mp.View.SettingsSections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.JournalImport
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Settings
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Repository.ExportImportRepository.ExportSelectionOptions
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.View.DialogueOptionsImport
import fr.vetbrain.vetnutri_mp.View.FenetreSelectionAliments
import fr.vetbrain.vetnutri_mp.View.SelectionAnimauxExport
import fr.vetbrain.vetnutri_mp.View.SelectionChargee
import fr.vetbrain.vetnutri_mp.View.SelectionConseilsExport
import fr.vetbrain.vetnutri_mp.View.SelectionEquationsExport
import fr.vetbrain.vetnutri_mp.View.SelectionRecettesExport
import fr.vetbrain.vetnutri_mp.View.SelectionReferencesExport
import fr.vetbrain.vetnutri_mp.View.echec
import fr.vetbrain.vetnutri_mp.View.reussite
import fr.vetbrain.vetnutri_mp.ViewModel.ImportViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel.ImportResult
import kotlinx.coroutines.launch

private const val TAG = "ImportExportSettings"

/** Éléments à exporter, choisis par nature ; aucun choix : toute la base. */
private class SelectionExport(viewModel: SettingsViewModel) {
    val animaux = SelectionChargee("exportApi.erreurAnimaux", viewModel::getAllAnimals)
    val aliments = SelectionChargee("exportApi.erreurAliments", viewModel::getAllFoods)
    val recettes = SelectionChargee("exportApi.erreurRecettes", viewModel::getAllRecipes)
    val equations = SelectionChargee("exportApi.erreurEquations", viewModel::getAllEquations)
    val referentiels = SelectionChargee("exportApi.erreurReferentiels", viewModel::getAllReferences)
    val conseils = SelectionChargee("exportApi.erreurConseils", viewModel::getActiveAdvices)

    fun options() = ExportSelectionOptions(
        animalIds = animaux.choisis,
        foodIds = aliments.choisis,
        recipeIds = recettes.choisis,
        referenceIds = referentiels.choisis,
        equationIds = equations.choisis,
        conseilIds = conseils.choisis
    )
}

/** Paramètres > Import/Export : fichier de l'application, aliments, animaux et référentiels. */
@Composable
fun ImportExportSettings(
    viewModel: SettingsViewModel,
    importViewModel: ImportViewModel,
    onImportAnimals: () -> Unit,
    onAnimalListRefresh: () -> Unit
) {
    val selection = remember(viewModel) { SelectionExport(viewModel) }
    var optionsAliments by remember { mutableStateOf(false) }
    val messageReferentiels by importViewModel.nutritionalRequirementImportResultMessage.collectAsState()

    Column(Modifier.fillMaxSize()) {
        CarteNombreConseils(viewModel)
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ChoixExport(selection)
            messageReferentiels?.let { CarteMessage(it, onFermer = importViewModel::resetImportResult) }
            BoutonLarge(translate(Settings.EXPORT_API)) { viewModel.exporterVersFichier(selection.options()) }
            BoutonLarge(translate(Settings.IMPORT_API), viewModel::importApiFromFileUI)
            BoutonLarge(translate("auto.view.settingsview.importer_des_aliments")) { optionsAliments = true }
            BoutonLarge(translate(Settings.IMPORT_ANIMALS), onImportAnimals)
            BoutonLarge(
                translate("auto.view.settingsview.importer_des_references_nutritionnelles_vbnr_jso"),
                importViewModel::importNutritionalRequirementsFromFileUI
            )
        }
    }

    SuiviImport(viewModel, onAnimalListRefresh)
    if (optionsAliments) DialogueOptionsImport(
        titre = translate("auto.view.settingsview.options_d_import_des_aliments"),
        fusionner = viewModel.importMergeNutrients,
        plusRecentsSeulement = viewModel.importOnlyIfNewer,
        onFermer = { optionsAliments = false }
    ) { fusionner, plusRecentsSeulement ->
        viewModel.importMergeNutrients = fusionner
        viewModel.importOnlyIfNewer = plusRecentsSeulement
        viewModel.importFoodsFromFileUI()
    }
}

@Composable
private fun BoutonLarge(texte: String, onClick: () -> Unit) =
    BoutonPrincipal(texte, Modifier.fillMaxWidth(), onClick = onClick)

@Composable
private fun CarteNombreConseils(viewModel: SettingsViewModel) {
    // Relu à la fin d'un import, qui peut ajouter des conseils
    val dernierImport by viewModel.importResult.collectAsState()
    val nombre by produceState(0, viewModel, dernierImport) {
        lireOuNull(TAG, "Nombre de conseils illisible") { viewModel.getAdviceCount() }?.let { value = it }
    }
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), backgroundColor = VetNutriColors.Primary.copy(alpha = 0.1f)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.Info,
                contentDescription = translate("database.stat.conseils"),
                tint = VetNutriColors.Primary
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "${translate(Settings.CONSEILS_COUNT)}$nombre",
                style = MaterialTheme.typography.body2,
                color = VetNutriColors.Primary,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/** Résumé de la sélection d'export et, dépliés à la demande, les boutons qui la composent. */
@Composable
private fun ChoixExport(selection: SelectionExport) {
    var deplie by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(
                translate("auto.view.settingsview.export_api"),
                style = MaterialTheme.typography.subtitle1,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(6.dp))
            Text(
                with(selection) {
                    translate(
                        "exportApi.resumeSelection",
                        animaux.nombre,
                        aliments.nombre,
                        recettes.nombre,
                        equations.nombre,
                        referentiels.nombre,
                        conseils.nombre
                    )
                },
                style = MaterialTheme.typography.body2,
                color = Color.Gray
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { deplie = !deplie }) {
                Text(translate(if (deplie) "exportApi.masquerSelection" else "exportApi.afficherSelection"))
            }
        }
    }
    if (!deplie) return

    with(selection) {
        BoutonChoisir("${translate(Settings.SELECT_ANIMALS)} (${animaux.nombre})", animaux)
        BoutonChoisir("${translate(Settings.SELECT_FOODS)} (${aliments.nombre})", aliments)
        BoutonChoisir(translate("auto.view.settingsview.selectionner_recettes_arg", recettes.nombre), recettes)
        BoutonChoisir(translate("auto.view.settingsview.selectionner_equations_arg", equations.nombre), equations)
        BoutonChoisir(
            translate("auto.view.settingsview.selectionner_references_arg", referentiels.nombre),
            referentiels
        )
        BoutonChoisir(translate("auto.view.settingsview.selectionner_conseils_arg", conseils.nombre), conseils)

        SelectionAnimauxExport(animaux)
        FenetreSelectionAliments(aliments, action = translate("selection.valider"))
        SelectionRecettesExport(recettes)
        SelectionEquationsExport(equations)
        SelectionReferencesExport(referentiels)
        SelectionConseilsExport(conseils)
    }
}

private val SelectionChargee<*>.nombre: String get() = choisis.size.toString()

@Composable
private fun BoutonChoisir(texte: String, selection: SelectionChargee<*>) {
    val scope = rememberCoroutineScope()
    OutlinedButton(onClick = { scope.launch { selection.ouvrir() } }) { Text(texte) }
}

/** Avancement ou résultat du dernier import de référentiels. */
@Composable
private fun CarteMessage(message: String, onFermer: () -> Unit) {
    val (fond, couleur) = when {
        message.reussite -> VetNutriColors.Primary to VetNutriColors.Primary
        message.echec -> VetNutriColors.Error to VetNutriColors.Error
        else -> VetNutriColors.Secondary to Color.DarkGray
    }
    Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), backgroundColor = fond.copy(alpha = 0.1f)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(message, style = MaterialTheme.typography.body2, color = couleur, modifier = Modifier.weight(1f))
            IconButtonWithTooltip(
                onClick = onFermer,
                imageVector = Icons.Default.Close,
                contentDescription = translate("general.close"),
                tooltip = translate("general.close"),
                tint = Color.Gray
            )
        }
    }
}

/** Fenêtres d'un import de fichier : avancement, puis bilan. */
@Composable
private fun SuiviImport(viewModel: SettingsViewModel, onAnimalListRefresh: () -> Unit) {
    val enCours by viewModel.isApiImporting.collectAsState()
    val avancement by viewModel.apiImportProgress.collectAsState()
    val journal by viewModel.apiImportLogs.collectAsState()
    val resultat by viewModel.importResult.collectAsState()

    if (enCours) AlertDialog(
        onDismissRequest = {},
        title = { Text(translate(Settings.IMPORT_RUNNING)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(progress = avancement.toFloat())
                JournalImport(journal)
            }
        },
        confirmButton = {}
    )
    resultat?.let { bilan ->
        AlertDialog(
            onDismissRequest = viewModel::resetImportResult,
            title = { Text(translate("auto.view.settingsview.resultat_de_l_import_api")) },
            text = { BilanImport(bilan, journal) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.resetImportResult()
                        onAnimalListRefresh()
                    }
                ) { Text(translate("general.ok")) }
            }
        )
    }
}

@Composable
private fun BilanImport(bilan: ImportResult, journal: List<String>) = when (bilan) {
    is ImportResult.Success -> Column {
        Text(translate("commun.nbTotal", "${bilan.count}"))
        Text(translate("commun.nbImportes", "${bilan.importedCount}"))
        if (bilan.updatedCount > 0) Text(translate("commun.nbMisesAJour", "${bilan.updatedCount}"))
        if (bilan.errorCount > 0) {
            Text(translate("commun.nbErreurs", "${bilan.errorCount}"), color = MaterialTheme.colors.error)
        }
        if (bilan.conseils > 0) Text(translate("commun.nbConseils", "${bilan.conseils}"))
    }
    is ImportResult.Error -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(translate("commun.erreurDetail", bilan.message), color = MaterialTheme.colors.error)
        JournalImport(journal, erreursSeulement = true)
    }
}
