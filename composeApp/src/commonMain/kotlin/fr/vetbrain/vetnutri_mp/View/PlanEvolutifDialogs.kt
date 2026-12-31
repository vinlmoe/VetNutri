package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.ChampActivite
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Data.BilanEtape
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.LigneSynthese
import fr.vetbrain.vetnutri_mp.Data.PlanEvolutif
import fr.vetbrain.vetnutri_mp.Data.PositionReference
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationAnalysisCalculations
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.valeurDeVariable
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Evolutive
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.Utils.normalizeDecimalInput
import fr.vetbrain.vetnutri_mp.View.AnalNut.couleur

private val LARGEUR_NOM = 200.dp
private val LARGEUR_CELLULE = 110.dp

/** Valeur à modifier dans un champ ; vide si elle manque. */
private fun formatSaisie(valeur: Double?): String = valeur?.let { nombreCourt(it, 2) }.orEmpty()

/**
 * Création ([etape] null) ou édition d'une étape de plan évolutif : nom libre facultatif, poids (vide = poids réel de
 * la consultation) et variables requises par les équations d'énergie (vide = valeur de la consultation). Le nom
 * affiché de l'étape en découle.
 */
@Composable
internal fun EtapeEditDialog(
    titre: String,
    consultation: ConsultationEv,
    etape: Ration?,
    variablesRequises: List<VariableKind>,
    onDismiss: () -> Unit,
    onSave: (poids: Double?, variables: List<SupplementalvariableP>, libelle: String?) -> Unit
) {
    var libelle by remember(etape?.uuid) { mutableStateOf(etape?.nomLibre.orEmpty()) }
    var texteDuPoids by remember(etape?.uuid) { mutableStateOf(formatSaisie(etape?.poids)) }
    var textes by remember(etape?.uuid, variablesRequises) {
        mutableStateOf(variablesRequises.associateWith { formatSaisie(etape?.suppVarp.valeur(it)) })
    }
    var activite by remember(etape?.uuid) { mutableStateOf(etape?.suppVarp.valeur(VariableKind.Activity)) }

    val poids = texteDuPoids.enNombre()?.takeIf { it > 0.0 }
    // Les variables que les équations ne demandent plus sont conservées
    val variables = etape?.suppVarp.orEmpty().filter { it.variable != null && it.variable !in variablesRequises } +
        variablesRequises.mapNotNull { kind ->
            val valeur = if (kind == VariableKind.Activity) activite else textes[kind]?.enNombre()
            valeur?.let { SupplementalvariableP(kind, it) }
        }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titre) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                Text(
                    text = PlanEvolutif.nomAutomatique(poids, variables, libelle),
                    style = MaterialTheme.typography.subtitle2,
                    color = VetNutriColors.Primary
                )
                ChampTexte(
                    value = libelle,
                    onValueChange = { libelle = it },
                    label = { Text(translate(Evolutive.STEP_LABEL)) },
                    placeholder = { Text(translate(Evolutive.STEP_LABEL_HINT)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val poidsReel = consultation.weight?.let { "${formatSaisie(it)} kg" } ?: "—"
                ChampDecimal(
                    texteDuPoids, translate(Evolutive.STEP_WEIGHT), translate(Evolutive.STEP_WEIGHT_HINT, poidsReel)
                ) { texteDuPoids = it }
                if (variablesRequises.isEmpty()) Text(
                    text = translate(Evolutive.NO_STEP_VARIABLES),
                    style = MaterialTheme.typography.caption,
                    color = Color.Gray
                ) else Text(translate(Evolutive.STEP_VARIABLES), style = MaterialTheme.typography.subtitle2)
                variablesRequises.forEach { kind ->
                    val deLaConsultation = consultation.suppVarp.valeur(kind)
                    if (kind == VariableKind.Activity) ChampActivite(
                        libelle = nomVariable(kind),
                        valeur = activite,
                        onChange = { activite = it },
                        modifier = Modifier.fillMaxWidth(),
                        vide = translate(
                            Evolutive.STEP_VARIABLE_HINT, deLaConsultation?.let { valeurDeVariable(kind, it) } ?: "—"
                        )
                    ) else ChampDecimal(
                        textes[kind].orEmpty(), "${nomVariable(kind)} (${kind.label})",
                        translate(Evolutive.STEP_VARIABLE_HINT, formatSaisie(deLaConsultation).ifBlank { "—" })
                    ) { textes = textes + (kind to it) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(poids, variables, PlanEvolutif.libelleNormalise(libelle)) }) {
                Text(translate(General.OK))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(translate(General.CANCEL)) } }
    )
}

private fun List<SupplementalvariableP>?.valeur(kind: VariableKind): Double? =
    this?.firstOrNull { it.variable == kind }?.varue

/** Champ d'un nombre décimal ; l'[indication] dit la valeur reprise s'il reste vide. */
@Composable
private fun ChampDecimal(valeur: String, libelle: String, indication: String, onValeur: (String) -> Unit) = ChampTexte(
    value = valeur,
    onValueChange = { onValeur(normalizeDecimalInput(it)) },
    label = { Text(libelle) },
    placeholder = { Text(indication, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    modifier = Modifier.fillMaxWidth()
)

/**
 * Synthèse du plan rangé sous [parent] : ingrédients en lignes, rations du plan en colonnes
 * (triées par poids), masses modifiables, besoin, apport et couverture par colonne, puis
 * nutriments sous une borne basse et au-dessus d'une borne haute (% de la borne).
 */
@Composable
internal fun SynthesePlanDialog(
    consultation: ConsultationEv,
    parent: Ration,
    bilans: Map<String, BilanEtape>,
    onQuantite: (etape: Ration, refAlimUnif: String, quantite: Double) -> Unit,
    onPropager: () -> Unit,
    onDismiss: () -> Unit
) {
    val etapes = remember(consultation, parent.uuid) { PlanEvolutif.planTrie(consultation, parent) }
    val libelles = remember(consultation, parent.uuid) {
        val distinctives = PlanEvolutif.variablesDistinctives(consultation, parent)
        etapes.map { etape ->
            val base = PlanEvolutif.libelleEtape(consultation, etape, distinctives)
            if (PlanEvolutif.estRationParente(etape)) translate(Evolutive.STEP_LABEL_REAL, base) else base
        }
    }
    val lignes = remember(consultation, parent.uuid) { PlanEvolutif.matriceSynthese(consultation, parent) }
    // Rang de l'étape et ingrédient dont on saisit la masse
    var edition by remember { mutableStateOf<Pair<Int, LigneSynthese>?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(Modifier.fillMaxWidth().fillMaxHeight(0.85f), shape = MaterialTheme.shapes.medium) {
            Column(Modifier.padding(AppSizes.paddingMedium)) {
                Text(
                    text = translate(Evolutive.SUMMARY_TITLE_FORMAT, parent.name),
                    style = MaterialTheme.typography.h6,
                    color = VetNutriColors.Primary
                )
                Spacer(Modifier.height(AppSizes.paddingSmall))
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                ) {
                    LigneTableau(translate(Evolutive.INGREDIENT), libelles, gras = true)
                    Divider(color = VetNutriColors.Primary.copy(alpha = 0.4f))
                    lignes.forEach { ligne ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CelluleTexte(ligne.nom, LARGEUR_NOM, alignDebut = true)
                            ligne.quantites.forEachIndexed { index, quantite ->
                                CelluleTexte(
                                    texte = enGrammes(quantite),
                                    couleur = VetNutriColors.Primary,
                                    onClick = if (quantite == null) null else ({ edition = index to ligne })
                                )
                            }
                        }
                        Divider(color = Color.LightGray.copy(alpha = 0.5f))
                    }
                    LigneTableau(
                        translate(Evolutive.TOTAL_ROW), etapes.map { enGrammes(it.getQuantiteTotale()) },
                        gras = true
                    )
                    fun ligneBilan(valeur: (BilanEtape) -> String?) =
                        etapes.map { etape -> bilans[etape.uuid]?.let(valeur) ?: "—" }
                    LigneTableau(
                        translate(Evolutive.NEED_ROW),
                        ligneBilan { bilan -> bilan.besoinTotal?.let { TextUtils.formatDecimal(it, 0) } }
                    )
                    LigneTableau(
                        translate(Evolutive.ENERGY_ROW), ligneBilan { TextUtils.formatDecimal(it.energieApportee, 0) }
                    )
                    LigneTableau(
                        translate(Evolutive.COVERAGE_ROW),
                        ligneBilan { bilan ->
                            bilan.besoinTotal?.takeIf { it > 0.0 }?.let {
                                val couverture =
                                    RationAnalysisCalculations.calculerPourcentageCouverture(bilan.energieApportee, it)
                                pourcent(TextUtils.formatDecimal(couverture, 0))
                            }
                        }
                    )
                    SectionPositions(
                        translate(Evolutive.MIN_NOT_COVERED_SECTION), etapes.map { bilans[it.uuid]?.couverturesMin }
                    )
                    SectionPositions(
                        translate(Evolutive.MAX_EXCEEDED_SECTION), etapes.map { bilans[it.uuid]?.positionsMax }
                    )
                }
                Text(
                    text = translate(Evolutive.BOUNDS_LEGEND),
                    style = MaterialTheme.typography.caption,
                    modifier = Modifier.padding(top = AppSizes.paddingSmall)
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onPropager) { Text(translate(Evolutive.PROPAGATE)) }
                    TextButton(onClick = onDismiss) { Text(translate(General.CLOSE)) }
                }
            }
        }
    }

    edition?.let { (index, ligne) ->
        SaisieQuantiteDialog(
            titre = "${ligne.nom} — ${libelles.getOrNull(index).orEmpty()}",
            valeurInitiale = ligne.quantites.getOrNull(index),
            onDismiss = { edition = null },
            onConfirm = { quantite ->
                edition = null
                etapes.getOrNull(index)?.let { onQuantite(it, ligne.refAlimUnif, quantite) }
            }
        )
    }
}

private fun enGrammes(quantite: Double?): String = quantite?.let { "${TextUtils.formatDecimal(it, 1)} g" } ?: "—"

/**
 * Section de la synthèse : une ligne par nutriment hors norme dans au moins une étape, avec l'apport en % de la borne
 * retenue pour chaque étape, coloré selon la borne non respectée. [parEtape] : positions par étiquette de nutriment.
 */
@Composable
private fun SectionPositions(titre: String, parEtape: List<Map<String, PositionReference>?>) {
    // Dans l'ordre des nutriments de l'analyse
    val horsNorme = parEtape.flatMap { positions -> positions.orEmpty().filterValues { it.horsNorme }.keys }.distinct()
    Divider(color = VetNutriColors.Primary.copy(alpha = 0.4f))
    Row {
        CelluleTexte(titre, LARGEUR_NOM, gras = true, alignDebut = true)
        if (horsNorme.isEmpty()) CelluleTexte(translate("commun.aucun"), alignDebut = true)
    }
    horsNorme.forEach { label ->
        Row {
            val nutriment = parEtape.firstNotNullOf { it?.get(label) }.nutriment
            CelluleTexte(nomTraduitNutriment(nutriment), LARGEUR_NOM, alignDebut = true)
            parEtape.forEach { positions ->
                val position = positions?.get(label)
                val signalee = position?.takeIf { it.horsNorme }
                CelluleTexte(
                    texte = position?.let { pourcent(TextUtils.formatDecimal(it.pourcentage, 0)) } ?: "—",
                    gras = signalee != null,
                    couleur = signalee?.niveau?.couleur ?: Color.Unspecified
                )
            }
        }
    }
}

/** Une ligne du tableau : son titre et une valeur par étape. */
@Composable
private fun LigneTableau(titre: String, valeurs: List<String>, gras: Boolean = false) {
    Row {
        CelluleTexte(titre, LARGEUR_NOM, gras, alignDebut = true)
        valeurs.forEach { CelluleTexte(it, gras = gras) }
    }
}

@Composable
private fun CelluleTexte(
    texte: String,
    largeur: Dp = LARGEUR_CELLULE,
    gras: Boolean = false,
    alignDebut: Boolean = false,
    couleur: Color = Color.Unspecified,
    onClick: (() -> Unit)? = null
) {
    Text(
        text = texte,
        style = MaterialTheme.typography.body2,
        fontWeight = if (gras) FontWeight.Bold else FontWeight.Normal,
        color = couleur,
        textAlign = if (alignDebut) TextAlign.Start else TextAlign.End,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.width(largeur)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 8.dp)
    )
}

/** Saisie de la masse (g/j) d'un ingrédient pour une ration du plan. */
@Composable
private fun SaisieQuantiteDialog(
    titre: String,
    valeurInitiale: Double?,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var texte by remember { mutableStateOf(formatSaisie(valeurInitiale)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titre) },
        text = {
            ChampTexte(
                value = texte,
                onValueChange = { texte = normalizeDecimalInput(it) },
                label = { Text(translate("unite.grammesParJour")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )
        },
        confirmButton = {
            TextButton(onClick = { texte.enNombre()?.takeIf { it >= 0.0 }?.let(onConfirm) }) {
                Text(translate(General.OK))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(translate(General.CANCEL)) } }
    )
}
