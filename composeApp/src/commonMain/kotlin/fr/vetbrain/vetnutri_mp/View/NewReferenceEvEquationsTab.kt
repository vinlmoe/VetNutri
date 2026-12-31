package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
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
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonListe
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.NewReference
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.ViewModel.NewReferenceEvViewModel

/**
 * Équations d'énergie du référentiel, enregistrées dès qu'elles sont choisies. Un besoin complémentaire (maladie) n'a
 * que celle de l'énergie qu'il ajoute.
 */
@Composable
internal fun ReferenceEvEquationsTab(
    viewModel: NewReferenceEvViewModel,
    reference: ReferenceEv,
    lectureSeule: Boolean
) {
    val equations by viewModel.availableEquations.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadEquations() }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
    ) {
        OutlinedButton(onClick = viewModel::loadEquations, modifier = Modifier.align(Alignment.End)) {
            Text(translate(NewReference.REFRESH_EQUATIONS))
        }
        if (reference.maladie) {
            val complements = remember(equations, reference.espece) { viewModel.getEnergyComplementsForCurrent() }
            CarteBesoinComplementaire(translate(NewReference.MALADIE_WARNING_DESC), MaterialTheme.typography.h6)
            ChoixEquation(
                titre = translate(NewReference.EQ_ENERCOMP_TITLE),
                actuelle = reference.equationsNut.firstOrNull { it.kind == EquationKind.ENERCOMP },
                equations = complements,
                lectureSeule = lectureSeule,
                onChoix = viewModel::setEnergyComplement
            )
        } else {
            val parNature = remember(equations) { equations.groupBy { it.kind } }
            val densites = parNature[EquationKind.ENERGYDENSITY].orEmpty()
            ChoixEquation(
                titre = translate(NewReference.EQ_METABOLIC_WEIGHT),
                actuelle = reference.equationBW,
                equations = parNature[EquationKind.MW].orEmpty(),
                lectureSeule = lectureSeule,
                onChoix = viewModel::setEquationBWSilently
            )
            ChoixEquation(
                titre = translate(NewReference.EQ_BEE),
                actuelle = reference.equationBEE,
                equations = parNature[EquationKind.ENERGYNEED].orEmpty(),
                lectureSeule = lectureSeule,
                onChoix = viewModel::setEquationBEESilently
            )
            ChoixEquation(
                titre = translate(NewReference.EQ_DECOM),
                actuelle = reference.equationDEcom,
                equations = densites,
                lectureSeule = lectureSeule,
                onChoix = viewModel::setEquationDEcomSilently
            )
            ChoixEquation(
                titre = translate(NewReference.EQ_DERAW),
                actuelle = reference.equationDEraw,
                equations = densites,
                lectureSeule = lectureSeule,
                onChoix = viewModel::setEquationDErawSilently
            )
        }
    }
}

/** Carte où choisir l'équation d'un calcul parmi [equations], ou aucune. */
@Composable
private fun ChoixEquation(
    titre: String,
    actuelle: Equation?,
    equations: List<Equation>,
    lectureSeule: Boolean,
    onChoix: (Equation?) -> Unit
) {
    // Le ViewModel écrit dans le même référentiel sans le réémettre : le choix s'affiche d'ici
    var choisie by remember(actuelle) { mutableStateOf(actuelle) }
    Card(Modifier.fillMaxWidth(), elevation = AppSizes.cardElevationNormal) {
        Column(
            modifier = Modifier.padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            Text(titre, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Bold)
            BoutonListe(
                libelle = choisie?.name ?: translate(NewReference.SELECT_EQUATION),
                options = listOf(null) + equations,
                texte = { it?.name ?: translate(NewReference.EQ_NONE) },
                onChoix = { equation ->
                    if (equation?.uuid != choisie?.uuid) {
                        choisie = equation
                        onChoix(equation)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                modifierMenu = Modifier.fillMaxWidth(0.9f),
                enabled = !lectureSeule
            )
        }
    }
}

/**
 * Équations de nutriments complétés et de besoins, associées ou non au référentiel : celles de son espèce et de toutes
 * les espèces. Chaque association s'enregistre aussitôt.
 */
@Composable
internal fun ReferenceEvComplementaryTab(
    viewModel: NewReferenceEvViewModel,
    reference: ReferenceEv,
    lectureSeule: Boolean
) {
    // Le référentiel est modifié sur place : [revision] annonce ses changements
    val revision by viewModel.forceUpdate.collectAsState()
    val equations by viewModel.availableEquations.collectAsState()
    val complements = remember(reference, revision, equations) { viewModel.getComplementaryEquationsForCurrent() }
    val besoins = remember(reference, revision, equations) { viewModel.getNeedEquationsForCurrent() }
    // Changé dès l'appui, sans attendre l'enregistrement
    var associees by remember(reference, revision) {
        mutableStateOf(reference.equationsNut.mapTo(mutableSetOf()) { it.uuid }.toSet())
    }
    val discret = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)

    if (complements.isEmpty() && besoins.isEmpty()) {
        Text(
            translate(NewReference.COMPLEMENTARY_EQ_NONE, reference.espece.translateEnum()),
            style = MaterialTheme.typography.body2, color = discret,
            modifier = Modifier.padding(AppSizes.paddingMedium)
        )
        return
    }

    val carte: @Composable (Equation) -> Unit = { equation ->
        val associee = equation.uuid in associees
        CarteAssociation(equation, associee, enabled = !lectureSeule) {
            associees = if (associee) associees - equation.uuid else associees + equation.uuid
            viewModel.toggleComplementaryEquation(equation)
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        if (complements.isNotEmpty()) item { TitreEquations(translate(NewReference.COMPLEMENTARY_EQ_TITLE)) }
        items(complements, key = { it.uuid }) { carte(it) }
        if (besoins.isNotEmpty()) item {
            TitreEquations(translate("new_reference.besoins_titre"))
            Text(
                translate(
                    if (reference.maladie) "new_reference.besoins_aide_maladie" else "new_reference.besoins_aide"
                ),
                style = MaterialTheme.typography.body2, color = discret
            )
        }
        items(besoins, key = { it.uuid }) { carte(it) }
    }
}

@Composable
private fun TitreEquations(texte: String) =
    Text(texte, style = MaterialTheme.typography.h6, fontWeight = FontWeight.Bold)

/** Équation, le nutriment et l'espèce qu'elle vise, et le bouton qui l'associe au référentiel ou l'en retire. */
@Composable
private fun CarteAssociation(equation: Equation, associee: Boolean, enabled: Boolean, onBasculer: () -> Unit) {
    val nutriment = equation.nutrient?.let { nomTraduitNutriment(it) } ?: "?"
    val espece = equation.specie?.takeIf { it != Espece.CH }?.translateEnum() ?: translate(NewReference.ALL_SPECIES)
    val maximum = if (equation.kind == EquationKind.NEEDMAX) " · ${Reflevel.MAX.translateEnum()}" else ""
    Card(Modifier.fillMaxWidth(), elevation = AppSizes.cardElevationSmall) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(equation.name, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Medium)
                Text(
                    translate(NewReference.NUTRIENT_SPECIES_FOOTER, nutriment, espece) + maximum,
                    style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
                )
            }
            Button(
                onClick = onBasculer,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    backgroundColor = if (associee) MaterialTheme.colors.primary else MaterialTheme.colors.surface
                )
            ) { Text(translate(if (associee) "commun.retirer" else NewReference.ADD_ASSOCIATION)) }
        }
    }
}
