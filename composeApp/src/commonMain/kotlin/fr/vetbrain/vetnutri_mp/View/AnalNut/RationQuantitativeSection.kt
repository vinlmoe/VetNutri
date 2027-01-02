package fr.vetbrain.vetnutri_mp.View.AnalNut

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.CenteredMessage
import fr.vetbrain.vetnutri_mp.Components.LocalEcranTactile
import fr.vetbrain.vetnutri_mp.Data.BaseQuantite
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ValeurNutritionnelle
import fr.vetbrain.vetnutri_mp.Data.aMontrer
import fr.vetbrain.vetnutri_mp.Data.estNutrimentAnalysisRatio
import fr.vetbrain.vetnutri_mp.Data.facteur
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import kotlinx.coroutines.withContext

/** Expression de la composition ; [base] null : apport total. Le libellé du menu suit aussi l'unité. */
private enum class RationNutrientQuantityMode(val labelKey: String, val base: BaseQuantite?) {
    PER_100G_RATION(AnalNut.QUANTITY_MODE_PER_100G_RATION, BaseQuantite.CENT_G_RATION),
    PER_100G_DM(AnalNut.QUANTITY_MODE_PER_100G_DM, BaseQuantite.CENT_G_MATIERE_SECHE),
    PER_MCAL(AnalNut.QUANTITY_MODE_PER_MCAL, BaseQuantite.MILLE_KCAL),
    PER_MJ(AnalNut.QUANTITY_MODE_PER_MJ, BaseQuantite.MILLE_KJ),
    ABSOLUTE(AnalNut.QUANTITY_MODE_ABSOLUTE, null)
}

/** Composition de la ration, sans comparaison aux besoins : pour 100 g, 1000 kcal… au choix. */
@Composable
fun AnalyseQuantitativeRationSection(
    ration: Ration,
    referenceUtilisee: ReferenceEv?,
    equations: EquationSource,
    nutrimentsSelectionnes: List<String>,
    energieTotaleKcal: Double,
    isLargeView: Boolean,
    onVoirApports: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tactile = !isLargeView || LocalEcranTactile.current
    var mode by remember { mutableStateOf(RationNutrientQuantityMode.PER_100G_RATION) }
    var tousLesNutriments by remember { mutableStateOf(false) }
    val valeurs by produceState<Map<String, ValeurNutritionnelle>?>(
        null, ration, referenceUtilisee, equations
    ) {
        value = null
        value = withContext(AppDispatchers.Default) { analyserTout(ration, referenceUtilisee, equations) }
    }
    val categories = remember(valeurs, tousLesNutriments, nutrimentsSelectionnes, mode) {
        val masque = NutrientMain.HUMIDITE.takeIf { mode == RationNutrientQuantityMode.PER_100G_DM }
        parCategorie(valeurs.orEmpty()) {
            it.nutriment != masque && it.aMontrer() &&
                (tousLesNutriments || it.nutriment.label in nutrimentsSelectionnes)
        }
    }
    val facteur = remember(ration, valeurs, mode, energieTotaleKcal) {
        val quantite = ration.getQuantiteTotale()
        val humidite = valeurs?.get(NutrientMain.HUMIDITE.label)?.valeur ?: 0.0
        mode.base?.facteur(quantite, matiereSeche = quantite - humidite, energieKcal = energieTotaleKcal)
    }

    Card(modifier, elevation = AppSizes.elevationMedium, backgroundColor = MaterialTheme.colors.surface) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(AppSizes.paddingSmall),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BadgeVolet(
                    translate(AnalNut.COMPOSITION), CouleurComposition, translate(AnalNut.TOOLTIP_SWITCH_TO_INTAKES),
                    onVoirApports
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)
                ) {
                    ChoixDuMode(mode) { mode = it }
                    BasculeTousLesNutriments(tousLesNutriments, tactile = tactile, couleur = CouleurComposition) {
                        tousLesNutriments = it
                    }
                }
            }
            when {
                valeurs == null -> AnalyseEnCours()
                categories.isEmpty() ->
                    CenteredMessage(translate(AnalNut.NO_VALUE_AVAILABLE), Modifier.fillMaxWidth())
                else -> ListeParCategorie(categories, isLargeView) { nutriments ->
                    item {
                        GrilleDeCartes(nutriments) { valeur, place -> CarteComposition(valeur, mode, facteur, place) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChoixDuMode(mode: RationNutrientQuantityMode, onChoix: (RationNutrientQuantityMode) -> Unit) =
    MenuAOptions(
        options = RationNutrientQuantityMode.entries,
        choisie = mode,
        libelle = { translate(it.labelKey) },
        couleur = CouleurComposition,
        onChoix = onChoix
    ) { ouvrir ->
        TextButton(
            onClick = ouvrir,
            contentPadding = PaddingValues(horizontal = AppSizes.paddingSmall, vertical = 0.dp)
        ) {
            Text(translate(mode.labelKey), style = MaterialTheme.typography.caption, color = CouleurComposition)
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = CouleurComposition)
        }
    }

/** Teneur ramenée à la base du [mode] ; sans [facteur] (quantité ou énergie nulle), l'apport total et son unité. */
@Composable
private fun CarteComposition(
    valeur: ValeurNutritionnelle,
    mode: RationNutrientQuantityMode,
    facteur: Double?,
    modifier: Modifier
) {
    val rapport = facteur.takeUnless { estNutrimentAnalysisRatio(valeur.nutriment) }
    val nombre = TextUtils.formatDecimal(valeur.valeur * (rapport ?: 1.0), 2)
    val unite = valeur.unite.symbole + if (rapport == null) "" else " ${translate(mode.labelKey)}"
    CarteNutriment(
        nom = nomTraduitNutriment(valeur.nutriment),
        valeur = "$nombre ${unite.trim()}",
        modifier = modifier
    )
}
