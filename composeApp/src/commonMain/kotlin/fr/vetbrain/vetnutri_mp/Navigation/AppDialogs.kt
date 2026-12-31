package fr.vetbrain.vetnutri_mp.Navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalListViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel

/**
 * Résultat d'un import d'animaux ou d'aliments, par-dessus n'importe quel écran, jusqu'à ce qu'il soit lu ; puis les
 * nutriments inconnus de ses aliments, à créer ou non.
 */
@Composable
internal fun ResultatsImports(animaux: AnimalListViewModel, aliments: SettingsViewModel) {
    val importAnimaux by animaux.importResult.collectAsState()
    val importAliments by aliments.importResult.collectAsState()
    importAnimaux?.let { resultat ->
        DialogueResultat(translate("dialog.resultImportAnimals.title"), animaux::resetImportResult) {
            Text(
                when (resultat) {
                    is AnimalListViewModel.ImportResult.Success ->
                        translate("dialog.resultImportAnimals.successFormat", resultat.count.toString())
                    is AnimalListViewModel.ImportResult.Error ->
                        translate("dialog.resultImportAnimals.errorFormat", resultat.message)
                }
            )
        }
    }
    importAliments?.let { resultat ->
        DialogueResultat(
            translate("auto.navigation.appdialogs.resultat_de_l_importation_des_aliments"), aliments::resetImportResult
        ) {
            when (resultat) {
                is SettingsViewModel.ImportResult.Success -> DetailImportAliments(resultat)
                is SettingsViewModel.ImportResult.Error ->
                    Text(translate("auto.navigation.appdialogs.erreur_lors_de_l_importation_arg", resultat.message))
            }
        }
    }
    if (importAnimaux == null && importAliments == null) NutrimentsInconnus(aliments)
}

@Composable
private fun NutrimentsInconnus(aliments: SettingsViewModel) {
    val valeurs by aliments.valeursInconnues.collectAsState()
    val nutriments = remember(valeurs) { valeurs.map { it.nutriment }.distinctBy { it.label } }
    if (nutriments.isEmpty()) return
    var choisis by remember(nutriments) { mutableStateOf(nutriments.map { it.label }.toSet()) }
    AppAlertDialog(
        // Un clic à côté ne répond pas à la question
        onDismissRequest = {},
        title = { Text(translate("import.inconnus.titre")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(translate("import.inconnus.texte"))
                for (nutriment in nutriments) LigneACocher(
                    "${nutriment.nameToString()} (${nutriment.unite})",
                    coche = nutriment.label in choisis,
                    onCoche = { choisis = if (it) choisis + nutriment.label else choisis - nutriment.label }
                )
            }
        },
        confirmButton = {
            Button(onClick = { aliments.creerNutrimentsInconnus(choisis) }, enabled = choisis.isNotEmpty()) {
                Text(translate("import.inconnus.creer"))
            }
        },
        dismissButton = {
            TextButton(onClick = { aliments.creerNutrimentsInconnus(emptySet()) }) {
                Text(translate("import.inconnus.refuser"))
            }
        }
    )
}

@Composable
private fun DialogueResultat(titre: String, onLu: () -> Unit, contenu: @Composable () -> Unit) = AlertDialog(
    onDismissRequest = onLu,
    title = { Text(titre) },
    text = contenu,
    confirmButton = { Button(onClick = onLu) { Text(translate("general.ok")) } }
)

/** Aliments ajoutés, puis, s'il y en a, mis à jour et en erreur. */
@Composable
private fun DetailImportAliments(resultat: SettingsViewModel.ImportResult.Success) {
    Column {
        Text(
            translate("auto.navigation.appdialogs.food_import_success_count", resultat.count.toString()),
            style = MaterialTheme.typography.subtitle1
        )
        Spacer(Modifier.height(8.dp))
        Text(
            translate("auto.navigation.appdialogs.details_de_l_importation"),
            style = MaterialTheme.typography.subtitle2
        )
        Text(translate("auto.navigation.appdialogs.arg_nouveaux_aliments", resultat.importedCount.toString()))
        if (resultat.updatedCount > 0)
            Text(translate("auto.navigation.appdialogs.arg_aliments_mis_a_jour", resultat.updatedCount.toString()))
        if (resultat.errorCount > 0) Text(
            translate("auto.navigation.appdialogs.food_import_errors_count", resultat.errorCount.toString()),
            color = MaterialTheme.colors.error
        )
    }
}
