package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Data.ResultatExploration
import fr.vetbrain.vetnutri_mp.Data.ScenarioExploration
import fr.vetbrain.vetnutri_mp.Data.StatutScenario
import fr.vetbrain.vetnutri_mp.Data.apportCourbeExploration
import fr.vetbrain.vetnutri_mp.Data.formaterQuantite
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.nutrimentsAvecSeuil
import fr.vetbrain.vetnutri_mp.Data.seuilCourbeExploration
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils

/** Nutriments tracés à la fois : au-delà, la page devient trop longue pour comparer leurs courbes. */
private const val NUTRIMENTS_TRACES_MAX = 4

private val couleursAliments = listOf(
    Color(0xFF1565C0), Color(0xFF008577), Color(0xFFAD1457),
    Color(0xFF795548), Color(0xFF6A1B9A), Color(0xFFEF6C00),
    Color(0xFF455A64), Color(0xFF558B2F)
)

private val couleursSeuils = listOf(
    Reflevel.MIN to Color(0xFF1B7837),
    Reflevel.OPTIMIN to Color(0xFF5AAE61),
    Reflevel.OPTIMAX to Color(0xFFEF8A62),
    Reflevel.MAX to Color(0xFFB2182B)
)

/** Courbe d'une exploration : une valeur par scénario, null là où elle s'interrompt. */
internal data class SerieExploration(
    val nom: String,
    val valeurs: List<Double?>,
    val couleur: Color,
    val pointilles: Boolean = false
)

/** Ce qui varie le long d'une courbe, l'autre étant fixé : le coefficient K ou le poids de l'animal. */
private enum class Abscisse(val valeur: (ScenarioExploration) -> Double) {
    K({ it.k }),
    POIDS({ it.poids });

    val nom: String get() = if (this == K) "K" else translate("multiration.poidsKg")
}

/**
 * Courbes d'une exploration pour un référentiel et une combinaison d'aliments au choix : doses des aliments, puis
 * apports et seuils de quelques nutriments, selon K à poids fixé et selon le poids à K fixé.
 */
@Composable
internal fun CourbesMultiration(resultat: ResultatExploration) {
    if (resultat.scenarios.isEmpty()) return
    Card(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        elevation = 0.dp,
        border = BorderStroke(1.dp, VetNutriColors.Filet)
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val references = resultat.configuration.references
            var referenceId by remember(resultat) { mutableStateOf(references.first().uuid) }
            val reference = references.first { it.uuid == referenceId }
            val deLaReference = remember(resultat, referenceId) {
                resultat.scenarios.filter { it.reference.uuid == referenceId }
            }
            val combinaisons = remember(deLaReference) { deLaReference.map { it.combinaison }.distinct() }
            var combinaison by remember(deLaReference) { mutableStateOf(combinaisons.first()) }
            val scenarios = remember(deLaReference, combinaison) {
                deLaReference.filter { it.combinaison == combinaison }
            }
            val poids = remember(scenarios) { scenarios.map { it.poids }.distinct().sorted() }
            val ks = remember(scenarios) { scenarios.map { it.k }.distinct().sorted() }
            var poidsFixe by remember(scenarios) { mutableStateOf(poids.first()) }
            var kFixe by remember(scenarios) { mutableStateOf(ks.first()) }
            DropdownField(
                label = translate("multiration.courbes.referentiel"),
                selectedValue = reference,
                options = references,
                onValueChange = { referenceId = it.uuid },
                valueToString = { it.nom },
                modifier = Modifier.fillMaxWidth()
            )
            DropdownField(
                label = translate("multiration.courbes.combinaison"),
                selectedValue = combinaison,
                options = combinaisons,
                onValueChange = { combinaison = it },
                valueToString = { translate("multiration.courbes.combinaisonN", it.toString()) },
                modifier = Modifier.fillMaxWidth()
            )
            TexteDiscret(
                scenarios.first().ration.alimentMutableList.joinToString(" + ") { it.aliment?.nom ?: "?" },
                style = MaterialTheme.typography.body1.copy(fontSize = 12.sp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val moitie = Modifier.weight(1f)
                ChoixQuantite("multiration.courbes.poidsFixe", poidsFixe, poids, { poidsFixe = it }, moitie)
                ChoixQuantite("multiration.courbes.kFixe", kFixe, ks, { kFixe = it }, moitie)
            }
            val selonK = remember(scenarios, poidsFixe) {
                scenarios.filter { it.poids == poidsFixe }.sortedBy { it.k }
            }
            val selonPoids = remember(scenarios, kFixe) { scenarios.filter { it.k == kFixe }.sortedBy { it.poids } }
            TexteDiscret(
                translate("multiration.courbes.aide"),
                style = MaterialTheme.typography.body1.copy(fontSize = 11.sp)
            )
            CourbeDoses(selonK, Abscisse.K, translate("multiration.courbes.dosesSelonK", formaterQuantite(poidsFixe)))
            CourbeDoses(
                selonPoids,
                Abscisse.POIDS,
                translate("multiration.courbes.dosesSelonPoids", formaterQuantite(kFixe))
            )

            val nutriments = remember(resultat, referenceId) {
                nutrimentsAvecSeuil(reference)
                    .filter { it.label !in resultat.configuration.besoinsIgnores }
                    .sortedBy { nomTraduitNutriment(it) }
            }
            var choisis by remember(nutriments) { mutableStateOf(nutriments.take(NUTRIMENTS_TRACES_MAX)) }
            Text(translate("multiration.courbes.apportsNormes"), style = MaterialTheme.typography.h6)
            Text(translate("multiration.courbes.nutrimentsAide"), fontSize = 12.sp)
            ChoixDesNutriments(nutriments, choisis) { choisis = it }
            choisis.forEach { nutriment ->
                CourbeNutriment(
                    selonK,
                    nutriment,
                    Abscisse.K,
                    translate("multiration.courbes.selonK", formaterQuantite(poidsFixe))
                )
                CourbeNutriment(
                    selonPoids,
                    nutriment,
                    Abscisse.POIDS,
                    translate("multiration.courbes.selonPoids", formaterQuantite(kFixe))
                )
            }
        }
    }
}

@Composable
private fun ChoixQuantite(
    cle: String,
    choisie: Double,
    quantites: List<Double>,
    onChoix: (Double) -> Unit,
    modifier: Modifier
) = DropdownField(
    label = translate(cle),
    selectedValue = choisie,
    options = quantites,
    onValueChange = onChoix,
    valueToString = { formaterQuantite(it) },
    modifier = modifier
)

/** Nutriments tracés, qu'un clic retire, et menu pour en ajouter tant que [NUTRIMENTS_TRACES_MAX] n'est pas atteint. */
@Composable
private fun ChoixDesNutriments(nutriments: List<Nutrient>, choisis: List<Nutrient>, onChoix: (List<Nutrient>) -> Unit) {
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        choisis.forEach { nutriment ->
            OutlinedButton(
                onClick = { onChoix(choisis - nutriment) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
            ) { Text("${nomTraduitNutriment(nutriment)}  ✕", fontSize = 12.sp) }
        }
    }
    val disponibles = nutriments - choisis.toSet()
    if (choisis.size < NUTRIMENTS_TRACES_MAX && disponibles.isNotEmpty()) {
        DropdownField<Nutrient>(
            label = translate("multiration.courbes.ajouterNutriment"),
            selectedValue = null,
            options = disponibles,
            onValueChange = { onChoix(choisis + it) },
            valueToString = { nomTraduitNutriment(it) },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Dose de chaque aliment (g) dans chaque scénario ; null là où l'exploration n'a pas trouvé de ration. */
internal fun seriesDesDoses(scenarios: List<ScenarioExploration>): List<SerieExploration> {
    val aliments = scenarios.flatMap { it.ration.alimentMutableList }.mapNotNull { it.aliment }.distinctBy { it.uuid }
    return aliments.mapIndexed { rang, aliment ->
        SerieExploration(
            aliment.nom ?: aliment.uuid,
            scenarios.map { scenario ->
                if (scenario.statut == StatutScenario.NON_CALCULABLE || scenario.statut == StatutScenario.CIBLE_ABSENTE)
                    null
                else scenario.ration.alimentMutableList.filter { it.aliment?.uuid == aliment.uuid }
                    .sumOf { it.quantite }
            },
            couleursAliments[rang % couleursAliments.size]
        )
    }
}

/**
 * Apport d'un nutriment et ses seuils connus dans chaque scénario. Un apport incomplet reste tracé : c'est ce que les
 * aliments renseignés apportent (oméga 6 donnés par un seul ingrédient), pas une absence de valeur.
 */
internal fun seriesDuNutriment(
    scenarios: List<ScenarioExploration>,
    nutriment: Nutrient,
    couleurApport: Color
): List<SerieExploration> {
    val apport = SerieExploration(
        translate("multiration.courbes.apportConnu"),
        scenarios.map { apportCourbeExploration(it, nutriment) },
        couleurApport
    )
    return listOf(apport) + couleursSeuils.mapNotNull { (niveau, couleur) ->
        val seuils = scenarios.map { seuilCourbeExploration(it, nutriment, niveau) }
        if (seuils.all { it == null }) null
        else SerieExploration(translate("multiration.niveau.${niveau.name}"), seuils, couleur, pointilles = true)
    }
}

@Composable
private fun CourbeDoses(scenarios: List<ScenarioExploration>, abscisse: Abscisse, titre: String) = GraphiqueExploration(
    titre,
    translate("multiration.courbes.dose"),
    remember(scenarios) { scenarios.map(abscisse.valeur) },
    abscisse.nom,
    remember(scenarios) { seriesDesDoses(scenarios) }
)

@Composable
private fun CourbeNutriment(
    scenarios: List<ScenarioExploration>,
    nutriment: Nutrient,
    abscisse: Abscisse,
    titre: String
) {
    val couleurApport = MaterialTheme.colors.onSurface
    GraphiqueExploration(
        "${nomTraduitNutriment(nutriment)} — $titre",
        scenarios.firstNotNullOfOrNull { it.valeursNutritionnelles[nutriment.label] }?.unite?.symbole.orEmpty(),
        remember(scenarios) { scenarios.map(abscisse.valeur) },
        abscisse.nom,
        remember(scenarios, nutriment, couleurApport) { seriesDuNutriment(scenarios, nutriment, couleurApport) }
    )
}

/** Courbes des [series] depuis zéro, en [unite], aux abscisses [xs] de l'axe [axe], et leur légende. */
@Composable
private fun GraphiqueExploration(
    titre: String,
    unite: String,
    xs: List<Double>,
    axe: String,
    series: List<SerieExploration>
) {
    Text(
        titre,
        style = MaterialTheme.typography.subtitle1,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 16.dp)
    )
    val maximum = remember(series) {
        series.flatMap { it.valeurs }.filterNotNull().filter { it.isFinite() }.maxOrNull()
    }
    if (maximum == null) {
        Petit(translate("multiration.courbes.aucuneDonnee"), 12.sp)
        return
    }
    val yMax = maximum.coerceAtLeast(0.001) * 1.08
    val xMin = xs.min()
    val xMax = xs.max()
    Petit(unite)
    Row(Modifier.fillMaxWidth().height(210.dp)) {
        Column(Modifier.width(64.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
            (4 downTo 0).forEach { Petit(TextUtils.formatQuantite(yMax * it / 4), 10.sp) }
        }
        Canvas(Modifier.weight(1f).fillMaxHeight().padding(vertical = 7.dp, horizontal = 5.dp)) {
            fun point(rang: Int, y: Double) = Offset(
                if (xMax == xMin) size.width / 2 else ((xs[rang] - xMin) / (xMax - xMin) * size.width).toFloat(),
                ((1 - y / yMax) * size.height).toFloat()
            )
            for (rang in 0..4) {
                val y = size.height * rang / 4
                drawLine(Color.LightGray, Offset(0f, y), Offset(size.width, y))
            }
            series.forEach { serie ->
                val tirets = if (serie.pointilles) PathEffect.dashPathEffect(floatArrayOf(8f, 6f)) else null
                var precedent: Offset? = null
                serie.valeurs.forEachIndexed { rang, valeur ->
                    val place = valeur?.takeIf { it.isFinite() }?.let { point(rang, it) }
                    if (place != null) {
                        precedent?.let { drawLine(serie.couleur, it, place, 2.dp.toPx(), pathEffect = tirets) }
                        drawCircle(serie.couleur, 3.dp.toPx(), place)
                    }
                    precedent = place
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 64.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        if (xMin == xMax) {
            Petit("$axe${deuxPoints()} ${TextUtils.formatQuantite(xMin)} ${translate("multiration.courbes.unPoint")}")
        } else (0..4).forEach { Petit(TextUtils.formatQuantite(xMin + (xMax - xMin) * it / 4), 10.sp) }
    }
    if (xMin != xMax) Petit(axe)
    series.forEach { serie ->
        Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Box(Modifier.padding(top = 4.dp).size(10.dp).background(serie.couleur))
            Petit(serie.nom + if (serie.pointilles) " ${translate("multiration.courbes.pointilles")}" else "")
        }
    }
}

@Composable
private fun Petit(texte: String, taille: TextUnit = 11.sp) = Text(texte, fontSize = taille)
