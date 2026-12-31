package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/** Largeur utile à partir de laquelle rations, aliments et apports passent d'une colonne à une grille. */
internal val LARGEUR_GRILLE_RATIONS = 600.dp

/** Rations de la consultation choisie : besoins, aliments de chaque ration et analyse de ses apports. */
@Composable
fun RationsView(
    viewModel: AnimalDetailViewModel,
    showSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    isExamMode: Boolean = false
) {
    val navigation = remember { NavigationRations() }
    val etat = etatRations(viewModel, isExamMode)
    val scope = rememberCoroutineScope()
    val ajout = navigation.fenetre as? FenetreRations.AjoutAliment
    if (ajout != null) {
        AjoutAlimentALaRation(
            ajout.ration, etat, navigation, viewModel, scope, showSnackbar, modifier
        )
        return
    }

    // La grille prend la place que l'en-tête laisse dans la fenêtre, sans descendre sous une hauteur lisible :
    // la page défile alors, par exemple sous le panneau d'un troupeau
    var hauteurEnTete by remember { mutableStateOf(0) }
    val densite = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val placeRestante = maxHeight - with(densite) { hauteurEnTete.toDp() }
        val enGrille = maxWidth - AppSizes.paddingMedium * 2 >= LARGEUR_GRILLE_RATIONS
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.onSizeChanged { hauteurEnTete = it.height }) {
                EnTeteRations(etat, navigation, viewModel, showSnackbar)
                etat.ration?.let { ration ->
                    NouvellesVersionsRation(
                        aliments = ration.alimentMutableList,
                        modifiable = !etat.rationFigee && !isExamMode,
                        onMettreAJour = viewModel::remplacerAlimentsParNouvelleVersion,
                        modifier = Modifier.padding(horizontal = AppSizes.paddingMedium)
                    )
                }
            }
            // Écran étroit : l'en-tête affiche déjà rations, aliments et apports en une colonne
            if (enGrille && etat.consultation != null) Row(
                modifier = Modifier.height(maxOf(placeRestante, AppSizes.hauteurMinGrilleRations))
                    .padding(horizontal = AppSizes.paddingMedium, vertical = AppSizes.paddingSmall).fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
            ) {
                val espacement = Arrangement.spacedBy(AppSizes.paddingMedium)
                // La liste des aliments s'allonge plus que celle des rations
                Column(Modifier.weight(0.5f), verticalArrangement = espacement) {
                    CarteRations(
                        etat, navigation, viewModel, showSnackbar, compact = false,
                        modifier = Modifier.weight(0.4f).fillMaxWidth()
                    )
                    AlimentsDeLaRation(
                        etat, navigation, viewModel, showSnackbar, compact = false,
                        modifier = Modifier.weight(0.6f).fillMaxWidth()
                    )
                }
                Column(Modifier.weight(0.5f), verticalArrangement = espacement) {
                    AnalyseDeLaRation(etat, navigation, viewModel, compact = false)
                }
            }
        }
    }
    navigation.fenetre?.let { FenetreOuverte(it, etat, navigation, viewModel, scope, showSnackbar) }
}
