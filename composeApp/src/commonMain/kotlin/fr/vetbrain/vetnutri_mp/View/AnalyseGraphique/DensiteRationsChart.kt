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
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.KoalaPlotExtensions
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/**
 * Densité de chaque ration : énergie pour 100 g de matière sèche ([matiereSeche]), ou masse pour 1000 kcal.
 */
@Composable
internal fun DensiteRationsChart(
    viewModel: AnimalDetailViewModel,
    consultationSeule: Boolean,
    matiereSeche: Boolean
) {
    var selection by remember { mutableStateOf<String?>(null) }
    GraphiqueDesRations(
        viewModel,
        ChoixDesRations(consultationSeule, avecSommes = false),
        messageVide = translate(LocalizationKeys.Graph.NO_RATION_DENSITY),
        calcul = ::calculerEnergieRation
    ) { rations ->
        GraphCard(
            titre = translate(LocalizationKeys.Graph.DENSITY_TITLE),
            sousTitre = translate(
                if (matiereSeche) LocalizationKeys.Graph.DENSITY_SUBTITLE_DM
                else LocalizationKeys.Graph.DENSITY_SUBTITLE_CAL
            )
        ) {
            Histogramme(
                categories = remember(rations) { rations.map { it.ration.numero.toString() } },
                valeurs = remember(rations, matiereSeche) {
                    rations.map { (_, v) -> (if (matiereSeche) v.energiePour100gMS else v.poidsPour1000Kcal).toFloat() }
                },
                titreY = translate(
                    if (matiereSeche) LocalizationKeys.Graph.DENSITY_AXIS_DM
                    else LocalizationKeys.Graph.DENSITY_AXIS_CAL
                ),
                axe = KoalaPlotExtensions::createSmartDensityAxisModel
            ) { rations[it].ration.couleur(selection) }
            Spacer(Modifier.height(AppSizes.paddingMedium))
            LegendeRations(
                rations,
                selection,
                onSelection = { selection = it },
                detail = {
                    translate(LocalizationKeys.Graph.DENSITY_LABEL) +
                        if (matiereSeche) GraphFormattingUtils.formatEnergyDensity(it.energiePour100gMS) + " MS"
                        else GraphFormattingUtils.formatNutrientPer1000Kcal(it.poidsPour1000Kcal)
                }
            ) {
                StatutRation(VetNutriColors.RationActuelle, translate(LocalizationKeys.Graph.LEGEND_CURRENT_RATIONS))
            }
        }
    }
}
