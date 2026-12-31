package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.EquationsMemorisees
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.KoalaPlotExtensions
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.AiresDesRations
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.DecorNuage
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.DroiteRepere
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.Histogramme
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.LegendeDroites
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.NuageDePoints
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.NumeroCercle
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.PointNuage
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.SignalerCalculGraphique
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.droitesEna
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.plageNuage
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.plageNuageElargie
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.xygraph.FloatLinearAxisModel
import kotlinx.coroutines.withContext

/** Les repères se posent au-dessus des points, qui restent visibles. */
private val HAUTEUR_REPERE = 19.dp

/** Au-delà, un axe ne s'étire plus : un complément minéral réduirait tous les autres aliments à un seul point. */
private const val PLAFOND_AXES = 100f

/**
 * Nuage de points d'un onglet : ce que portent ses axes, ses droites repères et ses [moyennes] écrites d'après
 * celles des abscisses et des ordonnées. [plafond] : valeur au-delà de laquelle les axes ne s'étirent plus.
 */
internal class NuageAliments(
    val titre: String,
    val titreX: String,
    val titreY: String,
    val droites: List<DroiteRepere>,
    val plafond: Float = PLAFOND_AXES,
    val moyennes: (Double, Double) -> String,
    val x: (AlimentAnalyseData) -> Double,
    val y: (AlimentAnalyseData) -> Double
) {
    /** Abscisse et ordonnée de chaque aliment. */
    fun places(aliments: List<AlimentAnalyseData>): List<Pair<Float, Float>> =
        aliments.map { x(it).toFloat() to y(it).toFloat() }
}

/** Nuage de points de l'[onglet], null pour ceux qui n'en ont pas de fixe. */
internal fun nuageAliments(onglet: OngletAliments, enMatiereSeche: Boolean): NuageAliments? {
    val base = baseAliments(enMatiereSeche)
    fun nombre(valeur: Double) = GraphFormattingUtils.formatNutrientPer1000Kcal(valeur)
    fun part(valeur: Double) = GraphFormattingUtils.formatPercentage(valeur)
    return when (onglet) {
        OngletAliments.PROTEINES_LIPIDES -> NuageAliments(
            titre = translate("graphAliments.title.proteinFat"),
            titreX = translate("graphAliments.axis.proteinEnergy"),
            titreY = translate("graphAliments.axis.fatEnergy"),
            droites = droitesEna(
                listOf(
                    translate("auto.view.analysegraphiquealimentsview.20_ena"),
                    translate("auto.view.analysegraphiquealimentsview.40_ena"),
                    translate("auto.view.analysegraphiquealimentsview.60_ena")
                )
            ),
            moyennes = { proteines, lipides ->
                translate("graphAliments.moyennesProtLip", part(proteines), part(lipides))
            },
            x = { it.pourcentageProteines },
            y = { it.pourcentageLipides }
        )
        OngletAliments.PHOSPHORE_PROTEINES -> NuageAliments(
            titre = translate("graphAliments.title.phosphorusProtein", base),
            titreX = translate("graphAliments.axis.phosphorus", base),
            titreY = translate("graphAliments.axis.protein", base),
            droites = listOf(
                DroiteRepere(
                    Color.Green, translate("auto.view.analysegraphiquealimentsview.ratio_35_1"), pente = 35f
                ),
                DroiteRepere(
                    VetNutriColors.RationActuelle,
                    translate("auto.view.analysegraphiquealimentsview.ratio_25_1"),
                    pente = 25f
                )
            ),
            plafond = Float.MAX_VALUE,
            moyennes = { phosphore, proteines ->
                translate("graphAliments.moyennesPhosProt", nombre(phosphore), nombre(proteines))
            },
            x = { it.phosphorePer1000Kcal },
            y = { it.proteinePer1000Kcal }
        )
        OngletAliments.CALCIUM_PHOSPHORE -> NuageAliments(
            titre = translate("graphAliments.title.calciumPhosphorus", base),
            titreX = translate("graphAliments.axis.phosphorus", base),
            titreY = translate("graphAliments.axis.calcium", base),
            droites = listOf(
                DroiteRepere(
                    Color.Red, translate("auto.view.analysegraphiquealimentsview.ratio_1_1"), pente = 1f
                ),
                DroiteRepere(
                    Color.Blue, translate("auto.view.analysegraphiquealimentsview.ratio_2_1"), pente = 2f
                )
            ),
            moyennes = { phosphore, calcium ->
                translate("graphAliments.moyennesCaPhos", nombre(calcium), nombre(phosphore))
            },
            x = { it.phosphorePer1000Kcal },
            y = { it.calciumPer1000Kcal }
        )
        else -> null
    }
}

/**
 * Graphique d'un [onglet] pour les aliments et les rations visibles : densité, nuage de points ou, pour l'onglet
 * personnalisé, distribution de [nutrimentX] ou nuage de [nutrimentX] et [nutrimentY].
 */
@Composable
internal fun GraphiqueAliments(
    aliments: List<AlimentAnalyseData>,
    onglet: OngletAliments,
    selection: String?,
    nutrimentX: NutrimentOption,
    nutrimentY: NutrimentOption,
    enMatiereSeche: Boolean,
    reference: ReferenceEv,
    equations: EquationSource,
    modifier: Modifier
) = Card(modifier, elevation = AppSizes.elevationMedium) {
    val nuage = nuageAliments(onglet, enMatiereSeche)
    val places = remember(aliments, onglet) { nuage?.places(aliments).orEmpty() }
    Column(Modifier.padding(AppSizes.paddingMedium)) {
        Text(
            when {
                nuage != null -> nuage.titre
                onglet == OngletAliments.NUTRIMENTS -> titreNutriments(nutrimentX, nutrimentY, enMatiereSeche)
                else -> translate("graphAliments.title.default")
            },
            style = MaterialTheme.typography.h6,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        TexteDiscret(translate("graphAliments.pointsInfo", aliments.size.toString()))
        val moyennes = when {
            aliments.isEmpty() -> null
            nuage != null -> nuage.moyennes(aliments.map(nuage.x).average(), aliments.map(nuage.y).average())
            onglet == OngletAliments.DENSITE -> translate(
                "graphAliments.densiteMoyenne",
                GraphFormattingUtils.formatEnergyDensity(aliments.map { it.densiteEnergetique }.average())
            )
            else -> null
        }
        if (moyennes != null) Text(
            moyennes,
            style = MaterialTheme.typography.caption,
            color = VetNutriColors.Primary.copy(alpha = 0.8f),
            fontWeight = FontWeight.Medium
        )
        if (nuage != null) {
            Spacer(Modifier.height(AppSizes.paddingSmall))
            LegendeDroites(nuage.droites)
        }
        Spacer(Modifier.height(AppSizes.paddingMedium))
        when {
            aliments.isEmpty() -> SansTrace(
                "auto.view.analysegraphiquealimentsview.aucune_donnee_disponible_pour_l_analyse"
            )
            nuage != null -> NuageDAliments(
                aliments,
                places,
                plage = { plageNuage(it, nuage.plafond) },
                titreX = nuage.titreX,
                titreY = nuage.titreY,
                cleZoom = onglet,
                selection = selection,
                droites = nuage.droites
            )
            onglet == OngletAliments.NUTRIMENTS ->
                GraphiqueDesNutriments(
                    aliments, nutrimentX, nutrimentY, selection, enMatiereSeche, reference, equations
                )
            else -> HistogrammeDAliments(
                aliments,
                valeurs = remember(aliments) { aliments.map { it.densiteEnergetique.toFloat() } },
                titreY = translate("graphAliments.axis.density", uniteDeDensite(enMatiereSeche)),
                selection = selection,
                messageVide = "auto.view.analysegraphiquealimentsview.donnees_insuffisantes_pour_l_histogramme_de_dens",
                axe = KoalaPlotExtensions::createSmartDensityAxisModel
            )
        }
    }
}

private fun titreNutriments(x: NutrimentOption, y: NutrimentOption, enMatiereSeche: Boolean): String {
    val base = baseAliments(enMatiereSeche)
    return if (y.nutriment == null) translate("graphAliments.distribution", x.displayName, base)
    else translate("graphAliments.title.xy", x.displayName, y.displayName, base)
}

/** Unité d'une densité énergétique : kcal pour 100 g d'aliment, ou de matière sèche. */
internal fun uniteDeDensite(enMatiereSeche: Boolean): String =
    translate(if (enMatiereSeche) "graphAliments.unit.kcalPer100gDm" else "graphAliments.unit.kcalPer100g")

/** Texte (sa [cle]) à la place d'un graphique. */
@Composable
private fun SansTrace(cle: String) = TexteDiscret(translate(cle), style = MaterialTheme.typography.body1)

/** Valeur du nutriment [cle] ([NUTRIMENT_OPTIONS]) pour chaque aliment, 0 si elle est inconnue. */
internal suspend fun List<AlimentAnalyseData>.valeursDe(
    cle: String,
    reference: ReferenceEv?,
    equations: EquationSource?,
    enMatiereSeche: Boolean
): List<Double> = map { it.getNutrimentValue(cle, reference, equations, enMatiereSeche) }

/** Nuage de [x] et [y], ou distribution de [x] quand [y] est « Aucun ». */
@Composable
private fun GraphiqueDesNutriments(
    aliments: List<AlimentAnalyseData>,
    x: NutrimentOption,
    y: NutrimentOption,
    selection: String?,
    enMatiereSeche: Boolean,
    reference: ReferenceEv,
    equations: EquationSource
) {
    // Null : calcul en cours
    var places by remember(aliments, x, y, enMatiereSeche, reference, equations) {
        mutableStateOf<List<Pair<Float, Float>>?>(null)
    }
    LaunchedEffect(aliments, x, y, enMatiereSeche, reference, equations) {
        val memorisees = EquationsMemorisees(equations)
        places = withContext(AppDispatchers.Default) {
            val (abscisses, ordonnees) = listOf(x, y).map {
                aliments.valeursDe(it.key, reference, memorisees, enMatiereSeche)
            }
            abscisses.zip(ordonnees) { abscisse, ordonnee -> abscisse.toFloat() to ordonnee.toFloat() }
        }
    }
    val calculees = places
    SignalerCalculGraphique(calculees == null)

    fun titre(option: NutrimentOption) = "${option.displayName} (${baseAliments(enMatiereSeche)})"
    when {
        calculees == null -> SansTrace("auto.view.analysegraphiquealimentsview.chargement_des_donnees")
        y.nutriment == null -> HistogrammeDAliments(
            aliments,
            valeurs = remember(calculees) { calculees.map { it.first } },
            titreY = titre(x),
            selection = selection,
            messageVide = "graph.insufficientDataHistogram"
        )
        calculees.all { it == 0f to 0f } -> SansTrace("graph.insufficientDataScatter")
        else -> NuageDAliments(
            aliments,
            calculees,
            plage = ::plageNuageElargie,
            titreX = titre(x),
            titreY = titre(y),
            cleZoom = x to y,
            selection = selection,
            taillePoint = 10.dp,
            tailleRepere = 10.sp
        )
    }
}

/** [NuageDePoints] des [aliments] et des rations à leurs [places], sous leur repère. */
@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
private fun NuageDAliments(
    aliments: List<AlimentAnalyseData>,
    places: List<Pair<Float, Float>>,
    plage: (List<Float>) -> ClosedFloatingPointRange<Float>,
    titreX: String,
    titreY: String,
    cleZoom: Any,
    selection: String?,
    droites: List<DroiteRepere> = emptyList(),
    taillePoint: Dp = 12.dp,
    tailleRepere: TextUnit = 12.sp
) {
    val rations = remember(aliments, places) { rationsPlacees(aliments, places) }
    NuageDePoints(
        points = aliments.zip(places) { donnees, (x, y) ->
            val couleur = donnees.couleur(selection)
            PointNuage(x, y, couleur) { NumeroCercle(donnees.graphLabel, couleur, tailleRepere) }
        },
        plageX = remember(places) { plage(places.map { it.first }) },
        plageY = remember(places) { plage(places.map { it.second }) },
        titreX = titreX,
        titreY = titreY,
        cleZoom = cleZoom,
        taillePoint = taillePoint,
        hauteurEtiquette = HAUTEUR_REPERE,
        decor = DecorNuage(droites, droitesDevant = true) { AiresDesRations(rations) }
    )
}

/** Une barre par aliment ou ration ; [messageVide] si toutes les valeurs sont nulles. */
@Composable
private fun HistogrammeDAliments(
    aliments: List<AlimentAnalyseData>,
    valeurs: List<Float>,
    titreY: String,
    selection: String?,
    messageVide: String,
    axe: (ClosedFloatingPointRange<Float>) -> FloatLinearAxisModel = KoalaPlotExtensions::createSmartAxisModel
) {
    if (valeurs.all { it == 0f }) {
        SansTrace(messageVide)
        return
    }
    val reperes = remember(aliments) { aliments.associate { it.aliment.uuid to it.graphLabel } }
    Histogramme(
        categories = remember(aliments) { aliments.map { it.aliment.uuid } },
        valeurs = valeurs,
        titreY = titreY,
        // Une graduation peut encore désigner un aliment de la liste précédente
        libelle = { reperes[it].orEmpty() },
        axe = axe
    ) { aliments[it].couleur(selection) }
}
