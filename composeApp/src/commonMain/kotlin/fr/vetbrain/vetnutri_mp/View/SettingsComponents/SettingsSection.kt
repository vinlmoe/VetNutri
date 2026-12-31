package fr.vetbrain.vetnutri_mp.View.SettingsComponents

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Settings
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Carte d'une section des paramètres : icône, titre, sous-titre, puis [content] ; elle apparaît en fondu. */
@Composable
fun SettingsSection(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val apparition by rememberApparition(dureeMs = 300)
    Card(
        modifier = modifier.fillMaxWidth().alpha(apparition).scale(0.95f + 0.05f * apparition),
        backgroundColor = MaterialTheme.colors.surface,
        elevation = AppSizes.elevationSmall,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(Modifier.padding(AppSizes.paddingLarge)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = AppSizes.paddingMedium)
            ) {
                icon?.let {
                    Icon(
                        it,
                        contentDescription = null,
                        tint = VetNutriColors.Primary,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(Modifier.width(AppSizes.paddingSmall))
                }
                Column {
                    Text(
                        title,
                        style = MaterialTheme.typography.h6,
                        color = VetNutriColors.Primary,
                        fontWeight = FontWeight.Bold
                    )
                    subtitle?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.body2,
                            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
            Divider(
                color = VetNutriColors.Primary.copy(alpha = 0.2f),
                thickness = 1.dp,
                modifier = Modifier.padding(vertical = AppSizes.paddingSmall)
            )
            Box(Modifier.padding(top = AppSizes.paddingMedium)) { content() }
        }
    }
}

/** Encadré d'information. */
@Composable
fun InfoSection(title: String, message: String, modifier: Modifier = Modifier) =
    Encadre(title, message, VetNutriColors.Primary, translate(Settings.FEEDBACK_INFO), delaiMs = 100, modifier)

/** Encadré d'avertissement. */
@Composable
fun WarningSection(title: String, message: String, modifier: Modifier = Modifier) =
    Encadre(title, message, VetNutriColors.Error, translate(Settings.FEEDBACK_WARNING), delaiMs = 200, modifier)

@Composable
private fun Encadre(
    titre: String,
    message: String,
    couleur: Color,
    descriptionIcone: String,
    delaiMs: Int,
    modifier: Modifier
) {
    val apparition by rememberApparition(dureeMs = 400, delaiMs)
    Card(
        modifier = modifier.fillMaxWidth().alpha(apparition),
        backgroundColor = couleur.copy(alpha = 0.1f),
        elevation = 1.dp,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(Modifier.padding(AppSizes.paddingMedium), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.Info,
                contentDescription = descriptionIcone,
                tint = couleur,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(AppSizes.paddingSmall))
            Column {
                Text(
                    titre,
                    style = MaterialTheme.typography.subtitle2,
                    fontWeight = FontWeight.Bold,
                    color = couleur
                )
                Text(
                    message,
                    style = MaterialTheme.typography.body2,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

/** Avancement (0 à 1) de l'apparition d'un composant, lancée à son premier affichage. */
@Composable
private fun rememberApparition(dureeMs: Int, delaiMs: Int = 0): State<Float> {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    return animateFloatAsState(if (visible) 1f else 0f, tween(durationMillis = dureeMs, delayMillis = delaiMs))
}
