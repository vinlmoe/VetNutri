package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.FloatingActionButton
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/**
 * Liste déroulante compacte, libellé sur la même ligne que la valeur ; « Sélectionner » tant que [selectedValue] est
 * null. Pour un champ de fiche, au libellé flottant : [ChampChoix].
 */
@Composable
fun <T> DropdownField(
    label: String,
    selectedValue: T?,
    options: List<T>,
    onValueChange: (T) -> Unit,
    valueToString: (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 40.dp,
    fontSize: TextUnit = 12.sp,
    labelFontSize: TextUnit = 10.sp,
    borderWidth: Dp = 0.5.dp
) {
    var ouvert by remember { mutableStateOf(false) }
    Box(modifier) {
        CadreListe(
            libelle = label,
            valeur = selectedValue?.let(valueToString),
            indication = translate("dropdownField.selectDefault"),
            ouvert = ouvert,
            onClick = { ouvert = !ouvert },
            actif = enabled,
            hauteur = height,
            taille = fontSize,
            tailleLibelle = labelFontSize,
            bordure = borderWidth
        )
        MenuListe(ouvert && enabled, onFermer = { ouvert = false }, modifier = Modifier.fillMaxWidth(0.9f)) {
            options.forEach { option ->
                DropdownMenuItem(
                    onClick = {
                        onValueChange(option)
                        ouvert = false
                    }
                ) {
                    Text(
                        text = valueToString(option),
                        style = MaterialTheme.typography.body1.copy(fontSize = AppSizes.fontSizeBody1),
                        modifier = Modifier.padding(AppSizes.paddingSmall)
                    )
                }
            }
        }
    }
}

/** Cadre commun aux listes déroulantes : libellé, [valeur] ou, si elle est null, [indication] en gris, et flèche. */
@Composable
private fun CadreListe(
    libelle: String,
    valeur: String?,
    indication: String,
    ouvert: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    actif: Boolean = true,
    hauteur: Dp = 40.dp,
    taille: TextUnit = 12.sp,
    tailleLibelle: TextUnit = 10.sp,
    bordure: Dp = 0.5.dp
) {
    val encre = MaterialTheme.colors.onSurface
    val couleurBordure = when {
        !actif -> encre.copy(alpha = 0.3f)
        ouvert -> VetNutriColors.Primary.copy(alpha = 0.6f)
        else -> encre.copy(alpha = 0.4f)
    }
    val opaciteValeur = if (valeur == null) (if (actif) 0.5f else 0.3f) else (if (actif) 1f else 0.6f)
    Row(
        modifier = modifier.fillMaxWidth().height(hauteur)
            .clickable(enabled = actif, role = Role.DropdownList, onClick = onClick)
            .border(bordure, couleurBordure, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (libelle.isNotBlank()) Text(
            text = "$libelle${deuxPoints()} ",
            fontSize = tailleLibelle,
            color = encre.copy(alpha = if (actif) 0.7f else 0.5f),
            modifier = Modifier.padding(end = 4.dp)
        )
        Text(
            text = valeur ?: indication,
            fontSize = taille,
            fontWeight = FontWeight.Normal,
            color = encre.copy(alpha = opaciteValeur),
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.Default.ArrowDropDown,
            contentDescription = translate("dropdownField.dropdownIcon"),
            modifier = Modifier.size(18.dp),
            tint = encre.copy(alpha = if (actif) 0.6f else 0.3f)
        )
    }
}

/**
 * Liste à choix multiple : chaque appui fait passer une option de neutre à incluse, puis exclue (« − »). Rien n'est
 * transmis à [onChoix] avant la validation de la fenêtre.
 */
@Composable
fun <T> MultiSelectDropdownField(
    label: String,
    inclus: Set<T>,
    exclus: Set<T>,
    options: List<T>,
    onChoix: (inclus: Set<T>, exclus: Set<T>) -> Unit,
    valueToString: (T) -> String,
    modifier: Modifier = Modifier
) {
    var ouvert by remember { mutableStateOf(false) }
    val choisis = inclus.map(valueToString) + exclus.map { "− ${valueToString(it)}" }
    CadreListe(
        libelle = label,
        valeur = choisis.joinToString(", ").ifEmpty { null },
        indication = translate(General.SELECT_PLACEHOLDER),
        ouvert = ouvert,
        onClick = { ouvert = true },
        modifier = modifier
    )
    if (ouvert) DialogueChoixMultiple(inclus, exclus, options, valueToString, onFermer = { ouvert = false }) { i, e ->
        onChoix(i, e)
        ouvert = false
    }
}

/** Fenêtre de [MultiSelectDropdownField] : le brouillon de sélection disparaît avec elle. */
@Composable
private fun <T> DialogueChoixMultiple(
    inclus: Set<T>,
    exclus: Set<T>,
    options: List<T>,
    texte: (T) -> String,
    onFermer: () -> Unit,
    onValider: (Set<T>, Set<T>) -> Unit
) {
    var oui by remember { mutableStateOf(inclus) }
    var non by remember { mutableStateOf(exclus) }
    Dialog(onDismissRequest = onFermer) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            elevation = 8.dp,
            modifier = Modifier.fillMaxWidth(0.9f).heightIn(max = 500.dp)
        ) {
            Column(Modifier.fillMaxSize()) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    LigneDeChoix(translate("dropdownField.noSelection"), coche = oui.isEmpty() && non.isEmpty()) {
                        oui = emptySet()
                        non = emptySet()
                    }
                    options.forEach { option ->
                        LigneDeChoix(texte(option), coche = option in oui, exclue = option in non) {
                            when (option) {
                                in oui -> {
                                    oui = oui - option
                                    non = non + option
                                }
                                in non -> non = non - option
                                else -> oui = oui + option
                            }
                        }
                    }
                }
                Surface(elevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.End) {
                        OutlinedButton(onClick = onFermer, modifier = Modifier.padding(end = 8.dp)) {
                            Text(translate(General.CANCEL))
                        }
                        FloatingActionButton(
                            onClick = { onValider(oui, non) },
                            backgroundColor = VetNutriColors.Primary,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = translate(General.VALIDATE),
                                tint = MaterialTheme.colors.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Une option de la fenêtre : coche, croix ou, si elle est [exclue], « − ». */
@Composable
private fun LigneDeChoix(texte: String, coche: Boolean, exclue: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (exclue) {
            Text("−", fontSize = 20.sp, color = MaterialTheme.colors.error, modifier = Modifier.width(20.dp))
        } else {
            Icon(
                if (coche) Icons.Default.Check else Icons.Default.Clear,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = if (coche) VetNutriColors.Primary else couleurDiscrete()
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(texte, style = MaterialTheme.typography.body1)
    }
    Divider()
}
