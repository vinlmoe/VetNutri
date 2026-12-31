package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.ExpressionEvaluator
import fr.vetbrain.vetnutri_mp.Utils.VariablesEquation
import fr.vetbrain.vetnutri_mp.Utils.enNombre

/** Résultat d'un essai : la [valeur], ou l'[erreur] qui l'a empêchée. */
private class Essai(val valeur: Double? = null, val erreur: String? = null)

/** Calcule [script] avec les [saisies], variable par variable. */
private fun essayer(script: String, saisies: Map<String, String>): Essai {
    val valeurs = saisies.mapValues { (variable, saisie) ->
        saisie.enNombre() ?: return Essai(erreur = translate("equation.edition.valeurInvalide", variable, saisie))
    }
    val valeur = ExpressionEvaluator.evaluer(script, valeurs)
    return Essai(valeur, if (valeur == null) translate("equation.edition.erreurEvaluation") else null)
}

/** Essai de l'équation avec des valeurs plausibles, modifiables, pour chacune de ses variables. */
@Composable
internal fun OngletEssai(equation: Equation) {
    val script = equation.equationScript
    val variables = remember(script) { ExpressionEvaluator.extraireVariables(script) }
    val inconnues = remember(variables) { variables.filterNot(VariablesEquation::estConnue) }
    var saisies by remember(variables) {
        mutableStateOf(variables.associateWith { (VariablesEquation.valeursEssai[it] ?: 10.0).toString() })
    }
    var essai by remember { mutableStateOf<Essai?>(null) }

    Column(Modifier.fillMaxSize().padding(AppSizes.paddingMedium)) {
        Text(
            translate("auto.view.equationeditview.test_de_l_equation"),
            style = MaterialTheme.typography.h6,
            modifier = Modifier.padding(bottom = AppSizes.paddingMedium)
        )
        when {
            script.isBlank() -> CarteImpossible(
                titre = translate("auto.view.equationeditview.aucune_expression_a_tester"),
                translate("auto.view.equationeditview.veuillez_d_abord_saisir_une_expression_dans_l_on")
            )
            inconnues.isNotEmpty() -> CarteImpossible(
                titre = translate("auto.view.equationeditview.test_impossible"),
                translate("equation.edition.variablesInconnues", inconnues.joinToString()),
                translate("auto.view.equationeditview.veuillez_corriger_l_expression_ou_definir_ces_va")
            )
            else -> {
                Text(
                    translate("equation.expression", script),
                    style = MaterialTheme.typography.body1,
                    modifier = Modifier.padding(bottom = AppSizes.paddingMedium)
                )
                if (variables.isEmpty()) Text(
                    translate("auto.view.equationeditview.cette_expression_ne_contient_aucune_variable"),
                    style = MaterialTheme.typography.body2
                ) else {
                    Text(
                        translate("auto.view.equationeditview.variables_detectees"),
                        style = MaterialTheme.typography.subtitle1,
                        modifier = Modifier.padding(bottom = AppSizes.paddingSmall)
                    )
                    LazyColumn(Modifier.weight(1f)) {
                        items(variables, key = { it }) { variable ->
                            ValeurVariable(variable, saisies[variable].orEmpty()) { saisies += variable to it }
                        }
                    }
                }
                BoutonPrincipal(
                    translate("auto.view.equationeditview.tester_l_expression"),
                    modifier = Modifier.fillMaxWidth().padding(vertical = AppSizes.paddingMedium)
                ) { essai = essayer(script, saisies) }
                essai?.valeur?.let {
                    CarteEssai(
                        "auto.view.equationeditview.resultat", it.toString(), MaterialTheme.typography.h6,
                        fond = VetNutriColors.FondConforme, encre = VetNutriColors.Conforme
                    )
                }
                essai?.erreur?.let {
                    CarteEssai(
                        "auto.view.equationeditview.erreur", it, MaterialTheme.typography.body2,
                        fond = VetNutriColors.FondHorsLimites, encre = VetNutriColors.HorsLimites
                    )
                }
            }
        }
    }
}

@Composable
private fun ValeurVariable(variable: String, saisie: String, onSaisie: (String) -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 2.dp), elevation = AppSizes.cardElevationSmall) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(variable, style = MaterialTheme.typography.body1, modifier = Modifier.weight(1f))
            ChampTexte(
                value = saisie,
                onValueChange = onSaisie,
                label = { Text(translate("nutrientComponents.columnValue")) },
                modifier = Modifier.width(120.dp),
                singleLine = true
            )
        }
    }
}

/** Carte orange disant pourquoi l'équation ne s'essaie pas, puis quoi faire. */
@Composable
private fun CarteImpossible(titre: String, vararg explications: String) {
    Card(
        Modifier.fillMaxWidth(), backgroundColor = VetNutriColors.FondAvertissement,
        contentColor = VetNutriColors.Attention, elevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(titre, style = MaterialTheme.typography.body1)
            explications.forEach { Text(it, style = MaterialTheme.typography.body2) }
        }
    }
}

/** Résultat ou erreur d'un essai, sous le titre de clé [cleTitre]. */
@Composable
private fun CarteEssai(cleTitre: String, texte: String, style: TextStyle, fond: Color, encre: Color) {
    Card(Modifier.fillMaxWidth(), backgroundColor = fond, contentColor = encre, elevation = 4.dp) {
        Column(Modifier.padding(AppSizes.paddingMedium)) {
            Text(translate(cleTitre), style = MaterialTheme.typography.subtitle1)
            Text(texte, style = style)
        }
    }
}
