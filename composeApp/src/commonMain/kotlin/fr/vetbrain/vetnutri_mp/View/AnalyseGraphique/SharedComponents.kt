package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.Interrupteur
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Carte d'un graphique, sous son titre. */
@Composable
internal fun GraphCard(titre: String, sousTitre: String, content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), elevation = AppSizes.elevationMedium) {
        Column(Modifier.padding(AppSizes.paddingMedium), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                titre,
                style = MaterialTheme.typography.subtitle1,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary
            )
            TexteDiscret(sousTitre)
            Spacer(Modifier.height(AppSizes.paddingMedium))
            content()
        }
    }
}

/** Titre de l'analyse, export et choix du graphique, sur deux colonnes si l'écran est étroit ([isCompact]). */
@Composable
internal fun GraphiqueHeader(
    selectedChart: ChartType,
    onChartSelected: (ChartType) -> Unit,
    isCompact: Boolean,
    onExport: () -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
        Column(Modifier.padding(AppSizes.paddingMedium)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                Icon(Icons.AutoMirrored.Filled.TrendingUp, contentDescription = null, tint = VetNutriColors.Primary)
                Text(
                    translate(LocalizationKeys.Graph.GRAPHIC_ANALYSIS_TITLE),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.h6,
                    fontWeight = FontWeight.Bold,
                    color = VetNutriColors.Primary
                )
                BoutonIllustre(Icons.Default.FileDownload, translate("commun.exporter"), onClick = onExport)
            }
            Spacer(Modifier.height(AppSizes.paddingMedium))
            Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                ChartType.entries.chunked(if (isCompact) 2 else ChartType.entries.size).forEach { ligne ->
                    Row(
                        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
                    ) {
                        ligne.forEach {
                            BoutonGraphique(
                                it, it == selectedChart, { onChartSelected(it) }, Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoutonGraphique(graphique: ChartType, choisi: Boolean, onClick: () -> Unit, modifier: Modifier) = Button(
    onClick = onClick,
    colors = ButtonDefaults.buttonColors(
        backgroundColor = if (choisi) VetNutriColors.Primary else MaterialTheme.colors.surface,
        contentColor = if (choisi) VetNutriColors.OnPrimary else MaterialTheme.colors.onSurface
    ),
    contentPadding = PaddingValues(AppSizes.paddingSmall),
    modifier = modifier
) {
    Text(
        translate(graphique.displayName),
        style = MaterialTheme.typography.caption,
        textAlign = TextAlign.Center
    )
}

/** Carte sous un graphique : [titre], puis contenu. */
@Composable
internal fun CarteSousGraphique(titre: String, contenu: @Composable ColumnScope.() -> Unit) = Card(
    modifier = Modifier.fillMaxWidth(),
    elevation = AppSizes.elevationSmall,
    backgroundColor = MaterialTheme.colors.surface.copy(alpha = 0.8f)
) {
    Column(
        Modifier.padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Text(
            titre,
            style = MaterialTheme.typography.subtitle2,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        contenu()
    }
}

/** Ce que montre le graphique affiché, en une phrase. */
@Composable
internal fun GraphiqueLegend(selectedChart: ChartType) =
    CarteSousGraphique(translate(LocalizationKeys.Graph.LEGEND_INFO_TITLE)) {
        TexteDiscret(
            translate(
                when (selectedChart) {
                    ChartType.EVOLUTION_POIDS -> LocalizationKeys.Graph.LEGEND_INFO_EVOLUTION
                    ChartType.RATIONS_ENERGIE -> LocalizationKeys.Graph.LEGEND_INFO_RATIONS
                    ChartType.DENSITE_RATIONS -> LocalizationKeys.Graph.LEGEND_INFO_DENSITY
                    ChartType.NUTRIMENTS_RATIONS -> LocalizationKeys.Graph.LEGEND_INFO_NUTRIMENTS
                }
            ),
            style = MaterialTheme.typography.body2
        )
    }

/** À la place d'un graphique : ce qui [manque] pour le tracer, et ce qu'il faut faire. */
@Composable
internal fun GraphiqueImpossible(manque: String, conseil: String, modifier: Modifier) =
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            Text(
                manque,
                style = MaterialTheme.typography.body1,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Error
            )
            TexteDiscret(conseil, style = MaterialTheme.typography.body2)
        }
    }

/** À la place d'un graphique, pendant ses calculs. */
@Composable
internal fun GraphiqueEnCalcul(texte: String, style: TextStyle, modifier: Modifier) =
    Box(modifier, contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            CircularProgressIndicator(color = VetNutriColors.Primary)
            TexteDiscret(texte, style = style)
        }
    }

/** Bouton à contour, son [icone] devant le [texte]. */
@Composable
internal fun BoutonIllustre(icone: ImageVector, texte: String, actif: Boolean = true, onClick: () -> Unit) =
    OutlinedButton(onClick = onClick, enabled = actif) {
        Icon(icone, contentDescription = null)
        Spacer(Modifier.width(AppSizes.paddingSmall))
        Text(texte)
    }

/** Choix entre les valeurs pour 1000 kcal et pour 100 g de matière sèche. */
@Composable
internal fun ChoixDeBase(
    matiereSeche: Boolean,
    modifier: Modifier = Modifier.fillMaxWidth(),
    onChoix: (Boolean) -> Unit
) {
    @Composable
    fun Libelle(cle: String, choisi: Boolean) =
        if (choisi) Text(translate(cle), style = MaterialTheme.typography.caption, color = VetNutriColors.Primary)
        else TexteDiscret(translate(cle))

    Row(modifier, Arrangement.Center, Alignment.CenterVertically) {
        Libelle(LocalizationKeys.Chart.TOGGLE_PER_1000_KCAL, !matiereSeche)
        Interrupteur(matiereSeche, onChoix)
        Libelle(LocalizationKeys.Chart.TOGGLE_PER_100G_DM, matiereSeche)
    }
}

/** Choix du nutriment d'un axe dans un [menu], qui reçoit s'il est ouvert et comment le fermer. */
@Composable
internal fun ChoixDAxe(
    libelle: String,
    choisi: String,
    modifier: Modifier = Modifier,
    menu: @Composable (ouvert: Boolean, onFermer: () -> Unit) -> Unit
) {
    var ouvert by remember { mutableStateOf(false) }
    Column(modifier) {
        Text(
            libelle,
            style = MaterialTheme.typography.caption,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        Spacer(Modifier.height(AppSizes.paddingSmall))
        OutlinedButton(onClick = { ouvert = true }, modifier = Modifier.fillMaxWidth()) {
            Text(choisi, style = MaterialTheme.typography.body2)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown, contentDescription = translate(LocalizationKeys.General.EXPAND))
        }
        menu(ouvert) { ouvert = false }
    }
}

/** Disque plein : point d'un nuage ou repère d'une légende. */
@Composable
internal fun Pastille(couleur: Color, taille: Dp) = Canvas(Modifier.size(taille)) { drawCircle(couleur) }

/** Diamètre de [NumeroCercle], pour le placer au-dessus de son point ou de sa barre. */
internal val DIAMETRE_NUMERO = 22.dp

/** Numéro d'un point ou d'une barre, dans un disque blanc cerclé de sa [couleur]. */
@Composable
internal fun NumeroCercle(texte: String, couleur: Color, taille: TextUnit) =
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(DIAMETRE_NUMERO)) {
            drawCircle(Color.White)
            drawCircle(couleur, style = Stroke(2.dp.toPx()))
        }
        Text(
            texte,
            style = MaterialTheme.typography.caption.copy(fontWeight = FontWeight.Bold, fontSize = taille),
            color = couleur
        )
    }

/** Hauteur des zones de tracé, fixée par l'écran qui affiche les graphiques ([hauteurGraphiquePour]). */
internal val LocalHauteurGraphique = compositionLocalOf { 400.dp }

/**
 * Hauteur d'un graphique pour une zone d'affichage donnée : environ 60 % de la hauteur visible
 * (le titre et les options restent à l'écran), sans dépasser la largeur sur un téléphone en
 * portrait, entre 280 et 620 dp.
 */
internal fun hauteurGraphiquePour(largeur: Dp, hauteur: Dp): Dp =
    minOf(hauteur * 0.6f, largeur).coerceIn(280.dp, 620.dp)

/**
 * Zoom et déplacement d'un graphique : glisser à la souris, pincer ou glisser à deux doigts.
 * Un seul doigt n'est pas capturé, pour que la page défile sur un écran tactile.
 */
@Composable
internal fun Modifier.zoomDeplacementGraphique(
    onTransform: (pan: Offset, zoom: Float, taille: IntSize) -> Unit
): Modifier {
    // Le suivi du pointeur ne redémarre pas à chaque recomposition : il appelle l'action la plus récente
    val action by rememberUpdatedState(onTransform)
    return pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
                val event = awaitPointerEvent()
                val souris = event.changes.any { it.type == PointerType.Mouse }
                val doigts = event.changes.count { it.pressed }
                if (souris || doigts >= 2) {
                    val zoom = event.calculateZoom()
                    val pan = event.calculatePan()
                    if (zoom != 1f || pan != Offset.Zero) {
                        action(pan, zoom, size)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
}
