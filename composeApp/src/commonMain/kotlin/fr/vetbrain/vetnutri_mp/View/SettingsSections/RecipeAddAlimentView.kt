package fr.vetbrain.vetnutri_mp.View.SettingsSections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.FloatingActionButton
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Scaffold
import androidx.compose.material.Text
import androidx.compose.material.TopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BasicAppTextField
import fr.vetbrain.vetnutri_mp.Components.CenteredMessage
import fr.vetbrain.vetnutri_mp.Components.RetourSysteme
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Food
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Recipe
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.parsePositiveDecimal
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchComponent
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchConfig
import fr.vetbrain.vetnutri_mp.View.Components.LigneDetail
import fr.vetbrain.vetnutri_mp.View.Components.details
import fr.vetbrain.vetnutri_mp.ViewModel.RecipeEditViewModel

private val NUTRIMENTS_PRINCIPAUX = listOf(
    NutrientMain.PROTEINE, NutrientMain.LIPIDE, NutrientMain.ENA, NutrientMain.CELLULOSE, NutrientMain.CENDRE,
    NutrientMain.HUMIDITE
)

/** Choix d'un aliment et de sa quantité pour une recette : recherche à gauche, aliment choisi à droite. */
@Composable
internal fun RecipeAddAlimentView(
    recipeEditViewModel: RecipeEditViewModel,
    onNavigateBack: () -> Unit,
    onAddAliment: (AlimentEv, Double) -> Unit
) {
    var filtres by remember { mutableStateOf(FoodSearchFilters()) }
    var choisi by remember { mutableStateOf<AlimentEv?>(null) }
    var texteQuantite by remember { mutableStateOf("100") }
    val quantite = parsePositiveDecimal(texteQuantite)
    val aliments by remember(recipeEditViewModel) { recipeEditViewModel.observeAllFoods() }
        .collectAsState(initial = emptyList())

    RetourSysteme(onNavigateBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(translate(Recipe.ADD_FOOD_TITLE)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Default.ArrowBack, translate("commun.retour"))
                    }
                },
                backgroundColor = MaterialTheme.colors.surface,
                elevation = 0.dp
            )
        },
        floatingActionButton = {
            val pret = choisi != null && quantite != null
            FloatingActionButton(
                onClick = {
                    val aliment = choisi
                    if (aliment != null && quantite != null) onAddAliment(aliment, quantite)
                },
                backgroundColor = VetNutriColors.Primary.copy(alpha = if (pret) 1f else 0.5f),
                contentColor = VetNutriColors.OnPrimary
            ) { Icon(Icons.Default.Add, translate(Recipe.ADD_SELECTED), Modifier.size(24.dp)) }
        }
    ) { marges ->
        Row(
            Modifier.fillMaxSize().padding(marges).padding(AppSizes.paddingMedium),
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            FoodSearchComponent(
                foods = aliments,
                filters = filtres,
                onFiltersChange = { filtres = it },
                config = FoodSearchConfig(
                    onFoodSelected = { choisi = it }, isLoading = aliments.isEmpty(), selectedFood = choisi
                ),
                modifier = Modifier.weight(0.6f).fillMaxHeight()
            )
            Card(Modifier.weight(0.4f).fillMaxHeight(), elevation = AppSizes.elevationSmall) {
                choisi?.let { aliment ->
                    AlimentChoisi(aliment) {
                        BasicAppTextField(
                            value = texteQuantite,
                            onValueChange = { texteQuantite = it },
                            placeholder = translate(Recipe.QUANTITY_PLACEHOLDER),
                            isError = quantite == null,
                            errorMessage = if (quantite == null) translate(Recipe.QUANTITY_ERROR) else null
                        )
                    }
                } ?: CenteredMessage(translate(Recipe.SELECT_FOOD_HINT))
            }
        }
    }
}

/** Fiche de l'aliment choisi : ce qui est renseigné, [saisieQuantite], puis ses teneurs principales. */
@Composable
private fun AlimentChoisi(aliment: AlimentEv, saisieQuantite: @Composable () -> Unit) {
    val details = remember(aliment) { aliment.details() }
    val teneurs = NUTRIMENTS_PRINCIPAUX.mapNotNull { nutriment -> aliment.valMap[nutriment]?.let { nutriment to it } }
    LazyColumn(
        Modifier.fillMaxSize().padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        item {
            Text(
                translate(Recipe.FOOD_DETAILS), style = MaterialTheme.typography.h6, color = VetNutriColors.Primary
            )
        }
        item { Divider() }
        item {
            Text(
                aliment.nom ?: translate(Food.NO_NAME), style = MaterialTheme.typography.h6,
                fontWeight = FontWeight.Bold
            )
        }
        items(details) { (libelle, valeur) -> LigneDetail(libelle, valeur) }
        item { Divider() }
        item { TitreDePartie(Recipe.QUANTITY_ADD) }
        item { saisieQuantite() }
        if (aliment.valMap.isNotEmpty()) {
            item { Divider() }
            item { TitreDePartie(Recipe.NUTRITIONAL_COMPOSITION) }
            teneurs.forEach { (nutriment, teneur) ->
                item {
                    LigneDetail(
                        nomTraduitNutriment(nutriment),
                        "${TextUtils.formatDecimal(teneur.value, 1)} ${uniteLisible(nutriment.unite)}"
                    )
                }
            }
        }
    }
}

@Composable
private fun TitreDePartie(cle: String) =
    Text(translate(cle), style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Bold)
