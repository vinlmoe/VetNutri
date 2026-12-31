package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.AlertDialog
import androidx.compose.material.Divider
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.Interrupteur
import fr.vetbrain.vetnutri_mp.Components.MenuListe
import fr.vetbrain.vetnutri_mp.Data.BilanEnergetique
import fr.vetbrain.vetnutri_mp.Data.CoefP
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.ConsultationEdit
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Ration as RationKeys
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.normalizeDecimalInput
import fr.vetbrain.vetnutri_mp.Utils.parsePositiveDecimal
import fr.vetbrain.vetnutri_mp.View.AnalNut.ContexteBesoins
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/** Nom, type, description et coefficient d'une ration ; [ration] null : à créer. */
@Composable
internal fun RationEditDialog(ration: Ration?, onDismiss: () -> Unit, onSave: (Ration) -> Unit) {
    var modifiee by remember { mutableStateOf(ration ?: Ration(name = translate(RationKeys.NEW_NAME))) }
    // Texte brut pendant la saisie : les décimales effacées ne reviennent pas
    var texteCoefficient by remember { mutableStateOf(modifiee.coef.toString().replace('.', ',')) }
    val coefficient = parsePositiveDecimal(texteCoefficient)?.takeIf { it.isFinite() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                translate(if (ration == null) RationKeys.CREATE_TITLE else RationKeys.EDIT_TITLE),
                style = MaterialTheme.typography.h6
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = AppSizes.paddingSmall),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
            ) {
                ChampTexte(
                    value = modifiee.name,
                    onValueChange = { modifiee = modifiee.copy(name = it) },
                    label = { Text(translate(RationKeys.NAME_LABEL)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(translate(RationKeys.TYPE_LABEL), Modifier.weight(1f))
                    Interrupteur(modifiee.actual, { modifiee = modifiee.copy(actual = it) })
                    Text(
                        text = translate(if (modifiee.actual) RationKeys.ACTUAL else RationKeys.PROPOSED),
                        style = MaterialTheme.typography.body2,
                        modifier = Modifier.padding(start = AppSizes.paddingSmall)
                    )
                }
                ChampTexte(
                    value = modifiee.description,
                    onValueChange = { modifiee = modifiee.copy(description = it) },
                    label = { Text(translate(RationKeys.DESCRIPTION)) },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3,
                    singleLine = false
                )
                ChampTexte(
                    value = texteCoefficient,
                    onValueChange = { texteCoefficient = it },
                    isError = coefficient == null,
                    label = { Text(translate(RationKeys.COEFFICIENT_LABEL)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    placeholder = { Text(translate(RationKeys.COEFFICIENT_PLACEHOLDER)) }
                )
            }
        },
        confirmButton = {
            BoutonPrincipal(translate(General.SAVE), enabled = coefficient != null) {
                coefficient?.let { onSave(modifiee.copy(coef = it)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(translate(General.CANCEL)) } }
    )
}

/** Poids, besoins d'énergie et K de la ration analysée, en grand. */
@Composable
internal fun MetabolicValuesDialog(
    consultation: ConsultationEv?,
    besoins: ContexteBesoins,
    bilan: BilanEnergetique,
    onDismiss: () -> Unit
) {
    fun energie(valeur: Double?): String =
        valeur?.let { translate("ration.energyPerDayFormat", TextUtils.formatDecimal(it, 1)) }
            ?: translate(General.NOT_CALCULATED)

    fun poids(valeur: Double?, cleAbsent: String): String =
        valeur?.let { "${TextUtils.formatDecimal(it, 1)} kg" } ?: translate(cleAbsent)

    val poidsMetabolique = besoins.poidsMetabolique?.let {
        TextUtils.formatKgAvecPuissanceDynamique(it, besoins.reference?.equationBW?.equationScript)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                translate(AnalNut.METABOLIC_VALUES_TITLE),
                style = MaterialTheme.typography.h5,
                color = VetNutriColors.Primary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
                LigneInfo(AnalNut.WEIGHT_CURRENT, poids(consultation?.weight, General.NOT_SPECIFIED))
                LigneInfo(AnalNut.WEIGHT_IDEAL, poids(besoins.poidsAnimal, General.NOT_CALCULATED))
                LigneInfo(AnalNut.WEIGHT_METABOLIC, poidsMetabolique ?: translate(General.NOT_CALCULATED))
                LigneInfo(AnalNut.ENERGY_STANDARD, energie(bilan.besoinStandard))
                LigneInfo(AnalNut.ENERGY_TOTAL, energie(bilan.besoinTotal))
                Divider()
                LigneInfo(AnalNut.K_OBSERVED, TextUtils.formatDecimal(bilan.kObserve, 2))
                LigneInfo(AnalNut.K_CALCULATED, TextUtils.formatDecimal(bilan.kCalcule, 2))
                besoins.reference?.let {
                    Divider()
                    Text(
                        translate(AnalNut.REFERENCE_USED, it.nom),
                        style = MaterialTheme.typography.caption,
                        color = VetNutriColors.Primary
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(translate(General.CLOSE)) } }
    )
}

@Composable
private fun LigneInfo(cleLibelle: String, valeur: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = AppSizes.paddingXSmall)) {
        Text(
            text = translate(cleLibelle) + deuxPoints(),
            style = MaterialTheme.typography.subtitle1,
            modifier = Modifier.widthIn(min = 120.dp).padding(end = AppSizes.paddingSmall)
        )
        Text(valeur, style = MaterialTheme.typography.body1)
    }
}

/** Coefficients K1 à K5, à choisir parmi ceux du référentiel ou à saisir, et coefficient d'ajustement. */
@Composable
internal fun CoefficientsDialog(
    consultation: ConsultationEv?,
    viewModel: AnimalDetailViewModel,
    onDismiss: () -> Unit
) {
    val reference by viewModel.referenceUtilisee.collectAsState()
    val lectureSeule by viewModel.lectureSeule.collectAsState()
    val coefficients = listOf(
        Triple(consultation?.k1Value, consultation?.k1Id, reference?.modk1),
        Triple(consultation?.k2Value, consultation?.k2Id, reference?.modk2),
        Triple(consultation?.k3Value, consultation?.k3Id, reference?.modk3),
        Triple(consultation?.k4Value, consultation?.k4Id, reference?.modk4),
        Triple(consultation?.k5Value, consultation?.k5Id, reference?.modk5)
    )

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                translate(RationKeys.COEFFICIENTS_DETAIL_TITLE),
                style = MaterialTheme.typography.h5,
                color = VetNutriColors.Primary
            )
        },
        text = {
            LazyColumn(Modifier.height(400.dp), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
                item {
                    Text(
                        translate(RationKeys.COEFFICIENTS_K_TITLE),
                        style = MaterialTheme.typography.h6,
                        color = VetNutriColors.Primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                coefficients.forEachIndexed { index, (valeur, description, proposes) ->
                    item {
                        LigneCoefficient("K${index + 1}", valeur, description, proposes.orEmpty(), !lectureSeule) {
                            nouvelle, choix ->
                            consultation?.let { viewModel.updateCoefficient(it.uuid, "k${index + 1}", nouvelle, choix) }
                        }
                    }
                }
                item { Divider(color = VetNutriColors.Primary.copy(alpha = 0.3f)) }
                item {
                    LigneAjustement(consultation?.coefficientAjustement ?: 1.0, !lectureSeule) { nouveau ->
                        consultation?.let { viewModel.updateCoefficientAjustement(it.uuid, nouveau) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(translate(General.CLOSE)) } }
    )
}

/**
 * Coefficient choisi dans une liste ou saisi : toucher la valeur ouvre la saisie, la flèche ouvre la liste. [onChoix]
 * reçoit la valeur et sa description.
 */
@Composable
private fun LigneCoefficient(
    libelle: String,
    valeur: Double?,
    description: String?,
    proposes: List<CoefP>,
    modifiable: Boolean,
    onChoix: (Double, String?) -> Unit
) {
    var menuOuvert by remember { mutableStateOf(false) }
    // Null hors saisie
    var saisie by remember { mutableStateOf<String?>(null) }
    val personnalisee = translate(RationKeys.CUSTOM_VALUE)
    val nombre = TextUtils.formatDecimal(valeur ?: 1.0, 2)
    val duReferentiel = description != personnalisee && valeur != null && description != null &&
        proposes.any { it.coef == valeur && it.description == description }

    Column(Modifier.fillMaxWidth()) {
        Text(
            text = libelle,
            style = MaterialTheme.typography.subtitle1,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        Box(Modifier.fillMaxWidth()) {
            ChampTexte(
                value = saisie ?: if (duReferentiel) "$description ($nombre)" else nombre.replace('.', ','),
                onValueChange = { texte -> saisie = saisie?.let { texte } },
                readOnly = saisie == null,
                label = { Text(translate(ConsultationEdit.COEF_SELECTOR_LABEL)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                placeholder = { Text(translate(RationKeys.COEFFICIENT_PLACEHOLDER)) },
                trailingIcon = if (!modifiable) null else {
                    {
                        Row {
                            if (saisie != null) IconButtonWithTooltip(
                                imageVector = Icons.Default.Check,
                                contentDescription = translate(General.VALIDATE),
                                tooltip = translate(General.VALIDATE),
                                onClick = {
                                    saisie?.let(::parsePositiveDecimal)?.let { onChoix(it, personnalisee) }
                                    saisie = null
                                },
                                tint = VetNutriColors.Primary
                            )
                            IconButtonWithTooltip(
                                imageVector =
                                    if (menuOuvert) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = translate(ConsultationEdit.COEF_SELECTOR_NONE),
                                tooltip = translate(ConsultationEdit.COEF_SELECTOR_NONE),
                                onClick = {
                                    menuOuvert = true
                                    saisie = null
                                }
                            )
                        }
                    }
                }
            )
            // Couvre le texte en lecture seule, qui ne reçoit pas le clic, mais pas la flèche
            if (modifiable && saisie == null) Box(
                Modifier.fillMaxWidth().padding(end = 64.dp).height(56.dp)
                    .clickable { saisie = nombre.replace('.', ',') }
            )
        }
        MenuListe(menuOuvert, onFermer = { menuOuvert = false }, modifier = Modifier.fillMaxWidth()) {
            proposes.forEach { propose ->
                val coefficient = propose.coef ?: 1.0
                DropdownMenuItem(
                    onClick = {
                        onChoix(coefficient, propose.description)
                        menuOuvert = false
                    }
                ) {
                    Column {
                        Text(
                            propose.description ?: translate(ConsultationEdit.REF_COEF_NO_DESC),
                            style = MaterialTheme.typography.body1
                        )
                        Text(
                            translate(ConsultationEdit.COEF_VAL_LABEL, TextUtils.formatDecimal(coefficient, 2)),
                            style = MaterialTheme.typography.body2,
                            color = Color.Gray
                        )
                    }
                }
            }
            Divider()
            DropdownMenuItem(
                onClick = {
                    saisie = nombre.replace('.', ',')
                    menuOuvert = false
                }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        translate(RationKeys.DIRECT_EDIT),
                        style = MaterialTheme.typography.body2,
                        fontStyle = FontStyle.Italic
                    )
                }
            }
        }
    }
}

/** Coefficient d'ajustement, modifié sur place. */
@Composable
private fun LigneAjustement(valeur: Double, modifiable: Boolean, onAjuster: (Double) -> Unit) {
    val focusManager = LocalFocusManager.current
    var saisie by remember(valeur) { mutableStateOf<String?>(null) }
    fun fermer() {
        saisie = null
        focusManager.clearFocus()
    }
    fun valider() {
        saisie?.let(::parsePositiveDecimal)?.let {
            onAjuster(it)
            fermer()
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(translate(RationKeys.COEFFICIENT_ADJUST_LABEL), style = MaterialTheme.typography.subtitle1)
        Row(verticalAlignment = Alignment.CenterVertically) {
            val enCours = saisie
            if (enCours == null) {
                Text(
                    TextUtils.formatDecimal(valeur, 2),
                    style = MaterialTheme.typography.body1,
                    fontWeight = FontWeight.Medium
                )
                if (modifiable) IconButtonWithTooltip(
                    imageVector = Icons.Filled.Edit,
                    contentDescription = translate(General.EDIT),
                    tooltip = translate(General.EDIT),
                    onClick = { saisie = normalizeDecimalInput(valeur.toString()) }
                )
            } else {
                val valide = parsePositiveDecimal(enCours) != null
                ChampTexte(
                    value = enCours,
                    onValueChange = { saisie = normalizeDecimalInput(it) },
                    modifier = Modifier.width(100.dp),
                    singleLine = true,
                    isError = enCours.isNotBlank() && !valide,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { valider() })
                )
                IconButtonWithTooltip(
                    imageVector = Icons.Filled.Check,
                    contentDescription = translate(General.VALIDATE),
                    tooltip = translate(General.VALIDATE),
                    onClick = ::valider,
                    enabled = valide,
                    tint = Color.Green
                )
                IconButtonWithTooltip(
                    imageVector = Icons.Filled.Close,
                    contentDescription = translate(General.CANCEL),
                    tooltip = translate(General.CANCEL),
                    onClick = ::fermer,
                    tint = VetNutriColors.Error
                )
            }
        }
    }
}
