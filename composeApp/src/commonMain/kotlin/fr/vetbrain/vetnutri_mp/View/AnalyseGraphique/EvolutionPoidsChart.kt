package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.CaseACocher
import fr.vetbrain.vetnutri_mp.Components.MenuListe
import fr.vetbrain.vetnutri_mp.Components.PoidsAffiche
import fr.vetbrain.vetnutri_mp.Components.TexteReference
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.KoalaPlotExtensions
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import io.github.koalaplot.core.line.AreaBaseline
import io.github.koalaplot.core.line.AreaPlot
import io.github.koalaplot.core.line.LinePlot
import io.github.koalaplot.core.style.AreaStyle
import io.github.koalaplot.core.style.LineStyle
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.xygraph.Point
import io.github.koalaplot.core.xygraph.XYGraphScope

private enum class VuePoids { ENSEMBLE, CONE, CROISSANCE }

/**
 * Poids de l'animal selon son âge, courbes de croissance de son espèce, cône d'évolution attendue et tableau des
 * pesées. [versDocuments] : ouvre le générateur de documents avec ce qui est affiché ; null s'il n'est pas accessible.
 */
@Composable
internal fun EvolutionPoidsChart(
    viewModel: AnimalDetailViewModel,
    cone: ReglageCone,
    onCone: (ReglageCone) -> Unit,
    versDocuments: ((PoidsAffiche) -> Unit)? = null
) {
    val animal by viewModel.animal.collectAsState()
    val naissance = animal?.birthdate
    val pesees = remember(animal) {
        if (naissance == null) emptyList() else animal?.pesees().orEmpty().uneParJour()
    }
    // Vide hors chien et chat : les courbes du chien ne valent pour aucune autre espèce
    val courbes = courbesCroissance(animal?.getEspece() ?: Espece.CHIEN)
    val courbeParDefaut = remember(animal, courbes) {
        val poids = poidsReferenceCourbeCroissance(animal?.consultations.orEmpty(), pesees.lastOrNull()?.poids)
        courbes.getOrNull(indexCourbeCroissanceParDefaut(courbes, animal?.sexe(), poids))
    }
    var courbe by remember(courbeParDefaut) { mutableStateOf(courbeParDefaut) }
    var avecReferences by remember { mutableStateOf(true) }
    var vue by remember { mutableStateOf(VuePoids.ENSEMBLE) }

    val retour = { vue = VuePoids.ENSEMBLE }
    val affiche = animal
    val choisie = courbe
    val depart = cone.depart
    if (vue == VuePoids.CONE && affiche != null && depart != null) {
        ZoomCone(affiche, cone, depart, retour)
        return
    }
    if (vue == VuePoids.CROISSANCE && affiche != null && naissance != null && choisie != null) {
        ZoomCroissance(affiche, naissance, choisie, retour)
        return
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
    ) {
        BarreDuPoids(
            courbes,
            choisie,
            onCourbe = { courbe = it },
            avecReferences,
            onReferences = { avecReferences = it },
            zoomCroissance = naissance != null && choisie != null,
            zoomCone = depart != null,
            onZoom = { vue = it },
            versDocuments = versDocuments?.takeIf { pesees.isNotEmpty() }?.let { ouvrir ->
                {
                    ouvrir(
                        PoidsAffiche(
                            croissance = avecReferences,
                            courbe = choisie?.takeIf { it != courbeParDefaut }?.cle,
                            depart = depart?.date, min = cone.min, max = cone.max, objectif = depart?.objectif
                        )
                    )
                }
            }
        )
        val donnees = remember(naissance, pesees, choisie, cone) {
            preparerPoidsSelonAge(naissance, pesees, choisie, cone)
        }
        GraphCard(
            titre = translate(LocalizationKeys.Graph.WEIGHT_EVOLUTION_TITLE),
            sousTitre = translate(
                if (donnees.enAnnees) LocalizationKeys.Graph.WEIGHT_EVOLUTION_SUBTITLE_YEARS
                else LocalizationKeys.Graph.WEIGHT_EVOLUTION_SUBTITLE_MONTHS
            )
        ) {
            Column {
                GraphiquePoids(donnees, avecReferences)
                choisie?.let { ReferenceCroissance(it) }
            }
        }
        PoidsTableau(pesees, naissance, viewModel, cone, onCone)
    }
}

/** Courbe de croissance, vues agrandies et documents ; passent à la ligne sur un écran étroit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BarreDuPoids(
    courbes: List<CurveP>,
    courbe: CurveP?,
    onCourbe: (CurveP) -> Unit,
    avecReferences: Boolean,
    onReferences: (Boolean) -> Unit,
    zoomCroissance: Boolean,
    zoomCone: Boolean,
    onZoom: (VuePoids) -> Unit,
    versDocuments: (() -> Unit)?
) = FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall, Alignment.CenterHorizontally),
    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
) {
    if (courbe != null) ChoixCourbe(courbes, courbe, onCourbe)
    if (zoomCroissance) BoutonZoom(LocalizationKeys.Graph.ZOOM_GROWTH_PDF) { onZoom(VuePoids.CROISSANCE) }
    if (zoomCone) BoutonZoom(LocalizationKeys.Graph.ZOOM_CONE_REPORT) { onZoom(VuePoids.CONE) }
    if (versDocuments != null) {
        BoutonIllustre(Icons.Default.Description, translate("documents.outil.ouvrir"), onClick = versDocuments)
    }
    if (courbe != null) Row(
        modifier = Modifier.align(Alignment.CenterVertically),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CaseACocher(avecReferences, onReferences)
        Text(translate(LocalizationKeys.Graph.SHOW_REF_CURVES))
    }
}

@Composable
private fun ChoixCourbe(courbes: List<CurveP>, courbe: CurveP, onCourbe: (CurveP) -> Unit) {
    var ouvert by remember { mutableStateOf(false) }
    Box {
        Button(onClick = { ouvert = true }) { Text(translate(courbe.description)) }
        MenuListe(ouvert, onFermer = { ouvert = false }) {
            courbes.forEach {
                DropdownMenuItem(
                    onClick = {
                        ouvert = false
                        onCourbe(it)
                    }
                ) { Text(translate(it.description)) }
            }
        }
    }
}

@Composable
private fun BoutonZoom(libelle: String, onClick: () -> Unit) = Button(
    onClick = onClick,
    colors = ButtonDefaults.buttonColors(backgroundColor = VetNutriColors.Secondary)
) {
    Icon(Icons.Default.ZoomIn, contentDescription = null)
    Spacer(Modifier.width(4.dp))
    Text(translate(libelle))
}

@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
private fun GraphiquePoids(donnees: PoidsSelonAge, avecReferences: Boolean) = GrapheXY(
    xAxisLabels = { GraphFormattingUtils.formatAxisTick(it, donnees.plageX) },
    yAxisLabels = { GraphFormattingUtils.formatAxisTick(it, donnees.plageY) },
    xAxisModel = remember(donnees) { KoalaPlotExtensions.createSmartAxisModel(donnees.plageX) },
    yAxisModel = remember(donnees) { KoalaPlotExtensions.createSmartAxisModel(donnees.plageY) },
    xAxisTitle = translate(
        if (donnees.enAnnees) LocalizationKeys.Graph.AXIS_AGE_YEARS else LocalizationKeys.Graph.AXIS_AGE_MONTHS
    ),
    yAxisTitle = translate(LocalizationKeys.Graph.AXIS_WEIGHT),
    modifier = Modifier.height(LocalHauteurGraphique.current)
) {
    if (avecReferences) donnees.references.forEach { centile ->
        AreaPlot(
            data = centile,
            lineStyle = LineStyle(SolidColor(Color.Gray), strokeWidth = 0.2.dp),
            areaStyle = AreaStyle(SolidColor(Color.Green), alpha = 0.1f),
            areaBaseline = AreaBaseline.HorizontalLine(0f)
        )
    }
    donnees.cone?.let { TracerCone(it, donnees.plageX) }
    TracerPesees(donnees.pesees, 6.dp)
}

/** Cône en tirets : poids visé en noir sur toute la [plageX], bord lent en vert et bord rapide en orange. */
@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
internal fun XYGraphScope<Float, Float>.TracerCone(cone: ConeTrace, plageX: ClosedFloatingPointRange<Float>) {
    @Composable
    fun Tirets(points: List<Point<Float, Float>>, couleur: Color, trait: Dp, tiret: Float) = LinePlot(
        data = points,
        lineStyle = LineStyle(
            SolidColor(couleur),
            strokeWidth = trait,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(tiret, tiret))
        )
    )
    cone.objectif?.let { poids ->
        Tirets(listOf(Point(plageX.start, poids), Point(plageX.endInclusive, poids)), Color.Black, 1.5.dp, 15f)
    }
    Tirets(cone.lent, Color(0xFF4CAF50), 2.dp, 10f)
    Tirets(cone.rapide, Color(0xFFFF5722), 2.dp, 10f)
}

/** Un disque bleu par pesée. */
@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
internal fun XYGraphScope<Float, Float>.TracerPesees(pesees: List<Point<Float, Float>>, taille: Dp) {
    if (pesees.isNotEmpty()) LinePlot(data = pesees, symbol = { Pastille(Color.Blue, taille) })
}

/** Publication d'où viennent les courbes montrées, et pesées qui en donnent le début ; leur DOI s'ouvre d'un clic. */
@Composable
internal fun ReferenceCroissance(courbe: CurveP) = listOf(courbe.biblioRef, courbe.noteDebut()).forEach { texte ->
    TexteReference(
        remember(texte) { BiblioRef(completeRef = texte) },
        modifier = Modifier.fillMaxWidth().padding(top = AppSizes.paddingSmall),
        style = MaterialTheme.typography.caption
    )
}
