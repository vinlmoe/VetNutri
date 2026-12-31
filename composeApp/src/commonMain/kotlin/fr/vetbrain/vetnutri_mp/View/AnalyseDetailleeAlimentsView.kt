package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.LigneValeur
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.ChoixDeBase
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.CouleurSelection

/** Une carte par aliment : densité et parts d'énergie, puis sa composition quand on la déplie. */
@Composable
internal fun AnalyseDetailleeAlimentsView(
    aliments: List<AlimentAnalyseData>,
    selection: String?,
    reference: ReferenceEv,
    equations: EquationSource,
    enMatiereSeche: Boolean,
    onEnMatiereSeche: (Boolean) -> Unit,
    modifier: Modifier
) = Column(
    modifier.padding(AppSizes.paddingMedium),
    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
) {
    var deplie by remember { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                translate(LocalizationKeys.Chart.DETAILED_ANALYSIS_TITLE),
                style = MaterialTheme.typography.h6,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary
            )
            TexteDiscret(translate(LocalizationKeys.Chart.DETAILED_ANALYSIS_HINT))
        }
        ChoixDeBase(enMatiereSeche, Modifier, onEnMatiereSeche)
    }
    Spacer(Modifier.height(AppSizes.paddingSmall))
    if (aliments.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        TexteDiscret(translate(LocalizationKeys.Chart.NO_FOOD_TO_ANALYZE), style = MaterialTheme.typography.body1)
    } else LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        items(aliments) { donnees ->
            val id = donnees.aliment.uuid
            CarteAliment(donnees, id == selection, id == deplie, { deplie = id.takeUnless { it == deplie } }) {
                Composition(donnees, enMatiereSeche, reference, equations)
            }
        }
    }
}

@Composable
private fun CarteAliment(
    donnees: AlimentAnalyseData,
    choisi: Boolean,
    deplie: Boolean,
    onDeplier: () -> Unit,
    composition: @Composable () -> Unit
) = Card(
    modifier = Modifier.fillMaxWidth().clickable(onClick = onDeplier),
    elevation = if (choisi) AppSizes.elevationLarge else AppSizes.elevationMedium,
    backgroundColor = if (choisi) CouleurSelection.copy(alpha = 0.1f) else MaterialTheme.colors.surface
) {
    Column(Modifier.fillMaxWidth().padding(AppSizes.paddingMedium)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val nom = donnees.aliment.nom ?: translate("commun.sansNom")
                Text(
                    "${donnees.numero}. $nom",
                    style = MaterialTheme.typography.h6,
                    fontWeight = FontWeight.Bold,
                    color = VetNutriColors.Primary
                )
                donnees.aliment.brand?.let { TexteDiscret(translate(LocalizationKeys.Chart.BRAND_PREFIX, it)) }
                donnees.aliment.gamme?.let { TexteDiscret(translate(LocalizationKeys.Chart.GAMME_PREFIX, it)) }
            }
            IconButton(onClick = onDeplier) {
                Icon(
                    if (deplie) Icons.Default.ArrowDropUp else Icons.Default.ArrowDropDown,
                    contentDescription = translate(
                        if (deplie) LocalizationKeys.General.REDUCE else "commun.developper"
                    )
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            Mesure(
                LocalizationKeys.Chart.ENERGY_DENSITY_LABEL,
                GraphFormattingUtils.formatEnergyDensity(donnees.densiteEnergetique),
                Modifier.weight(1f),
                VetNutriColors.Primary
            )
            Mesure(
                LocalizationKeys.Chart.PROTEIN_ENERGY_PERCENT,
                GraphFormattingUtils.formatPercentage(donnees.pourcentageProteines),
                Modifier.weight(1f)
            )
            Mesure(
                LocalizationKeys.Chart.FAT_ENERGY_PERCENT,
                GraphFormattingUtils.formatPercentage(donnees.pourcentageLipides),
                Modifier.weight(1f)
            )
        }
        if (deplie) {
            Divider(Modifier.padding(vertical = AppSizes.paddingMedium))
            composition()
        }
    }
}

/** [valeur] sous son libellé, donné par sa [cle]. */
@Composable
private fun Mesure(cle: String, valeur: String, modifier: Modifier, couleur: Color = Color.Unspecified) =
    Column(modifier) {
        Text(translate(cle), style = MaterialTheme.typography.caption, fontWeight = FontWeight.Bold)
        Text(valeur, style = MaterialTheme.typography.body2, color = couleur)
    }

@Composable
private fun Composition(
    donnees: AlimentAnalyseData,
    enMatiereSeche: Boolean,
    reference: ReferenceEv,
    equations: EquationSource
) {
    var calculee by remember(donnees, enMatiereSeche) { mutableStateOf<CompositionDetaillee?>(null) }
    LaunchedEffect(donnees, enMatiereSeche) {
        calculee = compositionDetaillee(donnees, enMatiereSeche, reference, equations)
    }
    val composition = calculee
    if (composition == null) {
        CircularProgressIndicator(Modifier.size(24.dp), color = VetNutriColors.Primary)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        Text(
            translate(LocalizationKeys.Chart.NUTRITIONAL_COMPOSITION_PREFIX, baseAliments(enMatiereSeche)),
            style = MaterialTheme.typography.subtitle1,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        TitreRubrique(LocalizationKeys.FoodEdit.SECTION_MACRONUTRIENTS)
        PRINCIPAUX_DETAILLES.forEach { (nutriment, cle) ->
            composition.nutriments[nutriment]?.let { Teneur(translate(cle), it, "g") }
        }
        Spacer(Modifier.height(AppSizes.paddingSmall))
        TitreRubrique(LocalizationKeys.FoodEdit.SECTION_MINERALS)
        MINERAUX_DETAILLES.forEach { (nutriment, cle) ->
            composition.nutriments[nutriment]?.let { Teneur(translate(cle), it, "g") }
        }
        if (composition.personnels.isNotEmpty()) {
            Spacer(Modifier.height(AppSizes.paddingSmall))
            TitreRubrique(LocalizationKeys.Chart.PERSONALIZED_NUTRIENTS)
            composition.personnels.forEach { Teneur(it.nom, it.valeur, it.unite) }
        }
        Spacer(Modifier.height(AppSizes.paddingSmall))
        TitreRubrique(LocalizationKeys.Chart.RATIOS_SECTION)
        composition.rapports.forEach { (cle, rapport) -> Teneur(translate(cle), rapport, unite = "") }
    }
}

@Composable
private fun TitreRubrique(cle: String) = Text(
    translate(cle),
    style = MaterialTheme.typography.caption,
    fontWeight = FontWeight.Bold,
    color = MaterialTheme.colors.onSurface.copy(alpha = 0.8f)
)

@Composable
private fun Teneur(nom: String, valeur: Double, unite: String) =
    LigneValeur(nom, "${nombreCourt(valeur, 2)} $unite".trimEnd(), VetNutriColors.Primary)
