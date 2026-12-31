package fr.vetbrain.vetnutri_mp.View.SettingsSections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BasicAppTextField
import fr.vetbrain.vetnutri_mp.Components.CenteredMessage
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.RetourSysteme
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Recipe
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.ViewModel.RecipeEditViewModel

/** Aliments cités dans la liste des recettes ; les autres sont seulement comptés. */
private const val ALIMENTS_CITES = 3

private const val TEXTES = "auto.view.settingssections.recipeeditview"

/** Recettes : la liste, puis la recette ouverte et, en pleine page, le choix d'un aliment à lui ajouter. */
@Composable
fun RecipeEditView(viewModel: RecipeEditViewModel, modifier: Modifier = Modifier) {
    var choixAliment by remember { mutableStateOf(false) }

    if (choixAliment) RecipeAddAlimentView(viewModel, onNavigateBack = { choixAliment = false }) { aliment, quantite ->
        viewModel.addAliment(aliment, quantite)
        choixAliment = false
    } else RecettesEtEdition(viewModel, modifier) { choixAliment = true }

    viewModel.showDeleteConfirmation.value?.let { recette ->
        ConfirmDialog(
            title = translate("commun.confirmerSuppression"),
            message = translate("$TEXTES.etes_vous_sur_de_vouloir_supprimer_la_recette_arg", recette.name),
            onConfirm = {
                viewModel.deleteRecipe(recette)
                viewModel.hideDeleteConfirmation()
            },
            onDismiss = viewModel::hideDeleteConfirmation,
            confirmText = translate(General.DELETE),
            isDestructive = true
        )
    }
    if (viewModel.showSaveConfirmation.value) ConfirmDialog(
        title = translate("$TEXTES.confirmer_la_sauvegarde"),
        message = translate("$TEXTES.voulez_vous_sauvegarder_cette_recette"),
        onConfirm = {
            if (!viewModel.isLoading.value) {
                viewModel.saveRecipe()
                viewModel.hideSaveConfirmation()
            }
        },
        onDismiss = viewModel::hideSaveConfirmation,
        confirmText = translate(General.SAVE)
    )
}

/** Liste des recettes ou recette ouverte, sous le message de la dernière action. */
@Composable
private fun RecettesEtEdition(viewModel: RecipeEditViewModel, modifier: Modifier, onAjouterAliment: () -> Unit) {
    val edition = viewModel.isEditMode.value
    val occupe = viewModel.isLoading.value
    Scaffold(
        floatingActionButton = {
            if (edition) BoutonFlottant(
                Icons.Default.Check, translate(General.SAVE), pret = viewModel.canSaveRecipe() && !occupe
            ) { if (!viewModel.isLoading.value) viewModel.showSaveConfirmation() }
            else BoutonFlottant(Icons.Default.Add, translate(Recipe.NEW_RECIPE)) {
                if (!viewModel.isLoading.value) viewModel.startCreatingRecipe()
            }
        }
    ) { marges ->
        Column(
            modifier.fillMaxSize().padding(marges), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            if (edition) {
                RetourSysteme(viewModel::cancelEditing)
                TopAppBar(
                    title = {
                        Text(
                            viewModel.editingRecipe.value?.name ?: translate(Recipe.NEW_RECIPE),
                            style = MaterialTheme.typography.h6
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = viewModel::cancelEditing) {
                            Icon(Icons.AutoMirrored.Default.ArrowBack, translate("commun.retour"))
                        }
                    },
                    backgroundColor = VetNutriColors.Surface,
                    elevation = AppSizes.elevationSmall
                )
            }
            viewModel.message.value?.let { CarteMessage(it, viewModel.messageErreur, viewModel::clearMessage) }
            if (edition) RecetteOuverte(viewModel, onAjouterAliment, Modifier.weight(1f))
            else ListeRecettes(viewModel, Modifier.weight(1f))
        }
    }
}

@Composable
private fun BoutonFlottant(icone: ImageVector, description: String, pret: Boolean = true, onClick: () -> Unit) =
    FloatingActionButton(
        onClick = onClick,
        backgroundColor = if (pret) VetNutriColors.Primary else Color.Gray,
        modifier = Modifier.size(56.dp)
    ) { Icon(icone, description, tint = Color.White) }

/** Nom et aliments de la recette ouverte. */
@Composable
private fun RecetteOuverte(viewModel: RecipeEditViewModel, onAjouterAliment: () -> Unit, modifier: Modifier) {
    val aliments = viewModel.selectedIngredients
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicAppTextField(
                value = viewModel.newRecipeName.value,
                onValueChange = viewModel::updateRecipeName,
                placeholder = translate(Recipe.NAME_LABEL),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(AppSizes.paddingMedium))
            IconButton(onClick = onAjouterAliment, enabled = !viewModel.isLoading.value) {
                Icon(Icons.Default.Add, translate(Recipe.ADD_ALIMENT_ACTION), tint = VetNutriColors.Primary)
            }
        }
        Divider()
        if (aliments.isEmpty()) CenteredMessage(translate(Recipe.EMPTY_INGREDIENTS_HINT))
        else LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            items(aliments, key = { it.uuid }) { aliment ->
                LigneAliment(
                    aliment,
                    onQuantite = { viewModel.updateAlimentQuantity(aliment, it) },
                    onRetirer = { viewModel.removeAlimentFromRecipe(aliment) }
                )
            }
        }
    }
}

/** Aliment de la recette et sa quantité ; le texte tapé reste tel quel tant que le champ a le focus. */
@Composable
private fun LigneAliment(aliment: AlimentRation, onQuantite: (String) -> Unit, onRetirer: () -> Unit) {
    var texte by remember(aliment.uuid) { mutableStateOf(aliment.quantite.toString()) }
    var active by remember { mutableStateOf(false) }
    LaunchedEffect(aliment.quantite, active) { if (!active) texte = aliment.quantite.toString() }

    Card(Modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
        Row(
            Modifier.fillMaxWidth().padding(AppSizes.paddingMedium), verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = AppSizes.paddingMedium)) {
                Text(
                    aliment.aliment?.nom ?: translate("commun.alimentInconnu"),
                    style = MaterialTheme.typography.subtitle2,
                    fontWeight = FontWeight.Medium
                )
                aliment.aliment?.brand?.let { Precision(it) }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    translate("$TEXTES.quantite_g"),
                    style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                    modifier = Modifier.width(70.dp)
                )
                BasicAppTextField(
                    value = texte,
                    onValueChange = {
                        texte = it.replace(',', '.')
                        onQuantite(texte)
                    },
                    placeholder = "100",
                    modifier = Modifier.width(80.dp).onFocusChanged { active = it.isFocused }
                )
                IconButton(onClick = onRetirer, modifier = Modifier.size(32.dp)) {
                    Icon(
                        Icons.Default.Delete, translate(General.DELETE), Modifier.size(16.dp),
                        MaterialTheme.colors.error
                    )
                }
            }
        }
    }
}

/** Recherche et liste des recettes. */
@Composable
private fun ListeRecettes(viewModel: RecipeEditViewModel, modifier: Modifier) {
    val recettes by remember(viewModel) { derivedStateOf { viewModel.getFilteredRecipes().toList() } }
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
        BasicAppTextField(
            value = viewModel.searchQuery.value,
            onValueChange = viewModel::updateSearchQuery,
            placeholder = translate("$TEXTES.rechercher_une_recette"),
            leadingIcon = Icons.Default.Search,
            modifier = Modifier.fillMaxWidth()
        )
        if (viewModel.isLoading.value) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = VetNutriColors.Primary)
        }
        else if (recettes.isEmpty()) CenteredMessage(translate("$TEXTES.aucune_recette_trouvee"))
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            items(recettes, key = { it.uuid }) { CarteRecette(it, viewModel) }
        }
    }
}

/** Nom, actions (modifier, dupliquer, supprimer, comme dans les autres listes) et premiers aliments d'une recette. */
@Composable
private fun CarteRecette(recette: Ration, viewModel: RecipeEditViewModel) {
    val aliments = recette.alimentMutableList
    Card(Modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
        Column(Modifier.fillMaxWidth().padding(AppSizes.paddingMedium)) {
            Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(recette.name, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Medium)
                Row {
                    BoutonIcone(Icons.Default.Edit, "general.edit") { viewModel.startEditingRecipe(recette) }
                    BoutonIcone(Icons.Default.ContentCopy, "ration.duplicateAction") {
                        viewModel.duplicateRecipe(recette)
                    }
                    BoutonIcone(Icons.Default.Delete, General.DELETE, VetNutriColors.Error) {
                        viewModel.showDeleteConfirmation(recette)
                    }
                }
            }
            Precision(translate("recette.nbAliments", aliments.size.toString()))
            if (aliments.isNotEmpty()) Precision(
                aliments.take(ALIMENTS_CITES).joinToString {
                    val nom = it.aliment?.nom ?: translate("analnut.ingredientInconnu")
                    "$nom (${TextUtils.formatQuantite(it.quantite)} g)"
                }
            )
            val autres = aliments.size - ALIMENTS_CITES
            if (autres > 0) Precision(translate("recette.etAutres", autres.toString()))
        }
    }
}

@Composable
private fun BoutonIcone(
    icone: ImageVector,
    cle: String,
    couleur: Color = VetNutriColors.Primary,
    onClick: () -> Unit
) = IconButton(onClick = onClick) { Icon(icone, translate(cle), tint = couleur) }

@Composable
private fun Precision(texte: String) = Text(texte, style = MaterialTheme.typography.caption, color = Color.Gray)

/** Résultat de la dernière action, jusqu'à ce qu'on le ferme. */
@Composable
private fun CarteMessage(message: String, erreur: Boolean, onFermer: () -> Unit) {
    val couleur = if (erreur) MaterialTheme.colors.error else VetNutriColors.Primary
    Card(
        Modifier.fillMaxWidth(), backgroundColor = couleur.copy(alpha = 0.1f), elevation = AppSizes.elevationSmall
    ) {
        Row(
            Modifier.fillMaxWidth().padding(AppSizes.paddingMedium), verticalAlignment = Alignment.CenterVertically
        ) {
            Text(message, Modifier.weight(1f), couleur, style = MaterialTheme.typography.body2)
            IconButton(onClick = onFermer) {
                Icon(Icons.Default.Close, translate("general.close"), tint = Color.Gray)
            }
        }
    }
}
