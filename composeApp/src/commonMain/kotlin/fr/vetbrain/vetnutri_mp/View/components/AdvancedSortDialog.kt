package fr.vetbrain.vetnutri_mp.View.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Button
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BasicAppTextField
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.Interrupteur
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Data.NutrientFilter
import fr.vetbrain.vetnutri_mp.Data.NutrientOperator
import fr.vetbrain.vetnutri_mp.Data.SortCriteria
import fr.vetbrain.vetnutri_mp.Data.SortOrder
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.enNombre

/** Nutriments proposés au filtre ; null : aucun choisi. */
private val NUTRIMENTS_FILTRABLES: List<Nutrient?> = buildList {
    add(null)
    addAll(NutrientMain.entries)
    addAll(NutrientMacro.entries)
    addAll(NutrientMin.entries)
    addAll(NutrientVitam.entries)
    addAll(NutrientLipid.entries)
    addAll(AAEnum.entries)
}

/** Filtres par teneur, tri et aliments obsolètes ; rien ne change avant « Appliquer ». */
@Composable
internal fun AdvancedSortDialog(
    filters: FoodSearchFilters,
    onFiltersChange: (FoodSearchFilters) -> Unit,
    onDismiss: () -> Unit
) {
    var brouillon by remember(filters) { mutableStateOf(filters) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                translate("auto.view.components.foodsearchcomponent.tri_et_filtres_avances"),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
            ) {
                TitreSection(translate("auto.view.components.foodsearchcomponent.filtres_par_nutriments"))
                FiltresParNutriment(brouillon.nutrientFilters) { brouillon = brouillon.copy(nutrientFilters = it) }
                Divider()
                TitreSection(translate("animalList.sortSectionTitle"))
                DropdownField(
                    label = translate("auto.view.components.foodsearchcomponent.critere_de_tri"),
                    selectedValue = brouillon.sortCriteria,
                    options = listOf(null) + SortCriteria.entries,
                    onValueChange = { brouillon = brouillon.copy(sortCriteria = it) },
                    valueToString = { it?.displayName ?: translate("commun.aucun") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                DropdownField(
                    label = translate("auto.view.components.foodsearchcomponent.ordre"),
                    selectedValue = brouillon.sortOrder,
                    options = SortOrder.entries,
                    onValueChange = { brouillon = brouillon.copy(sortOrder = it) },
                    valueToString = { it.displayName },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        translate("auto.view.components.foodsearchcomponent.inclure_les_aliments_obsoletes"),
                        style = MaterialTheme.typography.body2
                    )
                    Interrupteur(
                        actif = brouillon.includeDeprecated,
                        onActif = { brouillon = brouillon.copy(includeDeprecated = it) }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onFiltersChange(brouillon)
                    onDismiss()
                }
            ) { Text(translate("recipe.action.apply")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(translate(General.CANCEL)) } }
    )
}

@Composable
private fun TitreSection(texte: String) =
    Text(texte, style = MaterialTheme.typography.subtitle2, fontWeight = FontWeight.Bold)

@Composable
private fun FiltresParNutriment(filtres: List<NutrientFilter>, onFiltres: (List<NutrientFilter>) -> Unit) =
    LazyColumn(
        modifier = Modifier.heightIn(max = 200.dp),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        itemsIndexed(filtres, key = { rang, _ -> rang }) { rang, filtre ->
            LigneFiltreNutriment(
                filtre = filtre,
                onFiltre = { change ->
                    onFiltres(filtres.mapIndexed { i, ancien -> if (i == rang) change else ancien })
                },
                onRetirer = { onFiltres(filtres.filterIndexed { i, _ -> i != rang }) }
            )
        }
        item {
            Button(onClick = { onFiltres(filtres + NutrientFilter()) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text(translate("auto.view.components.foodsearchcomponent.ajouter_un_filtre"))
            }
        }
    }

@Composable
private fun LigneFiltreNutriment(filtre: NutrientFilter, onFiltre: (NutrientFilter) -> Unit, onRetirer: () -> Unit) {
    var saisie by remember { mutableStateOf(filtre.value?.toString().orEmpty()) }
    // Seulement si la valeur vient d'ailleurs : « 1, » en cours de frappe vaut déjà 1
    LaunchedEffect(filtre.value) {
        if (saisie.enNombre() != filtre.value) saisie = filtre.value?.toString().orEmpty()
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DropdownField(
            label = translate("nutrientComponents.columnNutrient"),
            selectedValue = filtre.nutrient,
            options = NUTRIMENTS_FILTRABLES,
            onValueChange = { onFiltre(filtre.copy(nutrient = it)) },
            valueToString = { it?.translateEnum() ?: translate("commun.selectionner") },
            modifier = Modifier.weight(2f)
        )
        DropdownField(
            label = translate("auto.view.components.foodsearchcomponent.operateur"),
            selectedValue = filtre.operator,
            options = NutrientOperator.entries,
            onValueChange = { onFiltre(filtre.copy(operator = it)) },
            valueToString = { it.displayName },
            modifier = Modifier.weight(1f)
        )
        Box(Modifier.weight(1f)) {
            BasicAppTextField(
                value = saisie,
                onValueChange = {
                    saisie = it
                    onFiltre(filtre.copy(value = it.enNombre()))
                },
                placeholder = translate("nutrientComponents.columnValue"),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().height(40.dp)
            )
        }
        IconButtonWithTooltip(
            onClick = onRetirer,
            imageVector = Icons.Default.Delete,
            contentDescription = translate(General.DELETE),
            tooltip = translate("auto.view.components.foodsearchcomponent.supprimer_le_filtre")
        )
    }
}
