package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.FloatingActionButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Scaffold
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Components.TopBar
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Food
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchComponent
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchConfig
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchLayout
import fr.vetbrain.vetnutri_mp.ViewModel.FoodListViewModel

/** Action « Voir la fiche » d'une ligne de la liste en lecture seule (clé de traduction). */
private const val ACTION_VOIR_ALIMENT = "web.aliment.voir"

/**
 * Liste des aliments, filtrée selon les filtres gardés par [viewModel]. En [lectureSeule] (version web) : ni création
 * ni suppression ; l'action de la ligne ouvre la fiche ([onEditFood]) et la barre du haut n'a pas de bouton Paramètres.
 */
@Composable
fun FoodListView(
    viewModel: FoodListViewModel,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onEditFood: (String) -> Unit = {},
    onCreateFood: () -> Unit = {},
    modifier: Modifier = Modifier,
    lectureSeule: Boolean = false
) {
    val aliments by viewModel.allFoods.collectAsState()
    val filtres by viewModel.filters.collectAsState()
    // Compte associé : pas de suppression d'une fiche partagée ou de groupe
    val gardeSuppression = rememberGardeSuppressionCatalogue()

    val configuration = remember {
        FoodSearchConfig(
            layout = FoodSearchLayout.HORIZONTAL,
            availableActions = if (lectureSeule) listOf(ACTION_VOIR_ALIMENT) else listOf(General.EDIT, General.DELETE),
            onFoodOpened = { aliment -> onEditFood(aliment.uuid) },
            onFoodAction = { aliment, action ->
                when (action) {
                    General.EDIT, ACTION_VOIR_ALIMENT -> onEditFood(aliment.uuid)
                    General.DELETE -> gardeSuppression("FOOD", aliment.uuid) { viewModel.deleteFood(aliment) }
                }
            },
            onLoadNutrients = viewModel::loadNutrientsForFoods
        )
    }

    LaunchedEffect(Unit) { viewModel.loadFoods() }

    Scaffold(
        modifier = modifier,
        topBar = {
            val titre = translate(Food.LIST_TITLE)
            if (lectureSeule) {
                TopBarSimple(title = titre, onNavigateBack = onNavigateBack)
            } else {
                TopBar(title = titre, onBackClick = onNavigateBack, onSettingsClick = onOpenSettings)
            }
        },
        floatingActionButton = {
            if (!lectureSeule) FloatingActionButton(onClick = onCreateFood, backgroundColor = VetNutriColors.Primary) {
                Text(
                    "+",
                    style = MaterialTheme.typography.h5.copy(fontSize = AppSizes.fontSizeH5),
                    color = MaterialTheme.colors.onPrimary
                )
            }
        }
    ) { marges ->
        FoodSearchComponent(
            foods = aliments,
            filters = filtres,
            onFiltersChange = viewModel::setFilters,
            config = configuration,
            modifier = Modifier.fillMaxSize().padding(marges).padding(AppSizes.paddingMedium)
        )
    }
}
