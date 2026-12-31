package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Utils.isIosPlatform

/**
 * Champ dont la valeur se choisit dans une liste : tout le champ l'ouvre, pas seulement sa flèche. La liste est à
 * l'écran appelant ; [ChampChoix] a la sienne. [libelle] null : champ sans étiquette. [action] est ce que fait un
 * appui (« Sélectionner une référence »), lu par les lecteurs d'écran.
 */
@Composable
fun ChampListe(
    valeur: String,
    libelle: String?,
    action: String,
    onOuvrir: () -> Unit,
    modifier: Modifier = Modifier,
    onEffacer: (() -> Unit)? = null,
    actionEffacer: String? = null
) {
    Box(modifier) {
        ChampTexte(
            value = valeur,
            onValueChange = {},
            label = libelle?.let { { Text(it) } },
            readOnly = true,
            modifier = Modifier.fillMaxWidth().focusProperties { canFocus = false },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) }
        )
        Box(
            Modifier.matchParentSize()
                .semantics { contentDescription = action }
                .clickable(onClickLabel = action, role = Role.DropdownList, onClick = onOuvrir)
        )
        if (onEffacer != null) IconButton(
            onClick = onEffacer,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 44.dp)
        ) { Icon(AppIcons.Close, contentDescription = actionEffacer, tint = Color.Gray) }
    }
}

/**
 * [ChampListe] qui déroule ses [options], écrites par [texte] ; [valeur] est celle qui est choisie et [action], ce
 * qu'annoncent les lecteurs d'écran.
 */
@Composable
fun <T> ChampChoix(
    valeur: T,
    options: List<T>,
    texte: (T) -> String,
    libelle: String?,
    onChoix: (T) -> Unit,
    modifier: Modifier = Modifier,
    action: String = libelle.orEmpty()
) {
    var ouvert by remember { mutableStateOf(false) }
    Box(modifier) {
        ChampListe(texte(valeur), libelle, action, onOuvrir = { ouvert = true }, modifier = Modifier.fillMaxWidth())
        MenuOptions(ouvert, { ouvert = false }, options, texte, onChoix)
    }
}

/**
 * Bouton à contour, écrit [libelle], qui déroule ses [options], la [courante] en gras ; [compact] : petit texte coupé
 * à une ligne ; [fleche] : flèche après le texte. Pour un champ de fiche, au libellé flottant : [ChampChoix].
 */
@Composable
fun <T> BoutonListe(
    libelle: String,
    options: List<T>,
    texte: (T) -> String,
    onChoix: (T) -> Unit,
    modifier: Modifier = Modifier,
    modifierMenu: Modifier = Modifier,
    enabled: Boolean = true,
    compact: Boolean = false,
    icone: ImageVector? = null,
    fleche: Boolean = false,
    courante: T? = null
) {
    var ouvert by remember { mutableStateOf(false) }
    // Le bouton prend la largeur demandée à la boîte
    Box(modifier, propagateMinConstraints = true) {
        OutlinedButton(onClick = { ouvert = true }, enabled = enabled) {
            if (icone != null) {
                Icon(icone, contentDescription = null)
                Spacer(Modifier.width(8.dp))
            }
            if (compact) Text(
                libelle, style = MaterialTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis
            ) else Text(libelle)
            if (fleche) Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        MenuOptions(ouvert, { ouvert = false }, options, texte, onChoix, modifierMenu, courante)
    }
}

/** [MenuListe] des [options], écrites par [texte], la [courante] en gras ; il se ferme sur un choix. */
@Composable
private fun <T> MenuOptions(
    ouvert: Boolean,
    onFermer: () -> Unit,
    options: List<T>,
    texte: (T) -> String,
    onChoix: (T) -> Unit,
    modifier: Modifier = Modifier,
    courante: T? = null
) = MenuListe(ouvert, onFermer, modifier) {
    options.forEach { option ->
        DropdownMenuItem(
            onClick = {
                onFermer()
                onChoix(option)
            }
        ) { Text(texte(option), fontWeight = if (courante != null && option == courante) FontWeight.Bold else null) }
    }
}

/** Menu d'un champ. iOS signale une fermeture dès l'ouverture : seul un choix y ferme donc le menu. */
@Composable
fun MenuListe(
    ouvert: Boolean,
    onFermer: () -> Unit,
    modifier: Modifier = Modifier,
    contenu: @Composable ColumnScope.() -> Unit
) = DropdownMenu(
    expanded = ouvert,
    onDismissRequest = { if (!isIosPlatform) onFermer() },
    modifier = modifier,
    content = contenu
)
