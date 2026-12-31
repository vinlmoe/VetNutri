package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.TooltipBubble
import fr.vetbrain.vetnutri_mp.Data.StatistiquesBoite
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.GrapheXY
import io.github.koalaplot.core.bar.DefaultBar
import io.github.koalaplot.core.bar.VerticalBarPlot
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.xygraph.CategoryAxisModel
import io.github.koalaplot.core.xygraph.FloatLinearAxisModel
import kotlin.math.roundToInt

/** Rations tracées dans une même boîte à moustaches. */
internal data class GroupeCompare(val libelle: String, val couleur: Color, val rations: List<RationMesuree>)

@Composable
private fun RienATracer() {
    Text(
        translate("auto.view.crossconsultationresultsview.aucune_donnee_a_tracer_selectionnez_des_rations"),
        style = MaterialTheme.typography.body2,
        modifier = Modifier.padding(horizontal = AppSizes.paddingMedium)
    )
}

/** Une barre par ration ; un clic montre le détail de la ration. */
@Composable
@OptIn(ExperimentalKoalaPlotApi::class)
internal fun BarresParRation(rations: List<RationMesuree>, mesure: MesureCroisee, modifier: Modifier = Modifier) {
    if (rations.isEmpty()) {
        RienATracer()
        return
    }
    // Le nom de l'animal distingue les rations (souvent toutes nommées « Ration » ou « Croquettes »)
    val categories = remember(rations) { rations.mapIndexed { i, r -> "${i + 1}. ${r.ration.animalName}" } }
    val valeurs = remember(rations) { rations.map { it.valeur } }
    val maxY = valeurs.max().let { if (it <= 0f) 1f else it * 1.2f }
    var choisie by remember { mutableStateOf<Int?>(null) }
    Box(modifier = modifier.padding(horizontal = AppSizes.paddingMedium)) {
        GrapheXY(
            yAxisLabels = { GraphFormattingUtils.formatAxisTick(it, 0f..maxY) },
            xAxisModel = CategoryAxisModel(categories),
            yAxisModel = FloatLinearAxisModel(0f..maxY),
            yAxisTitle = mesure.titre,
            modifier = Modifier.fillMaxSize()
        ) {
            VerticalBarPlot(
                xData = categories,
                yData = valeurs,
                bar = { index, _, _ ->
                    val mesuree = rations[index]
                    Box(Modifier.fillMaxSize().clickable { choisie = index.takeIf { it != choisie } }) {
                        DefaultBar(
                            brush = SolidColor(mesuree.ration.couleur), modifier = Modifier.fillMaxSize()
                        )
                        if (choisie == index) {
                            TooltipBubble(text = mesure.infobulle(mesuree), onDismiss = { choisie = null })
                        }
                    }
                }
            )
        }
    }
}

private const val GRADUATIONS = 5
private val MARGE_HAUTE = 12.dp
private val MARGE_BASSE = 24.dp
private val MARGE_COTES = 12.dp

/** Côté de la zone cliquable d'un point, plus grande que son disque. */
private val ZONE_POINT = 16.dp

/** Échelle verticale des boîtes : de la plus petite à la plus grande valeur. */
private class Echelle(val minimum: Float, maximum: Float) {
    val etendue: Float = (maximum - minimum).let { if (it == 0f) 1f else it }

    /** De haut en bas. */
    val graduations: List<Float> = List(GRADUATIONS) { i -> minimum + etendue * (1f - i.toFloat() / (GRADUATIONS - 1)) }
}

/** Place des valeurs et des groupes dans un cadre de [largeur] × [hauteur] pixels. */
private class Repere(densite: Density, largeur: Float, hauteur: Float, private val echelle: Echelle, groupes: Int) {
    val haut = with(densite) { MARGE_HAUTE.toPx() }
    val gauche = with(densite) { MARGE_COTES.toPx() }
    val hauteurTracee = hauteur - haut - with(densite) { MARGE_BASSE.toPx() }
    val largeurTracee = largeur - gauche * 2
    private val placeDUnGroupe = largeurTracee / groupes
    val largeurBoite = placeDUnGroupe * 0.4f

    fun y(valeur: Float): Float = haut + hauteurTracee * (1f - (valeur - echelle.minimum) / echelle.etendue)
    fun centre(groupe: Int): Float = gauche + placeDUnGroupe * (groupe + 0.5f)
}

/** Boîtes à moustaches (du minimum au maximum) des rations de chaque groupe, avec leurs points ([points]). */
@Composable
internal fun BoitesComparees(
    groupes: List<GroupeCompare>,
    points: Boolean,
    mesure: MesureCroisee,
    modifier: Modifier = Modifier
) {
    val boites = remember(groupes) {
        groupes.map { g -> StatistiquesBoite.de(g.rations.map { it.valeur.toDouble() }) }
    }
    val tracees = boites.filterNotNull()
    if (tracees.isEmpty()) {
        RienATracer()
        return
    }
    val echelle = Echelle(tracees.minOf { it.minimum }.toFloat(), tracees.maxOf { it.maximum }.toFloat())

    Row(modifier = modifier.padding(horizontal = AppSizes.paddingMedium)) {
        Column(
            modifier = Modifier.width(52.dp).fillMaxHeight().padding(top = MARGE_HAUTE, bottom = MARGE_BASSE),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            echelle.graduations.forEach {
                Text(nombreCourt(it.toDouble(), 1), style = MaterialTheme.typography.caption, color = Color.Gray)
            }
        }
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val repere = Repere(this, size.width, size.height, echelle, groupes.size)
                echelle.graduations.forEach { valeur ->
                    val y = repere.y(valeur)
                    drawLine(
                        Color.LightGray.copy(alpha = 0.35f),
                        Offset(repere.gauche, y), Offset(repere.gauche + repere.largeurTracee, y), strokeWidth = 1f
                    )
                }
                boites.forEachIndexed { i, boite ->
                    if (boite != null) dessinerBoite(boite, groupes[i].couleur, repere, repere.centre(i))
                }
            }
            if (points) PointsDesRations(groupes, mesure, echelle)
        }
    }
    LegendeGroupes(groupes)
}

private fun DrawScope.dessinerBoite(boite: StatistiquesBoite, couleur: Color, repere: Repere, centre: Float) {
    fun y(valeur: Double) = repere.y(valeur.toFloat())
    fun trait(y: Float, demiLargeur: Float) =
        drawLine(couleur, Offset(centre - demiLargeur, y), Offset(centre + demiLargeur, y), strokeWidth = 2f)

    drawLine(couleur, Offset(centre, y(boite.minimum)), Offset(centre, y(boite.maximum)), strokeWidth = 2f)
    trait(y(boite.minimum), repere.largeurBoite / 3f)
    trait(y(boite.maximum), repere.largeurBoite / 3f)
    val coin = Offset(centre - repere.largeurBoite / 2f, y(boite.q3))
    val taille = Size(repere.largeurBoite, y(boite.q1) - y(boite.q3))
    drawRect(couleur.copy(alpha = 0.2f), coin, taille)
    drawRect(couleur, coin, taille, style = Stroke(width = 2f))
    trait(y(boite.mediane), repere.largeurBoite / 2f)
}

/** Points des rations, étalés autour de l'axe de leur boîte pour ne pas se recouvrir. */
@Composable
private fun PointsDesRations(groupes: List<GroupeCompare>, mesure: MesureCroisee, echelle: Echelle) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val densite = LocalDensity.current
        val repere = with(densite) { Repere(this, maxWidth.toPx(), maxHeight.toPx(), echelle, groupes.size) }
        val nombre = groupes.sumOf { it.rations.size }
        val taille = if (nombre > 30) 6.dp else 8.dp
        val rayon = with(densite) { (taille / 2f).toPx() }
        val demiZone = with(densite) { (ZONE_POINT / 2f).toPx() }
        val etalement = (repere.largeurBoite * 0.35f / (nombre / 20f).coerceAtLeast(1f))
            .coerceAtMost(with(densite) { 24.dp.toPx() })

        groupes.forEachIndexed { i, groupe ->
            val ordonnees = remember(groupe) { groupe.rations.sortedBy { it.ration.rationId } }
            val pas = if (ordonnees.size <= 1) 0f else 2f * etalement / (ordonnees.size - 1)
            ordonnees.forEachIndexed { rang, mesuree ->
                val decalage = if (ordonnees.size <= 1) 0f else pas * rang - etalement
                val x = (repere.centre(i) + decalage)
                    .coerceIn(repere.gauche + rayon, repere.gauche + repere.largeurTracee - rayon)
                val y = repere.y(mesuree.valeur)
                    .coerceIn(repere.haut + rayon, repere.haut + repere.hauteurTracee - rayon)
                PointDeRation(
                    infobulle = { mesure.infobulle(mesuree) },
                    couleur = groupe.couleur.copy(alpha = if (nombre > 50) 0.7f else 1f),
                    taille = taille,
                    modifier = Modifier.offset {
                        IntOffset((x - demiZone).roundToInt(), (y - demiZone).roundToInt())
                    }
                )
            }
        }
    }
}

@Composable
private fun PointDeRation(infobulle: () -> String, couleur: Color, taille: Dp, modifier: Modifier) {
    var ouverte by remember { mutableStateOf(false) }
    Box(modifier.size(ZONE_POINT).clickable { ouverte = !ouverte }) {
        Canvas(modifier = Modifier.matchParentSize()) { drawCircle(couleur, radius = (taille / 2f).toPx()) }
        if (ouverte) TooltipBubble(text = infobulle(), onDismiss = { ouverte = false })
    }
}

@Composable
private fun LegendeGroupes(groupes: List<GroupeCompare>) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSizes.paddingMedium),
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall, Alignment.CenterHorizontally)
    ) {
        groupes.forEach { groupe ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Canvas(modifier = Modifier.size(10.dp)) { drawRect(color = groupe.couleur) }
                Spacer(modifier = Modifier.width(6.dp))
                Text(groupe.libelle, style = MaterialTheme.typography.caption)
            }
        }
    }
}
