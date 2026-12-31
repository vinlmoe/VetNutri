package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Export.DocumentType
import fr.vetbrain.vetnutri_mp.Export.ExportData
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.RichTextContent
import fr.vetbrain.vetnutri_mp.Export.TextBlock
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.KoalaPlotExtensions
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import fr.vetbrain.vetnutri_mp.Utils.isIosPlatform
import fr.vetbrain.vetnutri_mp.exportPdfDocument
import io.github.koalaplot.core.line.LinePlot
import io.github.koalaplot.core.style.LineStyle
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.xygraph.FloatLinearAxisModel
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** Pesées de l'[animal] dans le cône du [reglage], depuis son [depart] : graphique, données et export en PDF. */
@Composable
internal fun ZoomCone(animal: AnimalEv, reglage: ReglageCone, depart: DepartDuCone, onRetour: () -> Unit) {
    val suivi = remember(animal, reglage) { preparerZoomCone(animal.pesees(), reglage, depart) }
    VueAgrandie(
        onRetour,
        translate(LocalizationKeys.Graph.EXPORT_PDF_FULL),
        exporter = { exporterCone(animal, suivi, depart) }
    ) {
        GraphCard(
            titre = translate(LocalizationKeys.Graph.ZOOM_CONE_TITLE),
            sousTitre = "${translate(LocalizationKeys.Graph.ZOOM_CONE_SUBTITLE)} (${depart.date})"
        ) { GraphiqueParSemaine(suivi, translate(LocalizationKeys.Graph.AXIS_WEEKS), 8.dp) }
        Card(modifier = Modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
            Column(Modifier.padding(AppSizes.paddingMedium)) {
                Text(translate(LocalizationKeys.Graph.PERIOD_DATA_TITLE), fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                suivi.pesees.forEach { LignePesee(it, depart.date) }
            }
        }
    }
}

@Composable
private fun LignePesee(pesee: PeseeAnimal, depart: LocalDate) {
    val style = MaterialTheme.typography.body2
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(pesee.date.enTexte(), style = style)
        Text("${translate(LocalizationKeys.Graph.WEEK_LABEL)} ${pesee.semaineEnTexte(depart)}", style = style)
        Text(
            translate("animalDetail.weightKgFormat", pesee.poidsEnTexte()),
            style = style,
            fontWeight = FontWeight.Bold
        )
    }
    Divider(color = Color.LightGray.copy(alpha = 0.5f))
}

/** Pesées de l'[animal] né le [naissance], devant la [courbe] de croissance : graphique et export en PDF. */
@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
internal fun ZoomCroissance(animal: AnimalEv, naissance: LocalDate, courbe: CurveP, onRetour: () -> Unit) {
    val suivi = remember(animal, courbe) { preparerZoomCroissance(animal.pesees(), naissance, courbe) }
    VueAgrandie(
        onRetour,
        translate(LocalizationKeys.Graph.EXPORT_PDF_GROWTH),
        exporter = { exporterCroissance(animal, suivi, naissance, courbe) }
    ) {
        GraphCard(
            titre = translate(LocalizationKeys.Graph.GROWTH_ZOOM_TITLE),
            sousTitre = translate(LocalizationKeys.Graph.GROWTH_ZOOM_SUBTITLE)
        ) {
            GraphiqueParSemaine(suivi, translate(LocalizationKeys.Graph.AXIS_WEEKS_SINCE_BIRTH), 6.dp)
            ReferenceCroissance(courbe)
        }
    }
}

/** Retour, export en PDF et [contenu] d'une vue agrandie du poids. */
@Composable
private fun VueAgrandie(
    onRetour: () -> Unit,
    texteExport: String,
    exporter: suspend () -> Unit,
    contenu: @Composable () -> Unit
) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
    val scope = rememberCoroutineScope()
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(onClick = onRetour) {
            Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.rotate(90f))
            Text(translate("commun.retour"))
        }
        // iOS : le PDF d'un graphique prendrait trop de mémoire
        if (!isIosPlatform) Button(
            onClick = { scope.launch(AppDispatchers.IO) { exporter() } },
            colors = ButtonDefaults.buttonColors(backgroundColor = VetNutriColors.Secondary)
        ) {
            Icon(Icons.Default.Share, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text(texteExport)
        }
    }
    contenu()
}

@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
private fun GraphiqueParSemaine(suivi: PoidsParSemaine, titreX: String, taillePoint: Dp) = GrapheXY(
    xAxisLabels = { GraphFormattingUtils.formatAxisTick(it, suivi.plageX) },
    yAxisLabels = { GraphFormattingUtils.formatAxisTick(it, suivi.plageY) },
    xAxisModel = remember(suivi) { FloatLinearAxisModel(suivi.plageX, minimumMajorTickIncrement = 2f) },
    yAxisModel = remember(suivi) { KoalaPlotExtensions.createSmartAxisModel(suivi.plageY) },
    xAxisTitle = titreX,
    yAxisTitle = translate(LocalizationKeys.Graph.AXIS_WEIGHT),
    modifier = Modifier.height(LocalHauteurGraphique.current)
) {
    suivi.references.forEach { (nom, points) ->
        val median = nom == MEDIANE
        LinePlot(
            data = points,
            lineStyle = LineStyle(SolidColor(if (median) Color.DarkGray else Color.Gray), if (median) 2.dp else 1.dp)
        )
    }
    suivi.cone?.let { TracerCone(it, suivi.plageX) }
    TracerPesees(suivi.points, taillePoint)
}

private fun PeseeAnimal.semaineEnTexte(debut: LocalDate): String =
    GraphFormattingUtils.formatDecimal(semainesDepuis(debut).toDouble(), 1)

private fun PeseeAnimal.poidsEnTexte(): String = GraphFormattingUtils.formatDecimal(poids, 2)

private suspend fun exporterCone(animal: AnimalEv, suivi: PoidsParSemaine, depart: DepartDuCone) {
    fun rubrique(cle: String, valeur: Any) = "${translate(cle)}${deuxPoints()} $valeur"
    exporterPoids(
        titre = "${translate(LocalizationKeys.Graph.EXPORT_TITLE_WEIGHT_LOSS)} - ${animal.nom}",
        titreGraphique = translate(LocalizationKeys.Graph.SECTION_GRAPH_EVOLUTION),
        svg = svgPoidsParSemaine(suivi, translate(LocalizationKeys.Graph.AXIS_WEEKS)),
        titreDonnees = translate(LocalizationKeys.Graph.SECTION_DETAILED_DATA),
        donnees = listOf(
            TextBlock.Paragraph(
                genUUID(),
                listOfNotNull(
                    rubrique(LocalizationKeys.Graph.DIET_START, depart.date),
                    rubrique(LocalizationKeys.Graph.INITIAL_WEIGHT, "${depart.poids}kg"),
                    depart.objectif?.let { rubrique(LocalizationKeys.Graph.TARGET, "${it}kg") }
                ).joinToString(" | ")
            ),
            TextBlock.TableBlock(
                genUUID(),
                headers = listOf(
                    translate(LocalizationKeys.Graph.HEADER_DATE),
                    translate(LocalizationKeys.Graph.WEEK_LABEL),
                    translate(LocalizationKeys.Graph.HEADER_WEIGHT)
                ),
                rows = suivi.pesees.map {
                    listOf(it.date.enTexte(), it.semaineEnTexte(depart.date), it.poidsEnTexte())
                }
            )
        ),
        fichier = "suivi_poids_${animal.nom}.pdf"
    )
}

private suspend fun exporterCroissance(
    animal: AnimalEv,
    suivi: PoidsParSemaine,
    naissance: LocalDate,
    courbe: CurveP
) = exporterPoids(
    titre = "${translate(LocalizationKeys.Graph.EXPORT_TITLE_GROWTH)} - ${animal.nom}",
    titreGraphique = translate(LocalizationKeys.Graph.SECTION_GROWTH_GRAPH),
    svg = svgPoidsParSemaine(suivi, translate(LocalizationKeys.Graph.AXIS_WEEKS_SINCE_BIRTH)),
    titreDonnees = translate(LocalizationKeys.Graph.SECTION_WEIGHT_DATA),
    donnees = listOf(
        TextBlock.TableBlock(
            genUUID(),
            headers = listOf(
                translate(LocalizationKeys.Graph.HEADER_DATE),
                translate(LocalizationKeys.Graph.AXIS_WEEKS_SINCE_BIRTH),
                translate(LocalizationKeys.Graph.HEADER_SOURCE),
                translate(LocalizationKeys.Graph.HEADER_WEIGHT)
            ),
            rows = suivi.pesees.map {
                listOf(it.date.enTexte(), it.semaineEnTexte(naissance), it.source(), it.poidsEnTexte())
            }
        ),
        TextBlock.Paragraph(genUUID(), courbe.biblioRef),
        TextBlock.Paragraph(genUUID(), courbe.noteDebut())
    ),
    fichier = "croissance_${animal.nom}.pdf"
)

/** PDF en paysage : le graphique seul sur la première page, puis les [donnees]. */
private suspend fun exporterPoids(
    titre: String,
    titreGraphique: String,
    svg: String,
    titreDonnees: String,
    donnees: List<TextBlock>,
    fichier: String
) {
    val graphique = """
        <div style="width: 100%; height: 17cm;">
        $svg
        </div>
        <div style="page-break-after: always;"></div>
    """.trimIndent()
    fun section(titre: String, blocs: List<TextBlock>) = HtmlSection(genUUID(), titre, RichTextContent(blocs))
    exportPdfDocument(
        DocumentType.RATION_ANALYSIS,
        ExportData(
            animal = null,
            ration = null,
            reference = null,
            title = titre,
            htmlSections = listOf(
                section(titreGraphique, listOf(TextBlock.RawHtml(genUUID(), graphique))),
                section(titreDonnees, donnees)
            ),
            isLandscape = true
        ),
        fichier
    )
}
