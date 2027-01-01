package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.Utils.signalerEchec
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchComponent
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchConfig
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchLayout
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.FoodEditViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.lancerEcriture
import kotlinx.coroutines.delay

/**
 * Choix d'un aliment et de sa quantité à ajouter à [ration], ou à une ration nouvelle. [besoinEnergetiqueTotal]
 * (kcal/j) dit où en est la ration ; null : pas de pourcentage.
 */
@Composable
fun AddAlimentView(
    viewModel: AnimalDetailViewModel,
    ration: Ration,
    onNavigateBack: () -> Unit,
    onAddAliment: (AlimentEv, Double) -> Unit,
    besoinEnergetiqueTotal: Double? = null,
    modifier: Modifier = Modifier
) {
    var creation by remember { mutableStateOf<FoodEditViewModel?>(null) }
    val filtresGardes by viewModel.addAlimentFilters.collectAsState()
    var filtres by remember { mutableStateOf(filtresGardes) }
    val aliments by viewModel.availableFoods.collectAsState()
    val reference by viewModel.referenceUtilisee.collectAsState()
    val idChoisi by viewModel.addAlimentSelectedFoodId.collectAsState()
    var choisi by remember { mutableStateOf<AlimentEv?>(null) }
    var enLecture by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    // Le message « Annuler » de la ration recouvrirait la barre d'ajout
    LaunchedEffect(Unit) { viewModel.annulationRation.value?.let(viewModel::oublierAnnulation) }
    LaunchedEffect(filtresGardes) { filtres = filtresGardes }
    LaunchedEffect(confirmation) {
        if (confirmation == null) return@LaunchedEffect
        delay(3_000)
        confirmation = null
    }
    // La liste ne porte pas les valeurs nutritionnelles de l'aliment
    LaunchedEffect(idChoisi, aliments) {
        val id = idChoisi?.takeIf { it.isNotBlank() }
        if (id != null && choisi?.uuid == id) return@LaunchedEffect
        enLecture = id != null
        choisi = try {
            id?.let { viewModel.getAlimentComplet(it) }
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            signalerEchec("multiration.erreur.chargement", e)
            // Choix oublié : toucher de nouveau l'aliment relance la lecture
            viewModel.setAddAlimentSelectedFoodId(null)
            null
        }
        enLecture = false
    }

    val config = remember(choisi, enLecture, reference) {
        FoodSearchConfig(
            layout = FoodSearchLayout.HORIZONTAL,
            onFoodSelected = { viewModel.setAddAlimentSelectedFoodId(it.uuid) },
            isLoading = enLecture,
            selectedFood = choisi,
            referenceEv = reference,
            equations = viewModel.equations,
            onLoadNutrients = viewModel::loadNutrientsForFoods
        )
    }

    creation?.let { nouvel ->
        FoodEditView(
            viewModel = nouvel,
            onNavigateBack = { creation = null },
            onNavigateToSettings = null,
            onFoodSaved = { viewModel.setAddAlimentSelectedFoodId(it.uuid) },
            modifier = Modifier.fillMaxSize()
        )
        return
    }

    fun filtrer(nouveaux: FoodSearchFilters) {
        filtres = nouveaux
        viewModel.setAddAlimentFilters(nouveaux)
    }

    /** Crée dans la consultation une ration qui commence par cet aliment, et la choisit. */
    suspend fun ajouterANouvelleRation(aliment: AlimentEv, quantite: Double) {
        val complet = viewModel.getAlimentComplet(aliment.uuid) ?: return
        val consultation = viewModel.selectedConsultation.value ?: return
        val nom = complet.brand ?: complet.nom ?: translate(LocalizationKeys.Ration.NEW_NAME)
        val nouvelle = Ration(idConsult = consultation.uuid, name = nom)
        nouvelle.alimentMutableList += AlimentRation(
            refAlimUnif = complet.uuid, refRation = nouvelle.uuid, aliment = complet, quantite = quantite, weight = 0.0
        )
        viewModel.addRationToConsultation(nouvelle)
        viewModel.selectRation(nouvelle)
        confirmation = translate("addAliment.rationCreee", nom, nombreCourt(quantite, 1))
    }

    Column(modifier.fillMaxSize()) {
        TopBarSimple(title = ration.name, onNavigateBack = onNavigateBack) {
            IconButtonWithTooltip(
                imageVector = Icons.Default.Add,
                contentDescription = translate("addAliment.createFood"),
                tooltip = translate("addAliment.createFood"),
                onClick = { creation = viewModel.creerAliment() },
                modifier = Modifier.size(AppSizes.iconSizeLarge),
                iconModifier = Modifier.size(AppSizes.iconSizeMedium)
            )
        }
        confirmation?.let { CarteConfirmation(it) }
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            // Espèce de l'animal présélectionnée : dite en clair et retirée d'un geste
            filtres.selectedEspece?.takeIf { it != Espece.CH }?.let { espece ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = translate("addAliment.especeFiltree", espece.translateEnum()),
                        style = MaterialTheme.typography.caption,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    TextButton(onClick = { filtrer(filtres.copy(selectedEspece = null)) }) {
                        Text(translate("addAliment.toutesEspeces"), style = MaterialTheme.typography.caption)
                    }
                }
            }
            FoodSearchComponent(
                foods = aliments,
                filters = filtres,
                onFiltersChange = ::filtrer,
                config = config,
                modifier = Modifier.fillMaxSize()
            )
        }
        choisi?.let { aliment ->
            BarreAjoutAliment(
                aliment = aliment,
                ration = ration,
                reference = reference,
                besoin = besoinEnergetiqueTotal,
                equations = viewModel.equations,
                // L'aliment reste choisi : on peut en ajouter d'autres à la suite
                onAjouter = { quantite ->
                    onAddAliment(aliment, quantite)
                    confirmation = translate(
                        "addAliment.ajoute", nombreCourt(quantite, 1), aliment.nom.orEmpty(), ration.name
                    )
                },
                onNouvelleRation = { quantite -> scope.lancerEcriture { ajouterANouvelleRation(aliment, quantite) } }
            )
        }
    }
}

/** Ce qui vient d'être ajouté, affiché quelques secondes. */
@Composable
private fun CarteConfirmation(message: String) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(AppSizes.paddingMedium),
        backgroundColor = VetNutriColors.Primary.copy(alpha = 0.1f),
        elevation = AppSizes.elevationSmall
    ) {
        Row(
            modifier = Modifier.padding(AppSizes.paddingMedium),
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = translate(LocalizationKeys.General.SUCCESS),
                tint = VetNutriColors.Primary,
                modifier = Modifier.size(20.dp)
            )
            Text(message, style = MaterialTheme.typography.body2, color = VetNutriColors.Primary)
        }
    }
}
