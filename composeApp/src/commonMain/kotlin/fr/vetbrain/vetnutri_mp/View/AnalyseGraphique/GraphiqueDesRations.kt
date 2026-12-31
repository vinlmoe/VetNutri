package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.EquationsMemorisees
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.KoalaPlotExtensions
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import io.github.koalaplot.core.util.ExperimentalKoalaPlotApi
import io.github.koalaplot.core.xygraph.FloatLinearAxisModel
import kotlinx.coroutines.withContext

/** Rations à tracer : toutes celles des consultations ou celles de la consultation choisie, et leurs sommes. */
internal class ChoixDesRations(val consultationSeule: Boolean, val avecSommes: Boolean)

/**
 * Socle des graphiques des rations : mesure chaque ration par [calcul], hors du fil de l'interface, et montre
 * [contenu] avec les rations mesurées ; à défaut, l'attente, ce qui manque ou [messageVide]. Ces graphiques ont
 * besoin d'une référence.
 */
@Composable
internal fun <T : Any> GraphiqueDesRations(
    viewModel: AnimalDetailViewModel,
    choix: ChoixDesRations,
    messageVide: String,
    calcul: suspend (Ration, ReferenceEv?, EquationSource?) -> T?,
    contenu: @Composable (List<RationCalculee<T>>) -> Unit
) {
    val animal by viewModel.animal.collectAsState()
    val consultationChoisie by viewModel.selectedConsultation.collectAsState()
    val reference by viewModel.referenceUtilisee.collectAsState()
    val consultations = remember(animal, consultationChoisie, choix.consultationSeule, choix.avecSommes) {
        prepareGraphConsultations(
            animal?.consultations.orEmpty(), consultationChoisie, choix.consultationSeule, choix.avecSommes
        )
    }
    // Null : calcul en cours
    var mesures by remember { mutableStateOf<List<RationCalculee<T>>?>(null) }
    LaunchedEffect(viewModel, consultations, reference) {
        mesures = null
        if (reference == null) return@LaunchedEffect
        val equations = EquationsMemorisees(viewModel.equations)
        mesures = withContext(AppDispatchers.Default) {
            mesurerRations(consultations) { calcul(it, reference, equations) }
        }
    }
    val rations = mesures
    SignalerCalculGraphique(reference != null && rations == null)

    val place = Modifier.fillMaxWidth().height(250.dp)
    when {
        consultations.isEmpty() -> GraphiqueImpossible(
            translate(LocalizationKeys.Graph.NO_CONSULTATION),
            translate(LocalizationKeys.Graph.CREATE_CONSULTATION_HINT),
            place
        )
        reference == null -> GraphiqueImpossible(
            translate(LocalizationKeys.Graph.NO_REFERENCE),
            translate(LocalizationKeys.Graph.SELECT_REFERENCE_HINT),
            place
        )
        rations == null ->
            GraphiqueEnCalcul(translate(LocalizationKeys.Graph.CALCULATING), MaterialTheme.typography.body2, place)
        rations.isEmpty() -> Box(place, contentAlignment = Alignment.Center) {
            TexteDiscret(messageVide, style = MaterialTheme.typography.body2)
        }
        else -> contenu(rations)
    }
}

/**
 * Rations d'un graphique, avec leur [detail] et la date de leur consultation. Un clic choisit la ration, dont le point
 * ou la barre passe en violet ; un second la laisse. [statuts] : signification des couleurs, à droite du titre.
 */
@Composable
internal fun <T> LegendeRations(
    rations: List<RationCalculee<T>>,
    selection: String?,
    onSelection: (String?) -> Unit,
    detail: (T) -> String,
    couleurNom: (RationGraphique) -> Color = { Color.Unspecified },
    statuts: @Composable () -> Unit = {}
) = Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            translate(LocalizationKeys.Graph.LEGEND_RATIONS),
            style = MaterialTheme.typography.caption,
            fontWeight = FontWeight.Bold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) { statuts() }
    }
    rations.forEach { (ration, valeurs) ->
        val choisie = ration.rationId == selection
        val couleur = ration.couleur(selection)
        Row(
            modifier = Modifier.fillMaxWidth()
                .clickable { onSelection(ration.rationId.takeUnless { choisie }) }
                .background(if (choisie || ration.actuelle) couleur.copy(alpha = 0.1f) else Color.Transparent)
                .padding(AppSizes.paddingSmall),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                Pastille(couleur, 8.dp)
                Column {
                    Text(
                        ration.legende,
                        style = MaterialTheme.typography.caption,
                        fontWeight = FontWeight.Medium,
                        color = couleurNom(ration)
                    )
                    TexteDiscret(detail(valeurs), style = MaterialTheme.typography.caption.copy(fontSize = 10.sp))
                }
            }
            TexteDiscret(ration.consultationDate?.toString() ?: translate("commun.dateInconnue"))
        }
    }
}

/**
 * [NuageDePoints] des [rations] à leurs [places] (abscisse et ordonnée), étiquetées de leur numéro et de leur nom ;
 * [avecAires] : sur les mélanges possibles entre elles.
 */
@OptIn(ExperimentalKoalaPlotApi::class)
@Composable
internal fun NuageDeRations(
    rations: List<RationGraphique>,
    places: List<Pair<Float, Float>>,
    titreX: String,
    titreY: String,
    cleZoom: Any?,
    selection: String?,
    avecAires: Boolean,
    axe: (ClosedFloatingPointRange<Float>) -> FloatLinearAxisModel = KoalaPlotExtensions::createSmartAxisModel,
    droites: List<DroiteRepere> = emptyList()
) {
    val placees = rations.zip(places) { ration, (x, y) ->
        RationPlacee(x, y, ration.consultationId, ration.actuelle, ration.estSomme)
    }
    NuageDePoints(
        points = rations.zip(places) { ration, (x, y) ->
            val couleur = ration.couleur(selection)
            PointNuage(x, y, couleur) { EtiquetteRation(ration, couleur) }
        },
        plageX = remember(places) { plageNuage(places.map { it.first }) },
        plageY = remember(places) { plageNuage(places.map { it.second }) },
        titreX = titreX,
        titreY = titreY,
        cleZoom = cleZoom,
        axe = axe,
        decor = DecorNuage(droites) { if (avecAires) AiresDesRations(placees) }
    )
}

/** Couleur d'un statut de ration et sa signification. */
@Composable
internal fun StatutRation(couleur: Color, libelle: String) = Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
) {
    Pastille(couleur, 10.dp)
    Text(libelle, style = MaterialTheme.typography.caption, color = couleur)
}

/** Numéro d'une ration posé sur son point ou sa barre, sous sa [valeur] éventuelle et sur le début de son nom. */
@Composable
internal fun EtiquetteRation(ration: RationGraphique, couleur: Color, valeur: String? = null) =
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val petit = MaterialTheme.typography.caption.copy(fontSize = 8.sp)
        val pale = couleur.copy(alpha = 0.9f)
        if (valeur != null) Text(valeur, style = petit, fontWeight = FontWeight.Medium, color = pale)
        val taille = when {
            ration.estSomme || ration.numero < 10 -> 12.sp
            ration.numero < 100 -> 10.sp
            else -> 9.sp
        }
        NumeroCercle(ration.etiquette, couleur, taille)
        val nom = if (ration.nom.length > 9) ration.nom.take(9) + "…" else ration.nom
        if (nom.isNotEmpty()) Text(nom, style = petit, color = pale, maxLines = 1)
    }
