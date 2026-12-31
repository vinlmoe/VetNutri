package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.AlertDialog
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Data.CoefP
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.NewReference
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.ViewModel.NewReferenceEvViewModel

/** Rang donné au coefficient saisi tant qu'il n'est pas dans la liste. */
private const val NOUVEAU = -1

/** Coefficients K1 à K5 du référentiel, un groupe par onglet ; un besoin complémentaire (maladie) n'en a pas. */
@Composable
internal fun ReferenceEvCoefficientsTab(
    viewModel: NewReferenceEvViewModel,
    reference: ReferenceEv,
    lectureSeule: Boolean
) {
    var groupe by remember { mutableStateOf(0) }
    Column(
        modifier = Modifier.fillMaxSize().padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
    ) {
        if (reference.maladie) {
            CarteBesoinComplementaire(
                translate(NewReference.MALADIE_COEFF_WARNING), MaterialTheme.typography.subtitle1
            )
        } else {
            CarteOnglets((1..5).map { translate(NewReference.COEFF_GROUP_PREFIX, "K$it") }, groupe, { groupe = it })
            GroupeCoefficients(viewModel, groupe, lectureSeule)
        }
    }
}

/** Nom modifiable du groupe [groupe] (0 à 4) et ses coefficients. */
@Composable
private fun GroupeCoefficients(viewModel: NewReferenceEvViewModel, groupe: Int, lectureSeule: Boolean) {
    val coefficients by viewModel.getCoefficientGroupStateFlow(groupe).collectAsState()
    var enSaisie by remember(groupe) { mutableStateOf<Int?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth().padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        NomGroupe(viewModel, groupe, lectureSeule)
        OutlinedButton(
            onClick = { enSaisie = NOUVEAU }, enabled = !lectureSeule, modifier = Modifier.fillMaxWidth()
        ) {
            Icon(AppIcons.Add, contentDescription = null)
            Spacer(Modifier.width(AppSizes.paddingSmall))
            Text(translate(NewReference.ADD_COEF))
        }
        LazyColumn(Modifier.fillMaxWidth()) {
            itemsIndexed(coefficients) { rang, coefficient ->
                CarteCoefficient(
                    coefficient = coefficient,
                    modifiable = !lectureSeule,
                    onEdit = { enSaisie = rang },
                    onDelete = { viewModel.removeCoefficient(groupe, rang) }
                )
            }
        }
    }

    val rang = enSaisie ?: return
    if (rang == NOUVEAU) DialogueCoefficient(
        titre = translate(NewReference.ADD_COEF_TITLE),
        confirmer = translate("general.add"),
        coefficient = null,
        onDismiss = { enSaisie = null },
        onConfirm = { description, coef -> viewModel.addCoefficient(groupe, description, coef) }
    ) else coefficients.getOrNull(rang)?.let { coefficient ->
        DialogueCoefficient(
            titre = translate("new_reference.edit_coef_title"),
            confirmer = translate("auto.view.settingsview.enregistrer"),
            coefficient = coefficient,
            onDismiss = { enSaisie = null },
            onConfirm = { description, coef -> viewModel.updateCoefficient(groupe, rang, description, coef) },
            onDelete = { viewModel.removeCoefficient(groupe, rang) }
        )
    }
}

/** Nom du groupe [groupe], remplacé par un champ dès qu'on le touche. */
@Composable
private fun NomGroupe(viewModel: NewReferenceEvViewModel, groupe: Int, lectureSeule: Boolean) {
    val noms by viewModel.groupNames.collectAsState()
    val nom = noms.getOrNull(groupe).orEmpty()
    var saisie by remember(groupe) { mutableStateOf<String?>(null) }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val nouveauNom = saisie
        if (nouveauNom != null) {
            val valider = {
                viewModel.updateCoefficientGroupName(groupe, nouveauNom)
                saisie = null
            }
            ChampTexte(
                value = nouveauNom,
                onValueChange = { saisie = it },
                label = { Text(translate(NewReference.GROUP_NAME_LABEL)) },
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { valider() }),
                singleLine = true
            )
            TextButton(onClick = valider) { Text(translate(General.OK)) }
        } else {
            Text(
                nom.ifEmpty { translate("new_reference.groupeNumero", "${groupe + 1}") },
                style = MaterialTheme.typography.h6,
                modifier = Modifier.weight(1f).clickable(enabled = !lectureSeule) { saisie = nom }
            )
            IconButton(onClick = { saisie = nom }, enabled = !lectureSeule) {
                Icon(AppIcons.Edit, contentDescription = translate(NewReference.EDIT_GROUP_NAME))
            }
        }
    }
}

@Composable
private fun CarteCoefficient(coefficient: CoefP, modifiable: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(Modifier.fillMaxWidth(), elevation = AppSizes.cardElevationSmall) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    coefficient.description ?: translate("commun.sansNom"),
                    style = MaterialTheme.typography.subtitle2, fontWeight = FontWeight.Bold
                )
                Text(
                    translate(NewReference.COEF_VALUE_LABEL, (coefficient.coef ?: 1.0).toString()),
                    style = MaterialTheme.typography.body2,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
                )
            }
            IconButton(onClick = onEdit, enabled = modifiable) {
                Icon(AppIcons.Edit, contentDescription = translate("general.edit"), tint = VetNutriColors.Primary)
            }
            IconButton(onClick = onDelete, enabled = modifiable) {
                Icon(AppIcons.Delete, contentDescription = translate("general.delete"), tint = VetNutriColors.Error)
            }
        }
    }
}

/**
 * Description et valeur d'un coefficient, nouveau si [coefficient] est null. [onDelete], proposé pour un coefficient
 * existant, demande confirmation.
 */
@Composable
private fun DialogueCoefficient(
    titre: String,
    confirmer: String,
    coefficient: CoefP?,
    onDismiss: () -> Unit,
    onConfirm: (String, Double) -> Unit,
    onDelete: (() -> Unit)? = null
) {
    var description by remember {
        mutableStateOf(coefficient?.let { it.description ?: translate(NewReference.COEFF_NORMAL) }.orEmpty())
    }
    var saisie by remember { mutableStateOf((coefficient?.coef ?: 1.0).toString()) }
    var erreurMontree by remember { mutableStateOf(false) }
    var confirmerSuppression by remember { mutableStateOf(false) }

    if (confirmerSuppression && onDelete != null) {
        ConfirmDialog(
            title = translate("commun.confirmerSuppression"),
            message = translate("new_reference.confirm_delete_text"),
            confirmText = translate("new_reference.button_delete_coef"),
            isDestructive = true,
            onConfirm = {
                onDelete()
                onDismiss()
            },
            onDismiss = { confirmerSuppression = false }
        )
        return
    }

    val valeur = saisie.enNombre()
    val erreur = when {
        !erreurMontree -> null
        description.isBlank() -> translate("coefficient.descriptionVide")
        valeur == null -> translate("coefficient.nombreInvalide")
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(titre) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                ChampTexte(
                    value = description,
                    onValueChange = {
                        description = it
                        erreurMontree = false
                    },
                    label = { Text(translate(NewReference.FIELD_DESCRIPTION)) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = erreurMontree && description.isBlank(),
                    singleLine = true
                )
                ChampTexte(
                    value = saisie,
                    onValueChange = {
                        saisie = it
                        erreurMontree = false
                    },
                    label = { Text(translate("consultation.edit.coef.selector_label")) },
                    modifier = Modifier.fillMaxWidth(),
                    isError = erreurMontree && valeur == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                erreur?.let {
                    Text(it, color = MaterialTheme.colors.error, style = MaterialTheme.typography.caption)
                }
                if (onDelete != null) BoutonPrincipal(
                    translate("new_reference.button_delete_coef"),
                    modifier = Modifier.fillMaxWidth().padding(top = AppSizes.paddingSmall),
                    destructif = true
                ) { confirmerSuppression = true }
            }
        },
        confirmButton = {
            BoutonPrincipal(confirmer) {
                if (description.isBlank() || valeur == null) erreurMontree = true
                else {
                    onConfirm(description.trim(), valeur)
                    onDismiss()
                }
            }
        },
        dismissButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(backgroundColor = MaterialTheme.colors.surface)
            ) { Text(translate("general.cancel")) }
        }
    )
}
