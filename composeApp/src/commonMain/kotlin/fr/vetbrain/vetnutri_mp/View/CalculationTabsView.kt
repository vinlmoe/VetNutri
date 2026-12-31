package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Tab
import androidx.compose.material.Text
import androidx.compose.material.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AdaptiveTabRow
import fr.vetbrain.vetnutri_mp.Components.RetourSysteme
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Reference
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.BiblioRefViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ConseilsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EquationViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ReferenceEvViewModel

/** Onglets de l'écran, dans l'ordre affiché. */
private val ONGLETS = listOf(
    Reference.TAB_EQUATIONS, "calculationTabs.biblioRefTab", "calculationTabs.calculationSystemsTab",
    "calculationTabs.customAdviceTab"
)

/** Rang de l'onglet des référentiels, où ramènent leurs éditeurs. */
internal const val ONGLET_REFERENTIELS = 2

/** Rang de l'onglet des conseils, fermé pendant un examen. */
internal const val ONGLET_CONSEILS = 3

/** Équation ou référence bibliographique ouverte par-dessus les listes ; [id] null : une nouvelle. */
private class FicheOuverte(val estEquation: Boolean, val id: String?)

/**
 * Équations, références bibliographiques, référentiels et conseils, un onglet chacun. Les équations et les références
 * s'éditent ici ; les référentiels et les conseils ont leur propre écran.
 */
@Composable
fun CalculationTabsView(
    equationViewModel: EquationViewModel,
    biblioRefViewModel: BiblioRefViewModel,
    referenceEvViewModel: ReferenceEvViewModel,
    conseilsViewModel: ConseilsViewModel,
    onNavigateBack: () -> Unit,
    onEditReferenceEv: (String) -> Unit,
    onCreateReferenceEv: () -> Unit,
    onBulkEditReferences: (List<String>) -> Unit,
    onEditConseil: (String) -> Unit,
    onCreateConseil: () -> Unit,
    selectedTab: Int,
    onTabChanged: (Int) -> Unit,
    isExamMode: Boolean
) {
    var ficheOuverte by remember { mutableStateOf<FicheOuverte?>(null) }
    val fiche = ficheOuverte
    if (fiche != null) {
        val fermer = { ficheOuverte = null }
        if (fiche.estEquation) EquationEditView(equationViewModel, fiche.id, fermer)
        else BiblioRefEditView(biblioRefViewModel, fiche.id, fermer)
        return
    }

    RetourSysteme(onNavigateBack)
    Column(Modifier.fillMaxSize()) {
        // Barre claire, comme Paramètres et les listes
        TopAppBar(
            title = { Text(translate("calculationTabs.title")) },
            navigationIcon = {
                IconButton(onClick = onNavigateBack) {
                    Icon(AppIcons.ArrowBack, contentDescription = translate("commun.retour"))
                }
            },
            backgroundColor = MaterialTheme.colors.surface,
            contentColor = MaterialTheme.colors.onSurface,
            elevation = 0.dp
        )
        AdaptiveTabRow(selectedTab, ONGLETS.size, contentColor = VetNutriColors.Primary) {
            ONGLETS.forEachIndexed { index, cle ->
                val ferme = isExamMode && index == ONGLET_CONSEILS
                Tab(
                    selected = selectedTab == index,
                    onClick = { if (!ferme) onTabChanged(index) },
                    modifier = Modifier.alpha(if (ferme) 0.5f else 1f),
                    text = { Text(translate(cle)) }
                )
            }
        }
        when (selectedTab) {
            0 -> EquationListView(
                viewModel = equationViewModel,
                onEditEquation = { ficheOuverte = FicheOuverte(estEquation = true, id = it) },
                onCreateEquation = { ficheOuverte = FicheOuverte(estEquation = true, id = null) }
            )
            1 -> BiblioRefListView(
                viewModel = biblioRefViewModel,
                onEditBiblioRef = { ficheOuverte = FicheOuverte(estEquation = false, id = it) },
                onCreateBiblioRef = { ficheOuverte = FicheOuverte(estEquation = false, id = null) }
            )
            ONGLET_REFERENTIELS -> NutrientRequirementView(
                viewModel = referenceEvViewModel,
                onEditReference = onEditReferenceEv,
                onCreateReference = onCreateReferenceEv,
                onBulkEdit = onBulkEditReferences
            )
            ONGLET_CONSEILS -> if (isExamMode) Box(
                Modifier.fillMaxSize().padding(AppSizes.paddingMedium), contentAlignment = Alignment.Center
            ) { Text(translate("calculationTabs.customAdviceUnavailableExamMode")) }
            else ConseilsPersonnalisesView(
                viewModel = conseilsViewModel,
                onEditConseil = onEditConseil,
                onCreateConseil = onCreateConseil
            )
        }
    }
}
