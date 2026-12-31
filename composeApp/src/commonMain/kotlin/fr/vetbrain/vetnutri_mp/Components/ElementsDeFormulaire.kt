package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Checkbox
import androidx.compose.material.CheckboxDefaults
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.RadioButton
import androidx.compose.material.RadioButtonDefaults
import androidx.compose.material.Switch
import androidx.compose.material.SwitchDefaults
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Marge qui porte la case ou le bouton radio à 48 dp : le même espace que s'il se touchait seul. */
private val MARGE_TACTILE = 12.dp

/** Case à cocher seule, à la couleur de l'application ; [onCoche] null : la ligne qui la porte gère le geste. */
@Composable
fun CaseACocher(
    coche: Boolean, onCoche: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true
) = Checkbox(coche, onCoche, modifier, enabled, colors = CheckboxDefaults.colors(VetNutriColors.Primary))

/** Interrupteur à la couleur de l'application. */
@Composable
fun Interrupteur(
    actif: Boolean, onActif: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true
) = Switch(actif, onActif, modifier, enabled, colors = SwitchDefaults.colors(VetNutriColors.Primary))

/** Case et son [contenu] sur une ligne : toute la ligne coche, pas seulement la case. */
@Composable
fun LigneACocher(
    coche: Boolean,
    onCoche: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contenu: @Composable RowScope.() -> Unit
) {
    Row(
        modifier.toggleable(value = coche, enabled = enabled, role = Role.Checkbox, onValueChange = onCoche),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CaseACocher(coche, null, Modifier.padding(MARGE_TACTILE), enabled)
        contenu()
    }
}

/** [LigneACocher] dont le contenu est un simple [texte]. */
@Composable
fun LigneACocher(
    texte: String,
    coche: Boolean,
    onCoche: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    taille: TextUnit = TextUnit.Unspecified
) = LigneACocher(coche, onCoche, modifier, enabled) {
    Text(texte, fontSize = taille, style = MaterialTheme.typography.body2)
}

/** Bouton radio et son [contenu] sur une ligne : toute la ligne choisit. */
@Composable
fun LigneRadio(
    choisi: Boolean,
    onChoisir: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    couleur: Color = VetNutriColors.Primary,
    contenu: @Composable RowScope.() -> Unit
) {
    Row(
        modifier.selectable(selected = choisi, enabled = enabled, role = Role.RadioButton, onClick = onChoisir),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(
            selected = choisi,
            onClick = null,
            modifier = Modifier.padding(MARGE_TACTILE),
            enabled = enabled,
            colors = RadioButtonDefaults.colors(selectedColor = couleur)
        )
        contenu()
    }
}

/** [LigneRadio] dont le contenu est un simple [texte]. */
@Composable
fun LigneRadio(
    texte: String,
    choisi: Boolean,
    onChoisir: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) = LigneRadio(choisi, onChoisir, modifier, enabled) { Text(texte, style = MaterialTheme.typography.body2) }

/** Bouton plein : l'action principale d'un écran ou d'un dialogue ; [destructif] : en rouge. */
@Composable
fun BoutonPrincipal(
    texte: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructif: Boolean = false,
    taille: TextUnit = TextUnit.Unspecified,
    onClick: () -> Unit
) = BoutonPrincipal(onClick, modifier, enabled, destructif) { Text(texte, fontSize = taille) }

/** [BoutonPrincipal] à contenu libre (icône et texte, progression). */
@Composable
fun BoutonPrincipal(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructif: Boolean = false,
    contenu: @Composable RowScope.() -> Unit
) = Button(
    onClick = onClick,
    modifier = modifier,
    enabled = enabled,
    colors = ButtonDefaults.buttonColors(
        backgroundColor = if (destructif) VetNutriColors.Error else VetNutriColors.Primary,
        contentColor = VetNutriColors.OnPrimary
    ),
    content = contenu
)

/** Bouton d'un choix parmi plusieurs, sur fond teinté et en gras quand il est [choisi]. */
@Composable
fun BoutonDeChoix(texte: String, choisi: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        colors = ButtonDefaults.outlinedButtonColors(
            backgroundColor = if (choisi) VetNutriColors.Primary.copy(alpha = 0.12f) else Color.Transparent,
            contentColor = if (choisi) VetNutriColors.Primary else MaterialTheme.colors.onSurface
        )
    ) { Text(texte, fontWeight = if (choisi) FontWeight.Bold else FontWeight.Normal) }
}

/** Couleur des textes secondaires, lisible sur les fonds clairs comme sur les sombres. */
@Composable
fun couleurDiscrete(): Color = MaterialTheme.colors.onSurface.copy(alpha = 0.62f)

/** Texte secondaire : explication, date, absence de données. */
@Composable
fun TexteDiscret(
    texte: String,
    style: TextStyle = MaterialTheme.typography.caption,
    modifier: Modifier = Modifier
) = Text(texte, modifier, color = couleurDiscrete(), style = style)
