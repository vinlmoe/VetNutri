package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.KoalaPlotExtensions
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/** Part des protéines (abscisse) et des lipides (ordonnée) dans l'énergie de chaque ration. */
@Composable
internal fun RationsEnergieChart(
    viewModel: AnimalDetailViewModel,
    choix: ChoixDesRations
) {
    var selection by remember { mutableStateOf<String?>(null) }
    GraphiqueDesRations(
        viewModel,
        choix,
        messageVide = translate(LocalizationKeys.Graph.NO_RATION),
        calcul = ::calculerEnergieRation
    ) { rations ->
        val places = remember(rations) {
            rations.map { (_, v) -> v.pourcentageProteines.toFloat() to v.pourcentageLipides.toFloat() }
        }
        val droites = droitesEna(
            listOf(
                LocalizationKeys.Graph.LEGEND_ENA_20,
                LocalizationKeys.Graph.LEGEND_ENA_40,
                LocalizationKeys.Graph.LEGEND_ENA_60
            ).map { translate(it) }
        )
        GraphCard(
            titre = translate(LocalizationKeys.Graph.ENERGY_DISTRIBUTION_TITLE),
            sousTitre = translate(LocalizationKeys.Graph.ENERGY_DISTRIBUTION_SUBTITLE)
        ) {
            NuageDeRations(
                rations.map { it.ration },
                places,
                titreX = translate(LocalizationKeys.Graph.PROTEIN_ENERGY),
                titreY = translate(LocalizationKeys.Graph.LIPID_ENERGY),
                cleZoom = rations.size,
                selection = selection,
                avecAires = choix.avecSommes,
                axe = KoalaPlotExtensions::createSmartPercentageAxisModel,
                droites = droites
            )
            Spacer(Modifier.height(AppSizes.paddingMedium))
            LegendeDroites(droites)
            Spacer(Modifier.height(AppSizes.paddingMedium))
            LegendeRations(
                rations,
                selection,
                onSelection = { selection = it },
                detail = {
                    "${translate(LocalizationKeys.Chart.PROTEIN)}${deuxPoints()} " +
                        "${GraphFormattingUtils.formatPercentage(it.pourcentageProteines)} | " +
                        "${translate(LocalizationKeys.Chart.FAT)}${deuxPoints()} " +
                        GraphFormattingUtils.formatPercentage(it.pourcentageLipides)
                },
                couleurNom = RationGraphique::couleurStatut
            ) {
                StatutRation(VetNutriColors.RationActuelle, translate(LocalizationKeys.Graph.LEGEND_CURRENT_RATIONS))
                StatutRation(VetNutriColors.Primary, translate(LocalizationKeys.Ration.PROPOSED))
            }
        }
    }
}
