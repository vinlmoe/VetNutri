package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.ui.graphics.Color
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationAggregator
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import kotlinx.datetime.LocalDate

/** Violet de la ration ou de l'aliment choisi dans la légende d'un graphique. */
internal val CouleurSelection = Color(0xFF9C27B0)

/** Graphiques de l'analyse d'un animal ; [displayName] est une clé de traduction. */
enum class ChartType(val displayName: String) {
    EVOLUTION_POIDS(LocalizationKeys.Graph.CHART_TYPE_EVOLUTION_POIDS),
    RATIONS_ENERGIE(LocalizationKeys.Graph.CHART_TYPE_RATIONS_ENERGIE),
    DENSITE_RATIONS(LocalizationKeys.Graph.DENSITY_TITLE),
    NUTRIMENTS_RATIONS(LocalizationKeys.Graph.CHART_TYPE_NUTRIMENTS_RATIONS)
}

/** Somme ajoutée par [prepareGraphConsultations] (ou groupe de rations), affichée « Σ ». */
internal fun estSommeGraphique(rationId: String): Boolean = RationAggregator.estSomme(rationId)

/**
 * Numéro d'une ration dans les graphiques (consultation × 100 + rang) : les vraies rations sont
 * numérotées 1, 2… comme sans les sommes, qui prennent les rangs suivants (numéros distincts,
 * utilisés comme catégories des histogrammes).
 */
internal fun numeroRationGraphique(consultationIndex: Int, rations: List<Ration>, ration: Ration): Int {
    val (sommes, reelles) = rations.partition { estSommeGraphique(it.uuid) }
    val rang = reelles.indexOfFirst { it.uuid == ration.uuid }.takeIf { it >= 0 }
        ?: (reelles.size + sommes.indexOfFirst { it.uuid == ration.uuid })
    return consultationIndex * 100 + rang + 1
}

/** Ration placée sur un graphique : son numéro, son nom, sa consultation et son statut. */
internal data class RationGraphique(
    val rationId: String,
    val consultationId: String,
    val consultationDate: LocalDate?,
    val nom: String,
    val numero: Int,
    /** Statut actuel ou proposé de la ration, ou de la ration principale dont elle est une étape. */
    val actuelle: Boolean
) {
    val estSomme: Boolean get() = estSommeGraphique(rationId)

    /** Repère posé sur le point ou la barre. */
    val etiquette: String get() = if (estSomme) "Σ" else numero.toString()

    val legende: String get() = if (estSomme) "Σ " + nom.removePrefix("Σ").trimStart() else "$numero. $nom"

    /** Orange pour une ration actuelle, bleu pour une ration proposée. */
    val couleurStatut: Color get() = if (actuelle) VetNutriColors.RationActuelle else VetNutriColors.Primary

    /** [couleurStatut], ou violet si la ration est la [selection] de la légende. */
    fun couleur(selection: String?): Color = if (rationId == selection) CouleurSelection else couleurStatut
}

/** Répartition et densité de l'énergie d'une ration. */
internal data class RationEnergyData(
    /** Part (%) des protéines dans l'énergie des protéines, des lipides et de l'ENA. */
    val pourcentageProteines: Double,
    val pourcentageLipides: Double,
    /** Énergie de la ration (kcal), par l'équation du référentiel. */
    val energie: Double,
    /** Masse (g) des aliments de la ration. */
    val poids: Double,
    val matiereSeche: Double
) {
    /** Énergie pour 100 g de matière sèche (kcal) ; 0 sans matière sèche. */
    val energiePour100gMS: Double get() = if (matiereSeche > 0) energie / matiereSeche * 100.0 else 0.0

    /** Masse de ration pour 1000 kcal (g) ; 0 sans énergie. */
    val poidsPour1000Kcal: Double get() = if (energie > 0) poids / energie * 1000.0 else 0.0
}

/** Nutriment à choisir en abscisse ou en ordonnée du graphique des rations ; [cle] : clé de son nom. */
internal enum class NutrimentRation(val cle: String, val nutriment: Nutrient) {
    PROTEINE(LocalizationKeys.Chart.PROTEIN, NutrientMain.PROTEINE),
    LIPIDE(LocalizationKeys.Chart.FAT, NutrientMain.LIPIDE),
    ENERGIE(LocalizationKeys.NutrientCategory.ENERGIE_NAME, NutrientMain.ENERGIE),
    CALCIUM(LocalizationKeys.Minerals.CALCIUM, NutrientMacro.CAL),
    PHOSPHORE(LocalizationKeys.Minerals.PHOSPHORUS, NutrientMacro.PHOS)
}
