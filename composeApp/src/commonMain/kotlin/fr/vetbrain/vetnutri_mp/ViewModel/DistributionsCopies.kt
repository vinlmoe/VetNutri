package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.FlexibleMetricKind
import fr.vetbrain.vetnutri_mp.Data.StatistiquesBoite.Companion.quantile
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.ConsultationItem
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.RationSummary

private const val CLASSES_HISTOGRAMME = 10

/**
 * Mesure des copies dont la distribution aide à fixer un critère du barème. Son nom entre dans
 * l'identifiant de ce critère, enregistré : ne pas le changer.
 */
enum class ExamAnalysisMetricId(
    private val cleLibelle: String,
    /** Mesure du critère créé à partir de la distribution. */
    val critere: FlexibleMetricKind,
    internal val valeur: (RationSummary) -> Double?
) {
    WEIGHT_KG("poids_utilise_kg", FlexibleMetricKind.ANIMAL_WEIGHT_KG, { it.animalWeightKg }),
    BEC_KCAL("bec_kcal_j", FlexibleMetricKind.BEE_KCAL, { it.beeKcal }),
    ENERGY_INTAKE_KCAL("apport_energie_ration_kcal", FlexibleMetricKind.ENERGY_INTAKE_KCAL, { it.energyTotalKcal }),
    ENERGY_DENSITY_KCAL_100("densite_energie_kcal_100g", FlexibleMetricKind.ENERGY_DENSITY, { it.energyDensity }),
    PROTEIN_G("proteines_ration_g", FlexibleMetricKind.PROTEIN_INTAKE_G, { it.proteins });

    val libelle: String get() = translate("auto.viewmodel.examgradingviewmodel.$cleLibelle")
}

/** Classe de l'histogramme d'une mesure : [from, to[ (la dernière inclut le maximum). */
data class HistogramBin(val from: Double, val to: Double, val count: Int)

/** Valeurs d'une mesure dans toutes les copies ; seuils proposés à ± 10 % de la médiane. */
data class MetricDistribution(
    val metricId: ExamAnalysisMetricId,
    val label: String,
    /** Triées. */
    val values: List<Double>,
    val p10: Double,
    val median: Double,
    val p90: Double,
    val histogram: List<HistogramBin>
) {
    val count: Int get() = values.size
    val min: Double get() = values.first()
    val max: Double get() = values.last()
    val suggestedLow: Double get() = median * 0.9
    val suggestedHigh: Double get() = median * 1.1
}

/** Première ration proposée d'une copie, celle que note un critère créé par l'analyse ; null si elle n'en a pas. */
internal val ConsultationItem.premiereProposee: RationSummary? get() = rations.firstOrNull { !it.actual }

/** Distribution de chaque mesure dans la première ration proposée des [copies] ; sans elle, copie non comptée. */
internal fun distributions(copies: List<ConsultationItem>): List<MetricDistribution> {
    val rations = copies.mapNotNull { it.premiereProposee }
    return ExamAnalysisMetricId.entries.mapNotNull { mesure ->
        val valeurs = rations.mapNotNull(mesure.valeur).filter { it.isFinite() }.sorted()
        if (valeurs.isEmpty()) null
        else MetricDistribution(
            metricId = mesure,
            label = mesure.libelle,
            values = valeurs,
            p10 = quantile(valeurs, 0.10),
            median = quantile(valeurs, 0.50),
            p90 = quantile(valeurs, 0.90),
            histogram = histogramme(valeurs)
        )
    }
}

private fun histogramme(triees: List<Double>): List<HistogramBin> {
    val min = triees.first()
    val max = triees.last()
    if (min == max) return listOf(HistogramBin(min, max, triees.size))
    val largeur = (max - min) / CLASSES_HISTOGRAMME
    val effectifs = IntArray(CLASSES_HISTOGRAMME)
    triees.forEach { effectifs[((it - min) / largeur).toInt().coerceIn(effectifs.indices)]++ }
    return effectifs.mapIndexed { i, effectif ->
        val debut = min + i * largeur
        HistogramBin(debut, if (i == effectifs.lastIndex) max else debut + largeur, effectif)
    }
}
