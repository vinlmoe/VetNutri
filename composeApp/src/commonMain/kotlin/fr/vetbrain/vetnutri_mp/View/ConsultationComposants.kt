package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.LocalContentAlpha
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ErreurDeChamp
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.ConsultationEdit
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enNombre

// Éléments communs au détail et à l'éditeur d'une consultation

/** Section d'une consultation : titre, trait, puis [contenu]. */
@Composable
internal fun CarteConsultation(
    titre: String,
    modifier: Modifier = Modifier,
    marge: Dp = AppSizes.paddingLarge,
    ecart: Dp = AppSizes.paddingMedium,
    contenu: @Composable ColumnScope.() -> Unit
) = Card(
    modifier = modifier.fillMaxWidth(),
    elevation = AppSizes.elevationSmall,
    backgroundColor = VetNutriColors.Surface
) {
    Column(Modifier.padding(marge), verticalArrangement = Arrangement.spacedBy(ecart)) {
        Text(titre, style = MaterialTheme.typography.h6, color = VetNutriColors.Primary)
        TraitDeCarte()
        contenu()
    }
}

/** Trait sous le titre d'une carte. */
@Composable
internal fun TraitDeCarte() = Divider(color = VetNutriColors.Primary.copy(alpha = 0.3f))

/** Nom du référentiel [id], « inconnu » s'il n'est pas parmi les [references]. */
internal fun nomReference(id: String, references: List<ReferenceEv>): String =
    references.find { it.uuid == id }?.nom ?: translate(ConsultationEdit.REF_UNKNOWN)

/**
 * Nombre positif facultatif, à virgule ou à point. Vidé, le champ donne null ; un séparateur seul est signalé (par
 * [messageErreur] s'il est donné) sans changer la valeur. La saisie reste telle quelle (« 1, », « 2.50 ») : le champ
 * ne reprend [valeur] que si elle est changée ailleurs. [aide] s'affiche entre le champ et l'erreur.
 */
@Composable
internal fun ChampNombrePositif(
    valeur: Double?,
    onValeur: (Double?) -> Unit,
    libelle: String,
    icone: ImageVector,
    modifier: Modifier = Modifier,
    indication: String? = null,
    messageErreur: String? = null,
    iconeColoree: Boolean = false,
    focus: FocusRequester? = null,
    aide: @Composable () -> Unit = {}
) {
    var texte by remember { mutableStateOf(valeur?.toString().orEmpty()) }
    var enErreur by remember { mutableStateOf(false) }
    LaunchedEffect(valeur) {
        if (texte.enNombre() != valeur) {
            texte = valeur?.toString().orEmpty()
            enErreur = false
        }
    }

    Column(modifier) {
        ChampTexte(
            value = texte,
            onValueChange = { frappe ->
                val saisie = frappe.filter { it.isDigit() || it == '.' || it == ',' }
                if (saisie.count { !it.isDigit() } <= 1) {
                    val nombre = saisie.enNombre()
                    texte = saisie
                    enErreur = nombre == null && saisie.isNotEmpty()
                    if (!enErreur) onValeur(nombre)
                }
            },
            label = { Text(libelle) },
            placeholder = indication?.let { { Text(it) } },
            leadingIcon = {
                val couleur = when {
                    !iconeColoree -> LocalContentColor.current.copy(alpha = LocalContentAlpha.current)
                    enErreur -> MaterialTheme.colors.error
                    else -> VetNutriColors.Primary
                }
                Icon(icone, contentDescription = null, tint = couleur)
            },
            isError = enErreur,
            modifier = Modifier.fillMaxWidth().then(focus?.let { Modifier.focusRequester(it) } ?: Modifier),
            colors = TextFieldDefaults.outlinedTextFieldColors(
                focusedBorderColor = VetNutriColors.Primary,
                focusedLabelColor = VetNutriColors.Primary
            ),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            singleLine = true
        )
        aide()
        if (enErreur) ErreurDeChamp(messageErreur, Modifier.padding(start = 4.dp, top = 2.dp))
    }
}
