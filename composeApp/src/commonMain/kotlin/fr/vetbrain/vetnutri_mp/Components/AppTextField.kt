package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** [ChampTexte] d'une fiche : libellé simple, icône facultative et message d'erreur sous le champ. */
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    isError: Boolean = false,
    errorMessage: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    singleLine: Boolean = false,
    maxLines: Int = Int.MAX_VALUE
) {
    val encre = MaterialTheme.colors.onSurface
    Column(modifier) {
        ChampTexte(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            leadingIcon = leadingIcon?.let { { Icon(it, contentDescription = null) } },
            isError = isError,
            keyboardOptions = keyboardOptions,
            singleLine = singleLine,
            maxLines = maxLines,
            modifier = Modifier.fillMaxWidth(),
            colors = TextFieldDefaults.outlinedTextFieldColors(
                textColor = encre,
                backgroundColor = MaterialTheme.colors.surface,
                focusedBorderColor = VetNutriColors.Primary,
                unfocusedBorderColor = encre.copy(alpha = 0.12f),
                focusedLabelColor = VetNutriColors.Primary,
                unfocusedLabelColor = encre.copy(alpha = 0.54f)
            )
        )
        if (isError) ErreurDeChamp(errorMessage)
    }
}

/** [AppTextField] d'une ligne, au clavier décimal. */
@Composable
fun NumberTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    isError: Boolean = false,
    errorMessage: String? = null
) = AppTextField(
    value = value,
    onValueChange = onValueChange,
    label = label,
    modifier = modifier,
    leadingIcon = leadingIcon,
    isError = isError,
    errorMessage = errorMessage,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    singleLine = true
)

/** Message d'erreur sous un champ, petit et rouge ; rien si [message] est null. */
@Composable
fun ErreurDeChamp(message: String?, modifier: Modifier = Modifier) {
    if (message == null) return
    Text(message, modifier, color = MaterialTheme.colors.error, style = MaterialTheme.typography.caption)
}
