package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Message coloré, à fermer ([onClose]) ou suivi d'une [action]. */
@Composable
internal fun Bandeau(
    texte: String,
    couleur: Color,
    icone: ImageVector,
    action: Pair<String, () -> Unit>? = null,
    actionActive: Boolean = true,
    onClose: (() -> Unit)? = null
) {
    val forme = RoundedCornerShape(6.dp)
    Row(
        Modifier.fillMaxWidth()
            .padding(vertical = 3.dp)
            .background(couleur.copy(alpha = 0.09f), forme)
            .border(1.dp, couleur.copy(alpha = 0.3f), forme)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icone, contentDescription = null, tint = couleur, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(texte, color = couleur, fontSize = 13.sp, modifier = Modifier.weight(1f))
        action?.let { (libelle, onAction) ->
            TextButton(onClick = onAction, enabled = actionActive) {
                Text(libelle, color = couleur, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
        if (onClose != null) IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
            Icon(Icons.Default.Close, translate("general.close"), Modifier.size(16.dp), couleur)
        }
    }
}

/** Avertissement sur la fiche affichée, sur fond rouge pâle. */
@Composable
fun BandeauAttention(texte: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        elevation = AppSizes.elevationSmall,
        backgroundColor = MaterialTheme.colors.error.copy(alpha = 0.10f).compositeOver(MaterialTheme.colors.surface)
    ) {
        Text(
            texte,
            style = MaterialTheme.typography.body2,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

/** Le bandeau d'une fiche dont l'espèce, enregistrée sous [code], est inconnue de cette version. */
@Composable
fun BandeauEspeceInconnue(code: String?, modifier: Modifier = Modifier) =
    BandeauAttention(translate("espece.inconnue.explication", code.orEmpty()), modifier)

/** Un avertissement par état des [especes] en test ou expérimentales ; rien pour celles prises en charge. */
@Composable
fun BandeauxStatutEspeces(especes: List<Espece>) {
    especes.distinct().groupBy { it.statut }.entries.sortedBy { it.key?.ordinal }.forEach { (statut, concernees) ->
        val cle = statut?.cleExplication ?: return@forEach
        Bandeau(
            translate(cle, concernees.joinToString { it.translateEnum() }),
            VetNutriColors.Avertissement, Icons.Default.Warning
        )
    }
}
