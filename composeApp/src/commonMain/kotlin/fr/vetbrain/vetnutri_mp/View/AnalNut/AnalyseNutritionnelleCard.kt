package fr.vetbrain.vetnutri_mp.View.AnalNut

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Data.CONSTITUANTS_RATION
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ValeurNutritionnelle
import fr.vetbrain.vetnutri_mp.Data.aMontrer
import fr.vetbrain.vetnutri_mp.Data.analyserValeursNutritionnellesRationSelective
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import kotlinx.coroutines.withContext

/**
 * Apports d'une ration comparés aux besoins, en cartes ou en repères. [nutrimentsSelectionnes] : étiquettes affichées
 * d'abord, tous les nutriments si elle est vide. [onVoirComposition] : passe au volet de la composition ; sans lui, la
 * carte porte un titre et l'expression des besoins. [alertesAttenuees] : l'énergie est loin du besoin, les alertes sur
 * les autres nutriments passent au second plan.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AnalyseNutritionnelleCard(
    ration: Ration,
    besoins: ContexteBesoins,
    onNutrimentClick: (ValeurNutritionnelle) -> Unit,
    modifier: Modifier = Modifier,
    nutrimentsSelectionnes: List<String> = emptyList(),
    equations: EquationSource? = null,
    headerActions: @Composable RowScope.() -> Unit = {},
    onVoirComposition: (() -> Unit)? = null,
    isLargeView: Boolean = false,
    alertesAttenuees: Boolean = false
) {
    var tousLesNutriments by remember { mutableStateOf(false) }
    var enReperes by remember { mutableStateOf(false) }
    val analyse by produceState<AnalyseRation?>(
        null, tousLesNutriments, nutrimentsSelectionnes, ration, besoins.reference, equations
    ) {
        value = null
        value = withContext(AppDispatchers.Default) {
            analyser(
                ration, nutrimentsSelectionnes.takeUnless { tousLesNutriments }.orEmpty(), besoins.reference,
                equations
            )
        }
    }
    val categories = remember(analyse, tousLesNutriments) {
        parCategorie(analyse?.valeurs.orEmpty()) { tousLesNutriments || it.aMontrer() }
    }
    val contexte = remember(besoins, ration) { besoins.pour(ration) }

    Card(modifier = modifier, elevation = AppSizes.elevationSmall) {
        Column(
            modifier = Modifier.fillMaxSize().padding(AppSizes.paddingSmall),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)
        ) {
            val completes = analyse?.completes
            if (completes == null) {
                AnalyseEnCours()
                return@Column
            }
            // Les actions passent à la ligne quand la carte est étroite, plutôt que d'écraser le titre
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.align(Alignment.CenterVertically)) {
                    if (onVoirComposition != null) {
                        BadgeVolet(
                            translate(AnalNut.BADGE_INTAKES), CouleurApports,
                            translate(AnalNut.TOOLTIP_SWITCH_TO_COMPOSITION), onVoirComposition
                        )
                    } else {
                        TitreAnalyse(besoins.expression)
                    }
                }
                FlowRow(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    itemVerticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)
                ) {
                    headerActions()
                    BasculeTousLesNutriments(tousLesNutriments, tactile = !isLargeView) { tousLesNutriments = it }
                    BasculeAffichage(
                        libelle = translate(if (enReperes) AnalNut.BULLET_VIEW else AnalNut.CARDS_VIEW),
                        action = translate(if (enReperes) AnalNut.SHOW_CARDS else AnalNut.SHOW_BULLETS),
                        active = enReperes,
                        onBasculer = { enReperes = !enReperes },
                        tactile = !isLargeView
                    )
                }
            }
            ListeParCategorie(
                categories, isLargeView, enTete = { if (enReperes) item { CamembertsRation(completes) } }
            ) { valeurs ->
                if (enReperes) items(valeurs) { valeur ->
                    LigneRepere(valeur, contexte, alertesAttenuees, ration, equations) {
                        onNutrimentClick(valeur)
                    }
                    Divider(Modifier.fillMaxWidth(), color = MaterialTheme.colors.onSurface.copy(alpha = 0.05f))
                } else item {
                    GrilleDeCartes(valeurs) { valeur, place ->
                        CarteApport(valeur, contexte, alertesAttenuees, place.clickable { onNutrimentClick(valeur) })
                    }
                }
            }
        }
    }
}

/** Apports affichés, et les mêmes [completes] des constituants que la sélection n'a pas, pour les camemberts. */
private data class AnalyseRation(
    val valeurs: Map<String, ValeurNutritionnelle>,
    val completes: Map<String, ValeurNutritionnelle>
)

/** Analyse les nutriments de la [selection] et ceux que l'utilisateur a déclarés ; tous si elle est vide. */
private suspend fun analyser(
    ration: Ration,
    selection: List<String>,
    reference: ReferenceEv?,
    equations: EquationSource?
): AnalyseRation {
    // Sans référentiel, aucune équation ne s'applique
    val applicables = equations.takeIf { reference != null }
    suspend fun analyser(etiquettes: List<String>) =
        analyserValeursNutritionnellesRationSelective(ration, etiquettes, applicables, reference)

    val valeurs = if (selection.isEmpty()) analyserTout(ration, reference, applicables) else {
        val personnels = ration.alimentMutableList.flatMap { it.aliment?.valMap?.entries.orEmpty() }
            .filter { (nutriment, teneur) -> nutriment is CustomNutrient && teneur.value > 0.0 }
            .map { (nutriment, _) -> nutriment.label }
        analyser(selection + personnels)
    }
    val absents = CONSTITUANTS_RATION.map { it.label }.filter { it !in valeurs }
    return AnalyseRation(valeurs, if (absents.isEmpty()) valeurs else valeurs + analyser(absents))
}

@Composable
private fun TitreAnalyse(expression: TypeExpressionBesoin) {
    Column {
        Text(
            text = translate(AnalNut.NUTR_ANALYSIS_TITLE),
            style = MaterialTheme.typography.subtitle1,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        Text(
            text = translate(AnalNut.DISPLAY_MODE, expression.translateEnum()),
            style = MaterialTheme.typography.caption,
            color = VetNutriColors.Primary,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

/** Vrai si l'alerte sur ce nutriment passe au second plan : celle de l'énergie reste toujours au premier. */
private fun ValeurNutritionnelle.enSecondPlan(alertesAttenuees: Boolean): Boolean =
    alertesAttenuees && nutriment != NutrientMain.ENERGIE

@Composable
private fun CarteApport(
    valeur: ValeurNutritionnelle,
    contexte: ContexteBesoins,
    alertesAttenuees: Boolean,
    modifier: Modifier
) {
    val conformite = remember(valeur, contexte) { contexte.conformite(valeur) }
    val attenuee = valeur.enSecondPlan(alertesAttenuees)
    val (nombre, unite) = contexte.affichage(valeur)
    CarteNutriment(
        nom = nomTraduitNutriment(valeur.nutriment),
        valeur = "$nombre $unite",
        modifier = modifier,
        couleurValeur = couleurApport(conformite, attenuee)
    ) {
        conformite?.let { FlecheConformite(it, attenuee, espace = 1.dp) }
        if (!valeur.complete) Icon(
            imageVector = Icons.Filled.Warning,
            contentDescription = translate("analnut.status.incomplete_info"),
            tint = VetNutriColors.Error,
            modifier = Modifier.size(12.dp)
        )
    }
}

/** Apport d'un nutriment et son repère ; sans référentiel, l'apport seul. */
@Composable
private fun LigneRepere(
    valeur: ValeurNutritionnelle,
    contexte: ContexteBesoins,
    alertesAttenuees: Boolean,
    ration: Ration,
    equations: EquationSource?,
    onClick: () -> Unit
) {
    val conformite = remember(valeur, contexte) { contexte.conformite(valeur) }
    val attenuee = valeur.enSecondPlan(alertesAttenuees)
    val (nombre, unite) = contexte.affichage(valeur)
    val avecRepere = contexte.reference != null
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(if (avecRepere) Modifier.width(200.dp) else Modifier) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = nomTraduitNutriment(valeur.nutriment),
                    style = MaterialTheme.typography.caption,
                    color = MaterialTheme.colors.onSurface.copy(alpha = if (avecRepere) 0.8f else 1f),
                    fontWeight = FontWeight.Bold
                )
                conformite?.let { FlecheConformite(it, attenuee, espace = 0.dp) }
            }
            Text(
                text = "$nombre $unite",
                style = MaterialTheme.typography.overline,
                color = couleurApport(conformite, attenuee)
            )
        }
        if (avecRepere) Box(Modifier.weight(1f)) {
            ReferenceBulletGraph(valeur, contexte, ration, equations, onClick)
        }
    }
}
