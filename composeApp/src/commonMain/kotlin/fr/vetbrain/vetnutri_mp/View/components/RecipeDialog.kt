package fr.vetbrain.vetnutri_mp.View.Components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Recipe
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.arrondirA
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.Utils.signalerEchecEnregistrement
import fr.vetbrain.vetnutri_mp.ViewModel.RecipeLibrary
import kotlinx.coroutines.launch

/** Recettes enregistrées : en appliquer une à la ration, en créer, en copier ou en supprimer. */
@Composable
fun RecipeDialog(library: RecipeLibrary, onApply: (Ration) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var recettes by remember { mutableStateOf<List<Ration>?>(null) }
    var creation by remember { mutableStateOf(false) }
    var aSupprimer by remember { mutableStateOf<Ration?>(null) }

    /** Modifie la bibliothèque puis relit la liste ; un échec est dit à l'utilisateur. */
    fun modifierLaListe(action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
                recettes = library.loadRecipes()
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                signalerEchecEnregistrement(e)
            }
        }
    }

    LaunchedEffect(Unit) {
        recettes = try {
            library.loadRecipes()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            UserErrors.report(translate("recipe.error.load", e.messageLisible()), e)
            emptyList()
        }
    }

    AppAlertDialog(
        onDismissRequest = onClose,
        title = { Text(translate(Recipe.TITLE)) },
        text = {
            val chargees = recettes
            if (chargees == null) {
                CircularProgressIndicator()
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LigneCreation(onClick = { creation = true })
                    if (chargees.isEmpty()) Text(
                        translate("auto.view.settingssections.recipeeditview.aucune_recette_trouvee"),
                        style = MaterialTheme.typography.body2
                    )
                    LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        items(chargees, key = { it.uuid }) { recette ->
                            CarteRecette(
                                recette = recette,
                                onAppliquer = { onApply(recette) },
                                onCopier = { modifierLaListe { library.cloneRecipe(recette.uuid) } },
                                onSupprimer = { aSupprimer = recette }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(translate(General.CLOSE)) } }
    )

    aSupprimer?.let { recette ->
        ConfirmDialog(
            title = translate(Recipe.CONTENT_DELETE),
            message = translate(
                "auto.view.settingssections.recipeeditview.etes_vous_sur_de_vouloir_supprimer_la_recette_arg",
                recette.name
            ),
            confirmText = translate(General.DELETE),
            isDestructive = true,
            onConfirm = {
                aSupprimer = null
                modifierLaListe { library.deleteRecipe(recette.uuid) }
            },
            onDismiss = { aSupprimer = null }
        )
    }
    if (creation) DialogueNouvelleRecette(
        onCreer = { nom ->
            creation = false
            modifierLaListe { library.createRecipe(nom) }
        },
        onFermer = { creation = false }
    )
}

@Composable
private fun LigneCreation(onClick: () -> Unit) = Row(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
) {
    val libelle = translate("recipe.createNew")
    Icon(
        Icons.Default.Add,
        contentDescription = libelle,
        tint = VetNutriColors.Primary,
        modifier = Modifier.size(24.dp)
    )
    Text(libelle, color = VetNutriColors.Primary, style = MaterialTheme.typography.button)
}

/** Nom, espèce et aliments d'une recette, avec ses actions. */
@Composable
private fun CarteRecette(recette: Ration, onAppliquer: () -> Unit, onCopier: () -> Unit, onSupprimer: () -> Unit) =
    Card(Modifier.fillMaxWidth().padding(4.dp)) {
        Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(recette.name)
            recette.espece?.takeIf { it.isNotBlank() }?.let { espece ->
                Text(Espece.getFromString(espece)?.translateEnum() ?: espece, style = MaterialTheme.typography.caption)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onAppliquer) { Text(translate("recipe.action.apply")) }
                IconButton(onClick = onCopier) {
                    Icon(Icons.Default.ContentCopy, translate(Recipe.CONTENT_CLONE), tint = VetNutriColors.Primary)
                }
                IconButton(onClick = onSupprimer) {
                    Icon(Icons.Default.Delete, translate(Recipe.CONTENT_DELETE), tint = VetNutriColors.Error)
                }
            }
            if (recette.alimentMutableList.isNotEmpty()) {
                Divider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    recette.alimentMutableList.forEach { ligne ->
                        val nom = ligne.aliment?.nom ?: translate("commun.alimentSansNom")
                        Text(
                            translate("recipe.foodLine", nom, arrondirA(ligne.quantite, 1).toString()),
                            style = MaterialTheme.typography.caption
                        )
                    }
                }
            }
        }
    }

@Composable
private fun DialogueNouvelleRecette(onCreer: (String) -> Unit, onFermer: () -> Unit) {
    var nom by remember { mutableStateOf("") }
    DialogueFormulaire(
        titre = translate("recipe.createNew"),
        confirmer = translate(General.CREATE),
        actif = nom.isNotBlank(),
        onFermer = onFermer,
        onConfirmer = { onCreer(nom) }
    ) { ChampLigne(Recipe.NAME_LABEL, nom) { nom = it } }
}
