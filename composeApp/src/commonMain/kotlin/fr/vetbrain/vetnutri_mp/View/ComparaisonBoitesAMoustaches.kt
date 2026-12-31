package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.EquationsMemorisees
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.StatistiquesBoite
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Export.ComparaisonExportee
import fr.vetbrain.vetnutri_mp.Export.GroupeExporte
import fr.vetbrain.vetnutri_mp.Export.LibellesStatistiques
import fr.vetbrain.vetnutri_mp.Export.MesureStatistiques
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.enFrancais
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.BoutonIllustre
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.langueLatex
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlinx.coroutines.withContext

private val couleurGroupeA = VetNutriColors.Primary
private val couleurGroupeB = Color(0xFFE65100)

/**
 * Une carte de boîtes à moustaches : statistiques des groupes A et B (null = aucune valeur). [cleNutriment] est la
 * clé ([NUTRIMENT_OPTIONS]) d'un nutriment ajouté par l'utilisateur, null pour les mesures proposées d'office.
 */
internal data class MesureBoites(
    val titre: String,
    val unite: String,
    val statsA: StatistiquesBoite?,
    val statsB: StatistiquesBoite?,
    val cleNutriment: String? = null
) {
    val titreComplet: String get() = if (unite.isEmpty()) titre else "$titre ($unite)"

    val groupes: List<GroupeBoite>
        get() = listOf(GroupeBoite("A", statsA, couleurGroupeA), GroupeBoite("B", statsB, couleurGroupeB))
}

/** Boîte d'un groupe, sa lettre et sa couleur. */
internal class GroupeBoite(val lettre: String, val stats: StatistiquesBoite?, val couleur: Color)

/** Noms affichés des groupes, avec leur nombre d'aliments ([libelleGroupe]). */
internal data class NomsDesGroupes(val a: String, val b: String)

/** Valeurs d'un nutriment ajouté pour les aliments des groupes A et B (non renseignées exclues). */
internal data class ValeursGroupes(val groupeA: List<Double>, val groupeB: List<Double>)

/** Nutriment proposé d'office calculé comme les nutriments ajoutés (absent d'[AlimentAnalyseData]). */
internal const val CLE_ENA = "ena"

/** Nutriments déjà comparés par les mesures proposées d'office : pas proposés à l'ajout. */
private val CLES_PROPOSEES = setOf("proteine", "lipide", CLE_ENA, "phosphore", "calcium")

/**
 * Mesures comparées : celles proposées d'office (masquées quand aucun aliment n'en a), puis les nutriments ajoutés,
 * dans l'ordre d'ajout (toujours affichés, pour pouvoir les retirer).
 */
internal fun mesuresBoites(
    groupeA: List<AlimentAnalyseData>,
    groupeB: List<AlimentAnalyseData>,
    useDryMatterPer100g: Boolean,
    nutrimentsAjoutes: List<String>,
    valeursAjoutees: Map<String, ValeursGroupes>
): List<MesureBoites> {
    val base = baseAliments(useDryMatterPer100g)
    // 0 pour la densité, P et Ca : composition non renseignée, pas une vraie valeur
    fun positif(v: Double) = v.takeIf { it > 0 }
    fun mesure(cleTitre: String, unite: String, valeur: (AlimentAnalyseData) -> Double?) = MesureBoites(
        translate(cleTitre),
        unite,
        StatistiquesBoite.de(groupeA.mapNotNull(valeur)),
        StatistiquesBoite.de(groupeB.mapNotNull(valeur))
    )
    fun ajoutee(cle: String, titre: String, unite: String, cleNutriment: String?): MesureBoites {
        val valeurs = valeursAjoutees[cle]
        return MesureBoites(
            titre,
            unite,
            valeurs?.let { StatistiquesBoite.de(it.groupeA) },
            valeurs?.let { StatistiquesBoite.de(it.groupeB) },
            cleNutriment
        )
    }
    val deBase = listOf(
        mesure("graph.comparaison.density", uniteDeDensite(useDryMatterPer100g)) { positif(it.densiteEnergetique) },
        mesure("graph.comparaison.protein", "g$base") { it.proteinePer1000Kcal },
        mesure("graph.comparaison.fat", "g$base") { it.lipidePer1000Kcal },
        ajoutee(CLE_ENA, translate("graph.comparaison.nfe"), "g$base", cleNutriment = null),
        mesure("graph.comparaison.phosphorus", "g$base") { positif(it.phosphorePer1000Kcal) },
        mesure("graph.comparaison.calcium", "g$base") { positif(it.calciumPer1000Kcal) },
        mesure("graph.comparaison.caP", "") { aliment ->
            positif(aliment.phosphorePer1000Kcal)?.let { p -> positif(aliment.calciumPer1000Kcal)?.div(p) }
        }
    ).filter { it.statsA != null || it.statsB != null }
    val ajoutees = nutrimentsAjoutes.mapNotNull { cle ->
        NUTRIMENT_OPTIONS.find { it.key == cle }
            ?.let { ajoutee(cle, it.displayName, uniteLisible(it.unit) + base, cleNutriment = cle) }
    }
    return deBase + ajoutees
}

/**
 * Nutriments qu'on peut ajouter aux boîtes : renseignés pour au moins un aliment des deux groupes (les nutriments
 * principaux, calculables par les équations du référentiel, toujours), hors mesures proposées d'office.
 */
internal fun nutrimentsAjoutables(groupes: List<AlimentAnalyseData>): List<NutrimentOption> =
    NUTRIMENT_OPTIONS.filter { option ->
        val nutriment = option.nutriment
        nutriment != null && option.key !in CLES_PROPOSEES &&
            (nutriment is NutrientMain || groupes.any { (it.aliment.getNutrient(nutriment) ?: 0.0) > 0 })
    }

/**
 * Valeurs (/1000 kcal ou /100 g MS, comme les mesures de base) des nutriments [cles] pour chaque aliment des deux
 * groupes, hors du fil de l'interface ; 0 = non renseigné, exclu.
 */
internal suspend fun valeursNutrimentsGroupes(
    cles: List<String>,
    groupeA: List<AlimentAnalyseData>,
    groupeB: List<AlimentAnalyseData>,
    referenceEv: ReferenceEv?,
    equations: EquationSource,
    useDryMatterPer100g: Boolean
): Map<String, ValeursGroupes> {
    val memorisees = EquationsMemorisees(equations)
    return withContext(AppDispatchers.Default) {
        suspend fun valeurs(groupe: List<AlimentAnalyseData>, cle: String) =
            groupe.valeursDe(cle, referenceEv, memorisees, useDryMatterPer100g).filter { it.isFinite() && it > 0 }
        cles.associateWith { cle -> ValeursGroupes(valeurs(groupeA, cle), valeurs(groupeB, cle)) }
    }
}

/** Comparaison exportée avec les graphiques des aliments : statistiques et aliments des groupes. */
internal fun comparaisonPourExport(
    mesures: List<MesureBoites>,
    groupeA: List<AlimentAnalyseData>,
    groupeB: List<AlimentAnalyseData>,
    noms: NomsDesGroupes
): ComparaisonExportee {
    fun groupe(libelle: String, aliments: List<AlimentAnalyseData>) =
        GroupeExporte(libelle, aliments.map { it.aliment.nom.orEmpty() to it.aliment.brand.orEmpty() })
    return ComparaisonExportee(
        mesures = mesures.map { MesureStatistiques(it.titreComplet, it.statsA, it.statsB) },
        groupeA = groupe(noms.a, groupeA),
        groupeB = groupe(noms.b, groupeB)
    )
}

/**
 * Comparaison du groupe A (aliments analysés) et du groupe B par des boîtes à moustaches, une carte par mesure, sur
 * une échelle commune aux deux groupes. « Ajouter un nutriment » ajoute une carte par nutriment choisi, autant qu'il
 * y a de nutriments renseignés ; la croix d'une carte ajoutée la retire. [zoneCapturee] s'applique aux boîtes,
 * que l'export enregistre en image.
 */
@Composable
internal fun ComparaisonBoitesAMoustaches(
    mesures: List<MesureBoites>,
    noms: NomsDesGroupes,
    groupeBVide: Boolean,
    nutrimentsDisponibles: List<NutrimentOption>,
    nutrimentsAjoutes: List<String>,
    onNutriments: (List<String>) -> Unit,
    zoneCapturee: Modifier,
    modifier: Modifier = Modifier
) = Column(modifier, verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
    Text(
        translate("graph.comparaison.title"),
        style = MaterialTheme.typography.h6,
        fontWeight = FontWeight.Bold,
        color = VetNutriColors.Primary
    )
    if (!groupeBVide) Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        SelecteurNutrimentAjoute(nutrimentsDisponibles.filter { it.key !in nutrimentsAjoutes }) {
            onNutriments(nutrimentsAjoutes + it)
        }
        if (nutrimentsAjoutes.isNotEmpty()) {
            BoutonTexte(translate("graph.comparaison.removeAll"), onClick = { onNutriments(emptyList()) })
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth().then(zoneCapturee),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Text(translate("graph.comparaison.subtitle"), style = MaterialTheme.typography.caption)
        Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
            PastilleGroupe(couleurGroupeA, noms.a)
            PastilleGroupe(couleurGroupeB, noms.b)
        }
        if (groupeBVide) TexteDiscret(
            translate("graph.comparaison.empty"), style = MaterialTheme.typography.body2
        ) else CartesDesMesures(mesures) { onNutriments(nutrimentsAjoutes - it) }
    }
}

/** Cartes sur deux colonnes si la largeur le permet. */
@Composable
private fun CartesDesMesures(mesures: List<MesureBoites>, onRetirer: (String) -> Unit) =
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val colonnes = if (maxWidth >= 900.dp) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            mesures.chunked(colonnes).forEach { ligne ->
                Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                    ligne.forEach { CarteMesure(it, onRetirer, Modifier.weight(1f)) }
                    // Dernière ligne incomplète : garder la largeur des cartes
                    repeat(colonnes - ligne.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

/** Bouton « Ajouter un nutriment » et liste des nutriments pas encore comparés. */
@Composable
private fun SelecteurNutrimentAjoute(options: List<NutrimentOption>, onChoisi: (String) -> Unit) {
    var ouvert by remember { mutableStateOf(false) }
    Box {
        BoutonIllustre(Icons.Default.Add, translate("graph.comparaison.addNutrient"), options.isNotEmpty()) {
            ouvert = true
        }
        MenuNutriments(ouvert, onDismiss = { ouvert = false }, options, onChoisi = { onChoisi(it.key) })
    }
}

/** Libellés du tableau des statistiques dans la langue de l'interface. */
internal fun libellesStatistiques(): LibellesStatistiques = LibellesStatistiques(
    statistiques = translate("graph.stats.title"),
    mesure = translate("graph.stats.measure"),
    groupe = translate("graph.stats.group"),
    moyenne = translate("graph.stats.mean"),
    ecartType = translate("graph.stats.sd"),
    minimum = translate("graph.stats.min"),
    mediane = translate("graph.stats.median"),
    maximum = translate("graph.stats.max"),
    aliments = translate("graph.stats.foods"),
    aliment = translate("graph.export.doc.food"),
    marque = translate("graph.export.doc.brand"),
    virguleDecimale = enFrancais(),
    langueLatex = langueLatex
)

/**
 * Libellé d'un groupe : « Groupe A (32) », ou « A — Croquettes rénales (32) » quand il a un nom (la lettre reste
 * celle des lignes des boîtes).
 */
internal fun libelleGroupe(lettre: String, nom: String, nombre: Int): String =
    if (nom.isBlank()) translate(if (lettre == "A") "graph.groupe.a" else "graph.groupe.b", nombre.toString())
    else "$lettre — ${nom.trim()} ($nombre)"

@Composable
private fun PastilleGroupe(couleur: Color, libelle: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Canvas(Modifier.size(12.dp)) { drawRect(couleur) }
    Spacer(Modifier.width(AppSizes.paddingSmall))
    Text(libelle, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Bold)
}

/** Boîtes d'une mesure sur une échelle commune, puis médiane, moyenne et effectif de chaque groupe. */
@Composable
private fun CarteMesure(mesure: MesureBoites, onRetirer: (String) -> Unit, modifier: Modifier) =
    Card(modifier = modifier, elevation = AppSizes.elevationSmall) {
        Column(Modifier.padding(AppSizes.paddingMedium)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    mesure.titreComplet,
                    style = MaterialTheme.typography.subtitle2,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                mesure.cleNutriment?.let { cle ->
                    val retirer = translate("graph.comparaison.removeNutrient")
                    IconButtonWithTooltip(
                        Icons.Default.Close,
                        contentDescription = retirer,
                        tooltip = retirer,
                        onClick = { onRetirer(cle) },
                        modifier = Modifier.size(28.dp),
                        iconModifier = Modifier.size(18.dp)
                    )
                }
            }
            val graduations = remember(mesure) {
                mesure.groupes.mapNotNull { it.stats }.takeIf { it.isNotEmpty() }
                    ?.let { stats -> graduations(stats.minOf { it.minimum }, stats.maxOf { it.maximum }) }
            }
            if (graduations == null) {
                Text("—", style = MaterialTheme.typography.body2)
                return@Column
            }
            val echelle = graduations.first()..graduations.last()
            BoitesSurEchelle(mesure.groupes, echelle, graduations)
            mesure.groupes.forEach { groupe ->
                val resume = groupe.stats?.let {
                    translate(
                        "graph.comparaison.summary",
                        formater(it.mediane, echelle), formater(it.moyenne, echelle), it.n.toString()
                    )
                } ?: "—"
                Text(
                    "${groupe.lettre}${deuxPoints()} $resume",
                    style = MaterialTheme.typography.caption,
                    color = groupe.couleur
                )
            }
        }
    }

@Composable
private fun BoitesSurEchelle(
    groupes: List<GroupeBoite>,
    echelle: ClosedFloatingPointRange<Double>,
    graduations: List<Double>
) {
    val mesureur = rememberTextMeasurer()
    val styleGraduation = MaterialTheme.typography.caption.copy(fontSize = 10.sp, color = couleurDiscrete())
    val styleGroupe = MaterialTheme.typography.caption.copy(fontWeight = FontWeight.Bold)
    val grille = MaterialTheme.colors.onSurface.copy(alpha = 0.12f)
    Canvas(Modifier.fillMaxWidth().height(96.dp)) {
        val marge = 20.dp.toPx()
        val largeur = size.width - marge - 8.dp.toPx()
        val hauteurLigne = 30.dp.toPx()
        fun x(v: Double): Float =
            marge + ((v - echelle.start) / (echelle.endInclusive - echelle.start)).toFloat() * largeur

        graduations.forEach { graduation ->
            val abscisse = x(graduation)
            drawLine(grille, Offset(abscisse, 0f), Offset(abscisse, hauteurLigne * 2), strokeWidth = 1f)
            val texte = mesureur.measure(formater(graduation, echelle), styleGraduation)
            drawText(
                texte,
                topLeft = Offset(
                    (abscisse - texte.size.width / 2f).coerceIn(0f, size.width - texte.size.width),
                    hauteurLigne * 2 + 4.dp.toPx()
                )
            )
        }
        groupes.forEachIndexed { rang, groupe ->
            val centre = hauteurLigne * rang + hauteurLigne / 2
            val lettre = mesureur.measure(groupe.lettre, styleGroupe.copy(color = groupe.couleur))
            drawText(lettre, topLeft = Offset(0f, centre - lettre.size.height / 2f))
            groupe.stats?.let { dessinerBoite(it, groupe.couleur, centre, demi = hauteurLigne * 0.32f, ::x) }
        }
    }
}

/** Boîte de demi-hauteur [demi] sur la ligne [centre] ; [x] place une valeur sur l'échelle. */
private fun DrawScope.dessinerBoite(
    stats: StatistiquesBoite,
    couleur: Color,
    centre: Float,
    demi: Float,
    x: (Double) -> Float
) {
    val trait = 1.5.dp.toPx()
    fun moustache(quartile: Double, bout: Double) {
        drawLine(couleur, Offset(x(quartile), centre), Offset(x(bout), centre), trait)
        drawLine(couleur, Offset(x(bout), centre - demi / 2), Offset(x(bout), centre + demi / 2), trait)
    }
    moustache(stats.q1, stats.moustacheBasse)
    moustache(stats.q3, stats.moustacheHaute)
    val coin = Offset(x(stats.q1), centre - demi)
    val boite = Size((x(stats.q3) - coin.x).coerceAtLeast(1f), demi * 2)
    drawRect(couleur.copy(alpha = 0.22f), coin, boite)
    drawRect(couleur, coin, boite, style = Stroke(trait))
    val mediane = x(stats.mediane)
    drawLine(couleur, Offset(mediane, centre - demi), Offset(mediane, centre + demi), 3.dp.toPx())
    // Moyenne : losange blanc cerclé
    val moyenne = x(stats.moyenne)
    val rayon = 5.dp.toPx()
    val losange = Path().apply {
        moveTo(moyenne, centre - rayon)
        lineTo(moyenne + rayon, centre)
        lineTo(moyenne, centre + rayon)
        lineTo(moyenne - rayon, centre)
        close()
    }
    drawPath(losange, Color.White)
    drawPath(losange, couleur, style = Stroke(trait))
    stats.isolees.forEach { drawCircle(couleur, 3.dp.toPx(), Offset(x(it), centre), style = Stroke(trait)) }
}

/** Graduations « rondes » (1, 2, 5 × 10ⁿ) couvrant [min, max], quatre à six en général. */
internal fun graduations(min: Double, max: Double): List<Double> {
    val etendue = (max - min).takeIf { it > 0 } ?: maxOf(abs(max), 1.0)
    val brut = etendue / 4
    val puissance = 10.0.pow(floor(log10(brut)))
    val pas = listOf(1.0, 2.0, 5.0, 10.0).map { it * puissance }.first { it >= brut }
    val debut = floor(min / pas) * pas
    val fin = ceil(max / pas) * pas
    val nombre = ((fin - debut) / pas).toInt().coerceAtLeast(1)
    return (0..nombre).map { debut + it * pas }
}

private fun formater(v: Double, echelle: ClosedFloatingPointRange<Double>): String =
    GraphFormattingUtils.formatAxisTick(v.toFloat(), echelle.start.toFloat()..echelle.endInclusive.toFloat())
