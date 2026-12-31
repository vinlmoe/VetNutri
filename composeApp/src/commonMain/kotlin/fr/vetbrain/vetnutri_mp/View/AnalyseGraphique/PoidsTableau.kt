package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.AppDatePicker
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.NumberTextField
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.aujourdhui
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Utils.normalizeDecimalInput
import fr.vetbrain.vetnutri_mp.Utils.parsePositiveDecimal
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

/** Pesées de l'animal né le [naissance], ajout d'une pesée, et réglage du cône qui part de l'une d'elles. */
@Composable
internal fun PoidsTableau(
    pesees: List<PeseeAnimal>,
    naissance: LocalDate?,
    viewModel: AnimalDetailViewModel,
    cone: ReglageCone,
    onCone: (ReglageCone) -> Unit
) {
    var objectif by remember { mutableStateOf("") }
    Card(modifier = Modifier.fillMaxWidth(), elevation = AppSizes.elevationMedium) {
        Column(Modifier.padding(AppSizes.paddingMedium)) {
            BarreDesPesees(cone, onCone, objectif, { objectif = it }, onAjouter = viewModel::startAddingWeight)
            Spacer(Modifier.height(AppSizes.paddingSmall))
            if (viewModel.isAddingWeight) {
                SaisiePesee(onAjouter = viewModel::addWeight, onAnnuler = viewModel::stopAddingWeight)
                Spacer(Modifier.height(AppSizes.paddingMedium))
            }
            if (pesees.isEmpty() || naissance == null) {
                TexteDiscret(
                    translate(LocalizationKeys.Graph.NO_WEIGHT_RECORDED),
                    style = MaterialTheme.typography.body2
                )
                return@Column
            }
            EnTetePesees()
            Spacer(Modifier.height(AppSizes.paddingSmall))
            pesees.forEachIndexed { rang, pesee ->
                if (rang > 0) Divider(
                    modifier = Modifier.padding(vertical = AppSizes.paddingSmall / 2),
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.1f)
                )
                LignePesee(
                    pesee,
                    age = texteAge(naissance.daysUntil(pesee.date)),
                    onCone = {
                        onCone(cone.copy(depart = DepartDuCone(pesee.date, pesee.poids, objectif.enNombre())))
                    },
                    onSupprimer = viewModel::deleteWeight
                )
            }
        }
    }
}

/** Titre, vitesses et objectif du cône, ajout d'une pesée ; passent à la ligne sur un écran étroit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BarreDesPesees(
    cone: ReglageCone,
    onCone: (ReglageCone) -> Unit,
    objectif: String,
    onObjectif: (String) -> Unit,
    onAjouter: () -> Unit
) = FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium),
    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
) {
    Text(
        translate(LocalizationKeys.Graph.HISTORY_TITLE),
        modifier = Modifier.align(Alignment.CenterVertically).weight(1f),
        style = MaterialTheme.typography.subtitle1,
        fontWeight = FontWeight.Bold,
        color = VetNutriColors.Primary
    )
    ChampVitesse(LocalizationKeys.Graph.MIN_LOSS_LABEL, cone.min) { onCone(cone.copy(min = it)) }
    ChampVitesse(LocalizationKeys.Graph.MAX_LOSS_LABEL, cone.max) { onCone(cone.copy(max = it)) }
    PetitChamp(LocalizationKeys.Graph.TARGET_WEIGHT_LABEL, objectif, 100.dp, onObjectif)
    if (cone.depart != null) Button(
        onClick = { onCone(cone.copy(depart = null)) },
        colors = ButtonDefaults.buttonColors(backgroundColor = Color(0xFFE57373)),
        modifier = Modifier.padding(end = AppSizes.paddingSmall)
    ) { Text(translate(LocalizationKeys.Graph.CLEAR_CONE), color = Color.White) }
    Button(
        onClick = onAjouter,
        colors = ButtonDefaults.buttonColors(backgroundColor = VetNutriColors.Secondary)
    ) {
        Icon(Icons.Default.Add, contentDescription = null, tint = Color.White)
        Spacer(Modifier.width(AppSizes.paddingSmall))
        Text(translate(LocalizationKeys.Graph.ADD_WEIGHT_ACTION))
    }
}

/** Variation du poids en % par semaine. Le texte n'est écrit qu'à l'ouverture, pour ne pas changer sous la frappe. */
@Composable
private fun ChampVitesse(libelle: String, valeur: Double, onValeur: (Double) -> Unit) {
    var texte by remember { mutableStateOf(GraphFormattingUtils.formatDecimal(valeur, 1)) }
    PetitChamp(libelle, texte, 110.dp) {
        texte = it
        it.enNombre()?.let(onValeur)
    }
}

@Composable
private fun PetitChamp(libelle: String, texte: String, largeur: Dp, onTexte: (String) -> Unit) = ChampTexte(
    value = texte,
    onValueChange = onTexte,
    label = { Text(translate(libelle), fontSize = 10.sp) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    modifier = Modifier.width(largeur).height(55.dp),
    textStyle = MaterialTheme.typography.body2
)

/** Date et poids d'une pesée faite hors consultation. */
@Composable
private fun SaisiePesee(onAjouter: (LocalDate, Double) -> Unit, onAnnuler: () -> Unit) {
    var date by remember { mutableStateOf(aujourdhui()) }
    var texte by remember { mutableStateOf("") }
    val poids = parsePositiveDecimal(texte)
    CarteSousGraphique(translate(LocalizationKeys.Graph.ADD_WEIGHT_TITLE)) {
        AppDatePicker(
            selectedDate = date,
            onDateSelected = { date = it },
            label = translate(LocalizationKeys.General.MEASURE_DATE),
            modifier = Modifier.fillMaxWidth()
        )
        NumberTextField(
            value = texte,
            onValueChange = { texte = normalizeDecimalInput(it) },
            label = translate(LocalizationKeys.Graph.WEIGHT_KG_LABEL),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(AppSizes.paddingSmall))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BoutonTexte(translate(LocalizationKeys.General.CANCEL), onClick = onAnnuler)
            BoutonPrincipal(translate(LocalizationKeys.General.ADD), enabled = poids != null) {
                poids?.let { onAjouter(date, it) }
                // Un second clic avant la fermeture ajouterait la pesée deux fois
                texte = ""
            }
        }
    }
}

@Composable
private fun EnTetePesees() = Row(Modifier.fillMaxWidth()) {
    listOf(
        LocalizationKeys.Graph.HEADER_DATE to 1f,
        LocalizationKeys.Graph.HEADER_AGE to 1f,
        LocalizationKeys.Graph.HEADER_WEIGHT to 1f,
        LocalizationKeys.Graph.HEADER_SOURCE to 1f,
        LocalizationKeys.Graph.HEADER_ACTIONS to 0.5f
    ).forEach { (cle, poids) ->
        Text(
            translate(cle),
            modifier = Modifier.weight(poids),
            style = MaterialTheme.typography.caption,
            fontWeight = FontWeight.Bold
        )
    }
}

/** D'où vient la pesée : une consultation ou une saisie à part. */
internal fun PeseeAnimal.source(): String = translate(
    if (enConsultation) LocalizationKeys.Graph.SOURCE_CONSULTATION else LocalizationKeys.Graph.SOURCE_OTHER
)

@Composable
private fun LignePesee(pesee: PeseeAnimal, age: String, onCone: () -> Unit, onSupprimer: (String) -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Cellule(pesee.date.enTexte())
        Cellule(age)
        Cellule(GraphFormattingUtils.formatWeight(pesee.poids))
        Cellule(pesee.source(), if (pesee.enConsultation) VetNutriColors.Primary else VetNutriColors.Secondary)
        Row(
            modifier = Modifier.weight(0.5f),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val cone = translate(LocalizationKeys.Graph.TOOLTIP_LOSS_CONE)
            IconButtonWithTooltip(
                Icons.AutoMirrored.Filled.TrendingDown,
                contentDescription = cone,
                tooltip = cone,
                onClick = onCone,
                tint = VetNutriColors.Secondary,
                iconModifier = Modifier.size(20.dp)
            )
            if (pesee.uuid != null) BoutonSupprimer(pesee) { onSupprimer(pesee.uuid) }
        }
    }

@Composable
private fun RowScope.Cellule(texte: String, couleur: Color = Color.Unspecified) =
    Text(texte, modifier = Modifier.weight(1f), style = MaterialTheme.typography.caption, color = couleur)

/** Suppression de la [pesee], après confirmation. */
@Composable
private fun BoutonSupprimer(pesee: PeseeAnimal, onSupprimer: () -> Unit) {
    var aConfirmer by remember(pesee.uuid) { mutableStateOf(false) }
    val supprimer = translate(LocalizationKeys.Graph.TOOLTIP_DELETE_WEIGHT)
    if (aConfirmer) ConfirmDialog(
        title = supprimer,
        message = translate(
            "graph.deleteWeightConfirm", pesee.date.enTexte(), GraphFormattingUtils.formatWeight(pesee.poids)
        ),
        confirmText = translate(LocalizationKeys.General.DELETE),
        onConfirm = {
            aConfirmer = false
            onSupprimer()
        },
        onDismiss = { aConfirmer = false },
        isDestructive = true
    )
    IconButtonWithTooltip(
        Icons.Default.Delete,
        contentDescription = supprimer,
        tooltip = supprimer,
        onClick = { aConfirmer = true },
        tint = VetNutriColors.Error,
        iconModifier = Modifier.size(20.dp)
    )
}
