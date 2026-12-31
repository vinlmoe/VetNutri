package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import fr.vetbrain.vetnutri_mp.Components.MenuListe
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/** Apport de chaque ration en un nutriment (histogramme), ou en deux (nuage de points). */
@Composable
internal fun NutrimentsRationsChart(
    viewModel: AnimalDetailViewModel,
    choix: ChoixDesRations
) {
    var selection by remember { mutableStateOf<String?>(null) }
    var nutrimentX by remember { mutableStateOf<NutrimentRation?>(NutrimentRation.PROTEINE) }
    var nutrimentY by remember { mutableStateOf<NutrimentRation?>(null) }
    GraphiqueDesRations(
        viewModel,
        choix,
        messageVide = translate(LocalizationKeys.Graph.NO_RATION),
        calcul = ::calculerNutrimentsRation
    ) { rations ->
        GraphCard(
            titre = translate(LocalizationKeys.Graph.NUTRIMENTS_ANALYSIS_TITLE),
            sousTitre = translate(LocalizationKeys.Graph.NUTRIMENTS_ANALYSIS_SUBTITLE)
        ) {
            val enY = nutrimentY
            Text(
                if (enY == null) "${translate(LocalizationKeys.Graph.DISTRIBUTION_OF)} ${nomNutriment(nutrimentX)}"
                else "${nomNutriment(nutrimentX)} ${translate("graph.vsSeparator")} ${nomNutriment(enY)}",
                style = MaterialTheme.typography.h6,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary
            )
            Spacer(Modifier.height(AppSizes.paddingMedium))
            TraceNutriments(rations, nutrimentX, enY, selection, choix.avecSommes)
        }
        Spacer(Modifier.height(AppSizes.paddingMedium))
        Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
            ChoixNutriment(LocalizationKeys.Graph.AXIS_X_LABEL, nutrimentX, { nutrimentX = it }, Modifier.weight(1f))
            ChoixNutriment(LocalizationKeys.Graph.AXIS_Y_LABEL, nutrimentY, { nutrimentY = it }, Modifier.weight(1f))
        }
        Spacer(Modifier.height(AppSizes.paddingMedium))
        LegendeRations(
            rations,
            selection,
            onSelection = { selection = it },
            detail = { apports ->
                listOf(NutrimentRation.PROTEINE, NutrimentRation.LIPIDE).joinToString(" | ") {
                    val apport = GraphFormattingUtils.formatDecimal(apports.getValue(it), 1)
                    "${translate(it.cle)}${deuxPoints()} $apport g"
                }
            }
        )
    }
}

private fun nomNutriment(nutriment: NutrimentRation?): String =
    translate(nutriment?.cle ?: "commun.aucun")

private fun nomAvecUnite(nutriment: NutrimentRation): String =
    "${translate(nutriment.cle)} (${uniteLisible(nutriment.nutriment.unite)})"

@Composable
private fun TraceNutriments(
    rations: List<RationCalculee<Map<NutrimentRation, Double>>>,
    nutrimentX: NutrimentRation?,
    nutrimentY: NutrimentRation?,
    selection: String?,
    avecAires: Boolean
) {
    @Composable
    fun Message(cle: String) = TexteDiscret(translate(cle), style = MaterialTheme.typography.body1)

    if (nutrimentX == null) {
        Message(LocalizationKeys.Graph.SELECT_NUTRIMENTS_X_HINT)
        return
    }
    val abscisses = remember(rations, nutrimentX) { rations.map { it.valeurs.getValue(nutrimentX).toFloat() } }
    if (nutrimentY == null) {
        if (abscisses.all { it == 0f }) Message(LocalizationKeys.Graph.INSUFFICIENT_DATA_HISTOGRAM)
        else HistogrammeNutriment(rations.map { it.ration }, abscisses, nomAvecUnite(nutrimentX), selection)
        return
    }
    val places = remember(rations, abscisses, nutrimentY) {
        abscisses.zip(rations.map { it.valeurs.getValue(nutrimentY).toFloat() })
    }
    if (places.all { (x, y) -> x == 0f && y == 0f }) Message(LocalizationKeys.Graph.INSUFFICIENT_DATA_SCATTER)
    else NuageDeRations(
        rations.map { it.ration },
        places,
        titreX = nomAvecUnite(nutrimentX),
        titreY = nomAvecUnite(nutrimentY),
        cleZoom = nutrimentX to nutrimentY,
        selection = selection,
        avecAires = avecAires
    )
}

/** Barres surmontées de la valeur, du numéro et du nom de chaque ration. */
@Composable
private fun HistogrammeNutriment(
    rations: List<RationGraphique>,
    valeurs: List<Float>,
    titreY: String,
    selection: String?
) {
    val categories = remember(rations) { rations.map { it.numero.toString() } }
    Histogramme(
        categories,
        valeurs,
        titreY,
        // Une graduation peut encore désigner une ration de la liste précédente
        libelle = { rations.getOrNull(categories.indexOf(it))?.etiquette.orEmpty() },
        etiquette = { rang ->
            val valeur = GraphFormattingUtils.formatDecimal(valeurs[rang].toDouble(), 1)
            EtiquetteRation(rations[rang], rations[rang].couleur(selection), valeur)
        }
    ) { rations[it].couleur(selection) }
}

@Composable
private fun ChoixNutriment(
    libelle: String,
    choisi: NutrimentRation?,
    onChoix: (NutrimentRation?) -> Unit,
    modifier: Modifier
) = ChoixDAxe(translate(libelle), nomNutriment(choisi), modifier) { ouvert, onFermer ->
    MenuListe(ouvert, onFermer) {
        (listOf(null) + NutrimentRation.entries).forEach { nutriment ->
            DropdownMenuItem(
                onClick = {
                    onChoix(nutriment)
                    onFermer()
                }
            ) {
                Text(
                    if (nutriment == null) nomNutriment(null) else nomAvecUnite(nutriment),
                    style = MaterialTheme.typography.body2
                )
            }
        }
    }
}
