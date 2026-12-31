package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.EquationViewModel

/** Texte d'une équation qui cite une variable inconnue, et fond de sa carte. */

/** Liste des équations ; [onEditEquation] reçoit l'identifiant de celle à ouvrir. */
@Composable
fun EquationListView(
    viewModel: EquationViewModel,
    onEditEquation: (String) -> Unit,
    onCreateEquation: () -> Unit
) {
    val equations by viewModel.equations.collectAsState()
    val enChargement by viewModel.isLoading.collectAsState()
    val message by viewModel.operationMessage.collectAsState()
    var recherche by remember { mutableStateOf("") }
    var aSupprimer by remember { mutableStateOf<Equation?>(null) }
    val trouvees = lignesTrouvees(equations, recherche) {
        listOf(
            it.name, it.description, it.equationScript, it.kind.toEquationType().translateEnum(),
            it.specie?.translateEnum()
        )
    }

    LaunchedEffect(Unit) { viewModel.loadEquations() }

    EcranCatalogue(
        bouton = {
            BoutonNouvelleFiche(translate("auto.view.equationlistview.ajouter_une_equation"), onCreateEquation)
        },
        message = message,
        onMessageLu = viewModel::clearOperationMessage
    ) {
        ChampRecherche(
            recherche, { recherche = it }, translate("auto.view.equationlistview.rechercher_une_equation")
        )
        Spacer(Modifier.height(AppSizes.paddingMedium))
        CartesCatalogue(
            fiches = trouvees,
            cle = { it.uuid },
            titre = translate("equation.liste", trouvees.size.toString()),
            vide = translate(if (recherche.isBlank()) "equation.liste.aucune" else "equation.liste.aucunFiltre"),
            enChargement = enChargement
        ) { equation ->
            CarteEquation(equation, onEdit = { onEditEquation(equation.uuid) }) {
                ActionsFiche(
                    onModifier = { onEditEquation(equation.uuid) },
                    onDupliquer = { viewModel.duplicateEquation(equation) },
                    onSupprimer = { aSupprimer = equation }
                )
            }
        }
    }

    SuppressionFiche(
        table = "EQUATIONS",
        fiche = aSupprimer,
        cle = { it.uuid },
        message = { translate("equation.liste.confirmerSuppression", it.name) },
        onFermer = { aSupprimer = null },
        onSupprimer = { viewModel.deleteEquationById(it.uuid) }
    )
}

/** Nom, description, expression, type et espèce ; en rouge si une variable est inconnue. [actions] à droite. */
@Composable
private fun CarteEquation(equation: Equation, onEdit: () -> Unit, actions: @Composable () -> Unit) {
    val encre = if (equation.consistent) MaterialTheme.colors.onSurface else VetNutriColors.HorsLimites
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onEdit),
        elevation = AppSizes.cardElevationNormal,
        backgroundColor = if (equation.consistent) MaterialTheme.colors.surface else VetNutriColors.FondHorsLimites
    ) {
        Row(Modifier.padding(AppSizes.paddingMedium), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
                ) {
                    Text(
                        equation.name, color = encre, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.subtitle1
                    )
                    if (!equation.consistent) Icon(
                        AppIcons.Warning,
                        contentDescription = translate("auto.view.equationlistview.equation_non_coherente"),
                        tint = VetNutriColors.HorsLimites,
                        modifier = Modifier.size(AppSizes.iconSizeXSmall)
                    )
                }
                if (equation.description.isNotEmpty()) Text(
                    equation.description, color = encre.copy(alpha = 0.7f), style = MaterialTheme.typography.body2
                )
                Text(
                    translate("equation.expression", equation.equationScript),
                    style = MaterialTheme.typography.caption,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    translate(
                        "equation.typeEspece",
                        equation.kind.toEquationType().translateEnum(), (equation.specie ?: Espece.CH).translateEnum()
                    ),
                    style = MaterialTheme.typography.caption,
                    color = couleurDiscrete()
                )
                if (!equation.consistent) Text(
                    translate("auto.view.equationlistview.cette_equation_contient_des_variables_non_reconn"),
                    style = MaterialTheme.typography.caption,
                    color = VetNutriColors.HorsLimites
                )
            }
            actions()
        }
    }
}
