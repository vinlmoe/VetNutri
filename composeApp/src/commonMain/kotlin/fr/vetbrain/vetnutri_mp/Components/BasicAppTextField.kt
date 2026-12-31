package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.LocalTextStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import kotlinx.coroutines.delay

private val DECIMAL = Regex("\\d*[.,]?\\d*")
private val ENTIER = Regex("\\d*")

/**
 * Champ compact d'une ligne (40 dp, sans libellé) des recherches et des tableaux. [validationRegex] refuse les frappes
 * qui ne lui correspondent pas ; [selectAllOnFocus] sélectionne tout à l'entrée dans le champ.
 */
@Composable
fun BasicAppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    onTrailingIconClick: (() -> Unit)? = null,
    isError: Boolean = false,
    errorMessage: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    validationRegex: Regex? = null,
    focusRequester: FocusRequester? = null,
    selectAllOnFocus: Boolean = false
) {
    var saisie by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val echos = remember { EchosDeSaisie() }
    var actif by remember { mutableStateOf(false) }

    // Changements venus d'ailleurs seulement : les textes émis par ce champ reviennent parfois après la lettre
    // suivante et ne doivent pas l'effacer.
    LaunchedEffect(value) {
        if (echos.remplace(value, saisie.text)) saisie = TextFieldValue(value, TextRange(value.length))
    }
    LaunchedEffect(actif) {
        if (actif && selectAllOnFocus && saisie.text.isNotEmpty()) {
            // Le clic qui donne le focus place encore le curseur : on sélectionne après lui
            delay(50)
            saisie = TextFieldValue(saisie.text, TextRange(0, saisie.text.length))
        }
    }

    Column(modifier) {
        BasicTextField(
            value = saisie,
            onValueChange = { nouvelle ->
                val texte = nouvelle.text
                if (validationRegex == null || texte.isEmpty() || texte.matches(validationRegex)) {
                    saisie = nouvelle
                    if (echos.emettre(texte, value)) onValueChange(texte)
                }
            },
            textStyle = LocalTextStyle.current.copy(fontSize = 14.sp, color = MaterialTheme.colors.onSurface),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = true,
            modifier = Modifier.fillMaxWidth().height(40.dp)
                .then(focusRequester?.let { Modifier.focusRequester(it) } ?: Modifier)
                .onFocusChanged { actif = it.isFocused },
            decorationBox = { champ ->
                Cadre(actif, isError, leadingIcon, trailingIcon, onTrailingIconClick) {
                    if (saisie.text.isEmpty() && placeholder != null) Indication(placeholder)
                    champ()
                }
            }
        )
        if (isError) ErreurDeChamp(errorMessage, Modifier.padding(start = 4.dp, top = 2.dp))
    }
}

/** Bordure et icônes autour de la saisie. */
@Composable
private fun Cadre(
    actif: Boolean,
    isError: Boolean,
    leadingIcon: ImageVector?,
    trailingIcon: ImageVector?,
    onTrailingIconClick: (() -> Unit)?,
    contenu: @Composable () -> Unit
) {
    val encre = MaterialTheme.colors.onSurface
    val bordure = when {
        isError -> MaterialTheme.colors.error
        actif -> VetNutriColors.Primary
        else -> encre.copy(alpha = 0.4f)
    }
    Row(
        modifier = Modifier.fillMaxSize()
            .border(0.5.dp, bordure, RoundedCornerShape(4.dp))
            .background(MaterialTheme.colors.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        leadingIcon?.let { Icon(it, contentDescription = null, Modifier.size(16.dp), encre.copy(alpha = 0.7f)) }
        Box(Modifier.weight(1f)) { contenu() }
        trailingIcon?.let {
            IconButton(
                onClick = { onTrailingIconClick?.invoke() },
                modifier = Modifier.size(20.dp),
                enabled = onTrailingIconClick != null
            ) { Icon(it, contentDescription = null, Modifier.size(16.dp), encre.copy(alpha = 0.7f)) }
        }
    }
}

/** Ce que le champ attend ; une ligne, pour ne pas être coupé en hauteur. */
@Composable
private fun Indication(texte: String) = Text(
    text = texte,
    fontSize = 14.sp,
    color = MaterialTheme.colors.onSurface.copy(alpha = 0.4f),
    style = MaterialTheme.typography.body2,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis
)

/** [BasicAppTextField] qui n'accepte que des chiffres et, si [allowDecimals], un point ou une virgule. */
@Composable
fun BasicNumberTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    allowDecimals: Boolean = true,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    focusRequester: FocusRequester? = null,
    selectAllOnFocus: Boolean = false,
    imeAction: ImeAction = ImeAction.Default
) = BasicAppTextField(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    placeholder = placeholder,
    keyboardOptions = KeyboardOptions(
        keyboardType = if (allowDecimals) KeyboardType.Decimal else KeyboardType.Number, imeAction = imeAction
    ),
    keyboardActions = keyboardActions,
    validationRegex = if (allowDecimals) DECIMAL else ENTIER,
    focusRequester = focusRequester,
    selectAllOnFocus = selectAllOnFocus
)
