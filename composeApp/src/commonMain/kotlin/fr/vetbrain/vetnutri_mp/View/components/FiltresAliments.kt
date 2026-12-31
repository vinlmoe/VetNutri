package fr.vetbrain.vetnutri_mp.View.Components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BasicAppTextField
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.MultiSelectDropdownField
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Chart
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.DataB

/** Recherche par nom, marque, gamme ou ingrédient. */
@Composable
internal fun BarreRechercheAliments(
    filtres: FoodSearchFilters,
    onFiltres: (FoodSearchFilters) -> Unit,
    modifier: Modifier = Modifier
) = BasicAppTextField(
    value = filtres.searchQuery,
    onValueChange = { onFiltres(filtres.copy(searchQuery = it)) },
    placeholder = translate(Chart.SEARCH_PLACEHOLDER),
    leadingIcon = Icons.Default.Search,
    trailingIcon = if (filtres.searchQuery.isNotEmpty()) Icons.Default.Clear else null,
    onTrailingIconClick = { onFiltres(filtres.copy(searchQuery = "")) },
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    modifier = modifier.height(40.dp)
)

/** Type, indications, espèce et base, dans une [GrilleFiltres]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FiltresAliments(
    aliments: List<AlimentEv>,
    filtres: FoodSearchFilters,
    onFiltres: (FoodSearchFilters) -> Unit
) = GrilleFiltres {
    FiltreType(filtres, onFiltres)
    FiltreIndications(filtres, onFiltres)
    FiltreEspece(filtres, onFiltres)
    FiltreBase(translate("food_edit.field.database"), aliments, filtres, onFiltres)
}

/** Deux filtres par ligne, un seul sur téléphone pour que les valeurs restent lisibles. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GrilleFiltres(contenu: @Composable FlowRowScope.() -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
        maxItemsInEachRow = if (maxWidth < AppSizes.breakpointCompact) 1 else 2,
        content = contenu
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlowRowScope.FiltreType(filtres: FoodSearchFilters, onFiltres: (FoodSearchFilters) -> Unit) =
    DropdownField(
        label = translate(Chart.FILTER_TYPE_LABEL),
        selectedValue = filtres.selectedFoodType,
        options = FoodKind.entries,
        onValueChange = { onFiltres(filtres.copy(selectedFoodType = it)) },
        valueToString = { it.translateEnum() },
        modifier = Modifier.weight(1f)
    )

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlowRowScope.FiltreEspece(filtres: FoodSearchFilters, onFiltres: (FoodSearchFilters) -> Unit) =
    DropdownField(
        label = translate("animal.species"),
        selectedValue = filtres.selectedEspece,
        options = Espece.connues,
        onValueChange = { onFiltres(filtres.copy(selectedEspece = it)) },
        valueToString = { it.translateEnum() },
        modifier = Modifier.weight(1f)
    )

/** Indications que l'aliment doit porter ou ne doit pas porter. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlowRowScope.FiltreIndications(filtres: FoodSearchFilters, onFiltres: (FoodSearchFilters) -> Unit) =
    MultiSelectDropdownField(
        label = translate("food_edit.field.indications"),
        inclus = filtres.selectedIndications,
        exclus = filtres.excludedIndications,
        options = AlimIndic.entries - AlimIndic.ALL,
        onChoix = { incluses, exclues ->
            onFiltres(filtres.copy(selectedIndications = incluses, excludedIndications = exclues))
        },
        valueToString = { it.translateEnum() },
        modifier = Modifier.weight(1f)
    )

/** Bases dont viennent les [aliments] ; « toutes » en tête. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlowRowScope.FiltreBase(
    libelle: String,
    aliments: List<AlimentEv>,
    filtres: FoodSearchFilters,
    onFiltres: (FoodSearchFilters) -> Unit
) {
    val bases = remember(aliments) {
        listOf("") + aliments.mapNotNull { it.dataB?.trim()?.ifEmpty { null } }.distinct().sorted()
    }
    DropdownField(
        label = libelle,
        selectedValue = filtres.dataB.orEmpty(),
        options = bases,
        onValueChange = { onFiltres(filtres.copy(dataB = it.ifEmpty { null })) },
        valueToString = { if (it.isEmpty()) translate("commun.toutes") else DataB.getDisplayName(it) },
        modifier = Modifier.weight(1f)
    )
}

/** Ouvre [AdvancedSortDialog] ; l'icône est colorée quand un tri ou un filtre avancé est actif. */
@Composable
internal fun BoutonTriAvance(filtres: FoodSearchFilters, onFiltres: (FoodSearchFilters) -> Unit) {
    var ouvert by remember { mutableStateOf(false) }
    val actif = filtres.nutrientFilters.isNotEmpty() || filtres.sortCriteria != null || filtres.includeDeprecated
    IconButtonWithTooltip(
        imageVector = Icons.AutoMirrored.Default.Sort,
        contentDescription = translate(Chart.ADVANCED_SORT_CONTENT_DESC),
        tooltip = translate(Chart.ADVANCED_SORT_TOOLTIP),
        onClick = { ouvert = true },
        tint = couleurSiActif(actif),
        iconModifier = Modifier.size(18.dp)
    )
    if (ouvert) AdvancedSortDialog(filtres, onFiltres, onDismiss = { ouvert = false })
}

@Composable
private fun couleurSiActif(actif: Boolean) =
    if (actif) VetNutriColors.Primary else MaterialTheme.colors.onSurface

/** Recherche, acides aminés, tri avancé et filtres ; [repliable] (téléphone) : les filtres se déplient à la demande. */
@Composable
internal fun CarteFiltresAliments(
    aliments: List<AlimentEv>,
    filtres: FoodSearchFilters,
    onFiltres: (FoodSearchFilters) -> Unit,
    repliable: Boolean
) {
    var deplies by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
        Column(
            modifier = Modifier.padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BarreRechercheAliments(filtres, onFiltres, Modifier.weight(1f))
                IconButtonWithTooltip(
                    imageVector = Icons.Default.BubbleChart,
                    contentDescription = translate("auto.view.components.foodsearchcomponent.filtrer_acides_amines"),
                    tooltip = translate("auto.view.components.foodsearchcomponent.basculer_le_filtre_acides_amines"),
                    onClick = { onFiltres(filtres.copy(aminoOnly = !filtres.aminoOnly)) },
                    tint = couleurSiActif(filtres.aminoOnly),
                    iconModifier = Modifier.size(18.dp)
                )
                BoutonTriAvance(filtres, onFiltres)
            }
            if (!repliable || deplies) FiltresAliments(aliments, filtres, onFiltres)
            ResumeFiltres(filtres, deplies, onDeplier = { deplies = !deplies }.takeIf { repliable })
        }
    }
}

/** Signale les filtres actifs ; avec [onDeplier], la ligne ouvre et ferme les filtres. */
@Composable
private fun ResumeFiltres(filtres: FoodSearchFilters, deplies: Boolean, onDeplier: (() -> Unit)?) {
    val actifs = with(filtres) {
        selectedFoodType != null || selectedFoodGroup != null || selectedEspece != null ||
            selectedIndications.isNotEmpty() || !dataB.isNullOrEmpty() || includeDeprecated
    }
    val libelle =
        translate(
            if (actifs) "auto.view.components.foodsearchcomponent.filtres_actifs"
            else "crossConsultation.filtres"
        )
    if (onDeplier != null) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable(onClick = onDeplier),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(libelle, style = MaterialTheme.typography.body2, color = VetNutriColors.Primary)
            Icon(
                if (deplies) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = VetNutriColors.Primary
            )
        }
    } else if (actifs) {
        Text(libelle, style = MaterialTheme.typography.caption, color = VetNutriColors.Primary)
    }
}
