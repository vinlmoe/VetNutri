package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BasicNumberTextField
import fr.vetbrain.vetnutri_mp.Components.Interrupteur
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.enNombre

private val LARGEUR_NUTRIMENTS = 150.dp
private val LARGEUR_ALIMENT = 120.dp
private val HAUTEUR_ENTETE = 48.dp
private val HAUTEUR_LIGNE = 40.dp

private val BesoinCouvert = Color(0xFF4CAF50)
private val BesoinPresqueCouvert = Color(0xFFFFEB3B)
private val BesoinNonCouvert = Color(0xFFF44336)

/** Couleur d'un rapport apport / besoin ; rien s'il est inconnu. */
private fun couleurDeCouverture(rapport: Double): Color = when {
    rapport <= 0.0 -> Color.Transparent
    rapport < 0.8 -> BesoinNonCouvert
    rapport < 1.0 -> BesoinPresqueCouvert
    else -> BesoinCouvert
}

/**
 * Couverture des besoins du référentiel par chaque aliment : un nutriment par ligne, un aliment par colonne. Les
 * réglages, [auMinimum] et [coefficient], sont tenus par l'écran, qui les reprend dans l'export.
 */
@Composable
internal fun HeatMapAlimentsView(
    aliments: List<AlimentAnalyseData>,
    reference: ReferenceEv,
    equations: EquationSource,
    entretien: EntretienAnimal,
    auMinimum: Boolean,
    onAuMinimum: (Boolean) -> Unit,
    coefficient: Double,
    onCoefficient: (Double) -> Unit,
    modifier: Modifier
) {
    // Null : calcul en cours
    var apports by remember(aliments, reference, equations, entretien, auMinimum) {
        mutableStateOf<List<ApportsAuBesoin>?>(null)
    }
    LaunchedEffect(aliments, reference, equations, entretien, auMinimum) {
        apports = apportsAuxBesoins(
            aliments,
            reference,
            equations,
            entretien.besoinEnergetique,
            entretien.poids,
            entretien.poidsMetabolique,
            auMinimum
        )
    }
    val calcules = apports

    Column(
        modifier.padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        if (calcules.isNullOrEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                TexteDiscret(
                    translate(if (calcules == null) "chart.heatmapLoadingData" else "chart.heatmapNoData"),
                    style = MaterialTheme.typography.body1
                )
            }
            return@Column
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Legende()
            Reglages(auMinimum, onAuMinimum, coefficient, onCoefficient)
        }
        Spacer(Modifier.height(AppSizes.paddingSmall))
        TableauDesApports(aliments, calcules, coefficient)
    }
}

@Composable
private fun Legende() = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
) {
    val caption = MaterialTheme.typography.caption
    Text(translate("chart.heatmapLegendLabel"), style = caption, fontWeight = FontWeight.Bold)
    listOf(BesoinCouvert to "≥1.0", BesoinPresqueCouvert to "0.8-1.0", BesoinNonCouvert to "<0.8")
        .forEach { (couleur, rapports) ->
            Box(Modifier.size(16.dp).background(couleur))
            Text(rapports, style = caption)
        }
}

/** Seuils pris au minimum, et nombre par lequel les apports se multiplient (1 si le champ est vide). */
@Composable
private fun Reglages(
    auMinimum: Boolean,
    onAuMinimum: (Boolean) -> Unit,
    coefficient: Double,
    onCoefficient: (Double) -> Unit
) = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
) {
    @Composable
    fun Reglage(cle: String, controle: @Composable () -> Unit) = Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Text(translate(cle), style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium)
        controle()
    }

    Reglage("chart.heatmapMinOnlyToggle") { Interrupteur(auMinimum, onAuMinimum) }
    Reglage("chart.heatmapCoefficientLabel") {
        var saisie by remember { mutableStateOf(coefficient.toString()) }
        BasicNumberTextField(
            value = saisie,
            onValueChange = { texte ->
                saisie = texte
                val valeur = if (texte in listOf("", ".", ",")) 1.0 else texte.enNombre()
                valeur?.takeIf { it > 0 }?.let(onCoefficient)
            },
            placeholder = "1.0",
            modifier = Modifier.width(80.dp)
        )
    }
}

/**
 * Tableau dont la colonne des nutriments et la ligne des aliments restent en place : elles défilent avec les valeurs
 * parce qu'elles partagent leurs états de défilement, ce que des listes paresseuses ne permettent pas.
 */
@Composable
private fun TableauDesApports(aliments: List<AlimentAnalyseData>, apports: List<ApportsAuBesoin>, coefficient: Double) {
    val vertical = rememberScrollState()
    val horizontal = rememberScrollState()
    val teinteEntete = VetNutriColors.Primary.copy(alpha = 0.1f)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colors.surface)) {
        Column(
            Modifier.padding(start = LARGEUR_NUTRIMENTS, top = HAUTEUR_ENTETE).fillMaxSize().verticalScroll(vertical)
        ) {
            Column(Modifier.horizontalScroll(horizontal)) {
                apports.forEach { apport ->
                    Row(Modifier.height(HAUTEUR_LIGNE)) {
                        aliments.forEach { CelluleApport((apport.rapports[it.aliment.uuid] ?: 0.0) * coefficient) }
                    }
                }
            }
        }
        ColonneDesNutriments(apports, vertical)
        Row(
            Modifier.padding(start = LARGEUR_NUTRIMENTS).height(HAUTEUR_ENTETE).fillMaxWidth()
                .horizontalScroll(horizontal)
        ) {
            aliments.forEach {
                TitreColonne(
                    it.aliment.nom ?: translate("chart.heatmapDefaultFoodName", it.numero.toString()),
                    Modifier.width(LARGEUR_ALIMENT).fillMaxHeight().background(teinteEntete)
                )
            }
        }
        TitreColonne(
            translate("chart.heatmapNutrientHeader"),
            // Fond opaque sous la teinte : les en-têtes défilent derrière ce coin
            Modifier.width(LARGEUR_NUTRIMENTS).height(HAUTEUR_ENTETE).background(MaterialTheme.colors.surface)
                .background(teinteEntete)
        )
    }
}

@Composable
private fun TitreColonne(texte: String, modifier: Modifier) =
    Box(modifier.padding(AppSizes.paddingXSmall), contentAlignment = Alignment.Center) {
        Text(
            texte,
            style = MaterialTheme.typography.caption,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }

@Composable
private fun CelluleApport(rapport: Double) = Box(
    Modifier.width(LARGEUR_ALIMENT).fillMaxHeight().background(couleurDeCouverture(rapport))
        .padding(AppSizes.paddingXSmall),
    contentAlignment = Alignment.Center
) {
    Text(
        if (rapport > 0) GraphFormattingUtils.formatDecimal(rapport, 2) else "-",
        style = MaterialTheme.typography.caption,
        // Noir quel que soit le thème : le fond coloré est toujours clair
        color = if (rapport > 0) Color.Black else MaterialTheme.colors.onSurface.copy(alpha = 0.5f)
    )
}

/** Nom de chaque nutriment, seuil retenu et besoin. */
@Composable
private fun ColonneDesNutriments(apports: List<ApportsAuBesoin>, defilement: ScrollState) = Column(
    Modifier.width(LARGEUR_NUTRIMENTS).padding(top = HAUTEUR_ENTETE).fillMaxHeight().verticalScroll(defilement)
) {
    apports.forEach { apport ->
        Column(
            Modifier.fillMaxWidth().height(HAUTEUR_LIGNE).background(MaterialTheme.colors.surface)
                .padding(AppSizes.paddingXSmall),
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
        ) {
            val caption = MaterialTheme.typography.caption
            Text(nomTraduitNutriment(apport.nutriment), style = caption, maxLines = 1)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val pale = couleurDiscrete()
                Text(
                    apport.niveau,
                    style = MaterialTheme.typography.overline,
                    color = if (apport.optimum) VetNutriColors.Primary else pale,
                    fontSize = 9.sp
                )
                if (apport.besoin.isNotEmpty()) {
                    Text("(${apport.besoin})", style = caption, color = pale, fontSize = 9.sp)
                }
            }
        }
    }
}
