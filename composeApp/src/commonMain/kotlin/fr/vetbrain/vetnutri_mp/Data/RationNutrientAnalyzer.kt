package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientEnergy
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientOther
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.EquationEvaluator
import fr.vetbrain.vetnutri_mp.Utils.ExpressionEvaluator
import fr.vetbrain.vetnutri_mp.Utils.NutrientUtils
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.VariablesEquation

// Analyse nutritionnelle d'une ration : apports, rapports et part de chaque ingrédient.

/** Nutriments de l'application analysés, dans l'ordre du résultat. */
private val NUTRIMENTS_ANALYSES: List<Nutrient> =
    NutrientMain.entries + NutrientMacro.entries + NutrientMin.entries + NutrientVitam.entries +
        NutrientLipid.entries + NutrientAnalysis.entries + AAEnum.entries + NutrientOther.entries +
        NutrientEnergy.entries

private val ETIQUETTES_ANALYSEES: Set<String> = NUTRIMENTS_ANALYSES.mapTo(mutableSetOf()) { it.label }

/** Rapports calculés sans équation : numérateur et dénominateur (la part de fourrage en est 100 fois le quotient). */
internal val COMPOSANTS_RATIOS: Map<Nutrient, Pair<Nutrient, Nutrient>> = mapOf(
    NutrientAnalysis.NaK to (NutrientMacro.K to NutrientMacro.NA),
    NutrientAnalysis.PCa to (NutrientMacro.CAL to NutrientMacro.PHOS),
    NutrientAnalysis.o6o3 to (NutrientLipid.O6 to NutrientLipid.O3),
    NutrientAnalysis.ZnCu to (NutrientMin.ZN to NutrientMin.CU),
    NutrientAnalysis.PhosphProt to (NutrientMain.PROTEINE to NutrientMacro.PHOS),
    NutrientAnalysis.nonOsPP to (NutrientAnalysis.nonOsProt to NutrientAnalysis.nonOsPhos),
    NutrientAnalysis.PartFourrage to (NutrientAnalysis.MSFourrage to NutrientMain.DM)
)

/**
 * Teneur pour 100 g d'aliment, dans l'unité du nutriment, d'après la [teneur] de la fiche (0 si elle est inconnue) : un
 * acide aminé y est donné pour 100 g de protéines.
 */
internal fun teneurPour100g(
    aliment: AlimentEv?,
    nutriment: Nutrient,
    teneur: Double? = aliment?.getNutrient(nutriment)
): Double {
    if (nutriment !is AAEnum) return teneur ?: 0.0
    return ((teneur ?: 0.0) * (aliment?.getNutrient(NutrientMain.PROTEINE) ?: 0.0)) / 100.0
}

/** Apport d'une ligne de ration en un nutriment, d'après sa [teneur] sur la fiche ([teneurPour100g]). */
internal fun AlimentRation.apport(nutriment: Nutrient, teneur: Double? = getNutrient(nutriment)): Double =
    (teneurPour100g(aliment, nutriment, teneur) * quantite) / 100.0

/** Apport d'un nutriment par toute la ration ; un aliment dont la teneur est inconnue compte pour zéro. */
internal suspend fun List<AlimentRation>.apportTotal(
    nutriment: Nutrient,
    equations: EquationSource?,
    referenceEv: ReferenceEv?
): Double = sumOf {
    it.apport(nutriment, it.getNutrientWithComplementary(nutriment, equations, referenceEv))
}

/** Équation « de type ratio » du référentiel qui calcule ce nutriment sur la ration entière. */
private fun equationDuRapport(nutriment: Nutrient, referenceEv: ReferenceEv?): Equation? =
    // Une équation de besoin ou de maximum donne un seuil, jamais la valeur de la ration
    referenceEv?.equationsNut?.firstOrNull { it.nutrient == nutriment && it.ratio && !it.kind.donneUnSeuil }

/** Vrai pour un nutriment calculé sur la ration entière, jamais sommé d'un aliment à l'autre. */
private fun estRapport(nutriment: Nutrient, referenceEv: ReferenceEv?): Boolean =
    estNutrimentAnalysisRatio(nutriment) || equationDuRapport(nutriment, referenceEv) != null

/**
 * Rapport de la ration, par l'équation du référentiel ou, à défaut, par le quotient des apports ; 0 s'il est inconnu.
 */
private suspend fun calculerRapport(
    ration: Ration,
    nutriment: Nutrient,
    equations: EquationSource,
    referenceEv: ReferenceEv?
): Double {
    equationDuRapport(nutriment, referenceEv)?.let {
        return EquationEvaluator.evaluerRapportRation(it.equationScript, ration, equations, referenceEv) ?: 0.0
    }
    val (numerateur, denominateur) = COMPOSANTS_RATIOS[nutriment] ?: return 0.0
    val diviseur = ration.alimentMutableList.apportTotal(denominateur, equations, referenceEv)
    if (diviseur <= 0) return 0.0
    val quotient = ration.alimentMutableList.apportTotal(numerateur, equations, referenceEv) / diviseur
    return if (nutriment == NutrientAnalysis.PartFourrage) 100.0 * quotient else quotient
}

/**
 * Vrai si la valeur d'un rapport veut dire quelque chose. La part de fourrage demande la matière sèche de chaque
 * aliment distribué ; une ration sans fourrage a alors bien une part de 0.
 */
private fun rapportConnu(ration: Ration, nutriment: Nutrient, valeur: Double): Boolean =
    if (nutriment == NutrientAnalysis.PartFourrage) ration.matiereSecheKg() != null else valeur > 0.0

/** Nutriments d'où vient un rapport de la ration ; vide pour un nutriment qui n'est pas un rapport. */
internal fun elementsDuRapport(nutriment: Nutrient, referenceEv: ReferenceEv?): List<Nutrient> {
    if (!estRapport(nutriment, referenceEv)) return emptyList()
    val equation = equationDuRapport(nutriment, referenceEv) ?: return COMPOSANTS_RATIOS[nutriment]?.toList().orEmpty()
    val cites = ExpressionEvaluator.extraireVariables(equation.equationScript).toSet()
    return VariablesEquation.nutriments().filter { it.label in cites }
}

/** « Poulet : 12.00 (40 %), Riz : NA » : apport et part de chaque ingrédient (null : teneur inconnue). */
private fun decrireContributions(contributions: List<Pair<String, Double?>>, total: Double): String =
    contributions.joinToString(", ") { (nom, apport) ->
        val detail = apport?.let {
            "${TextUtils.formatDecimal(it, 2)} (${pourcent(TextUtils.formatDecimal(it / total * 100, 1))})"
        }
        "$nom${deuxPoints()} ${detail ?: "NA"}"
    }

/** Résultat d'un nutriment. [connu] faux : aucune valeur, et la description le dit. */
private fun valeurNutritionnelle(
    nutriment: Nutrient,
    valeur: Double,
    connu: Boolean,
    contributions: List<Pair<String, Double?>> = emptyList(),
    industrielle: Double = 0.0
) = ValeurNutritionnelle(
    nutriment = nutriment,
    unite = nutriment.ue,
    valeur = valeur,
    description =
        if (!connu || valeur <= 0) translate("analnut.aucuneValeur") else decrireContributions(contributions, valeur),
    complete = connu && contributions.all { (_, apport) -> apport != null },
    industrielle = industrielle
)

/** Apport d'un nutriment par la ration, d'après [teneur], sa teneur pour 100 g de chaque aliment (null : inconnue). */
private inline fun sommerApports(
    ration: Ration,
    nutriment: Nutrient,
    teneur: (AlimentRation) -> Double?
): ValeurNutritionnelle {
    var total = 0.0
    var industrielle = 0.0
    val contributions = ration.alimentMutableList.map { ligne ->
        val apport = teneur(ligne)?.let { ligne.apport(nutriment, it) }
        total += apport ?: 0.0
        if (ligne.aliment?.typeAliment?.industriel == true) industrielle += apport ?: 0.0
        (ligne.aliment?.nom ?: translate("analnut.ingredientInconnu")) to apport
    }
    val connu = contributions.any { it.second != null }
    return valeurNutritionnelle(nutriment, total, connu, contributions, industrielle)
}

/** Analyse d'un nutriment sur les seules valeurs des fiches : un rapport, qui demande les équations, reste inconnu. */
private fun analyserSansEquations(ration: Ration, nutriment: Nutrient): ValeurNutritionnelle =
    if (estNutrimentAnalysisRatio(nutriment)) valeurNutritionnelle(nutriment, 0.0, connu = false)
    else sommerApports(ration, nutriment) { it.getNutrient(nutriment) }

private suspend fun analyserAvecEquations(
    ration: Ration,
    nutriment: Nutrient,
    equations: EquationSource,
    referenceEv: ReferenceEv?
): ValeurNutritionnelle = when {
    estRapport(nutriment, referenceEv) -> {
        val valeur = calculerRapport(ration, nutriment, equations, referenceEv)
        valeurNutritionnelle(nutriment, valeur, rapportConnu(ration, nutriment, valeur))
    }
    nutriment == NutrientMain.ENERGIE ->
        sommerApports(ration, nutriment) { it.energiePour100g(referenceEv, equations) }
    else -> sommerApports(ration, nutriment) {
        it.getNutrientWithComplementary(nutriment, equations, referenceEv)
    }
}

/** Apport de tous les nutriments par une ration, par étiquette, sur les seules valeurs des fiches. */
fun analyserValeursNutritionnellesRation(ration: Ration): Map<String, ValeurNutritionnelle> =
    nutrimentsAnalyses().associate { it.label to analyserSansEquations(ration, it) }

/** Apport de tous les nutriments par une ration, par étiquette, équations du référentiel comprises. */
suspend fun analyserValeursNutritionnellesRationAvecEquations(
    ration: Ration,
    equations: EquationSource,
    referenceEv: ReferenceEv? = null
): Map<String, ValeurNutritionnelle> =
    nutrimentsAnalyses().associate { it.label to analyserAvecEquations(ration, it, equations, referenceEv) }

/** Même analyse, pour les seuls nutriments demandés (étiquettes) ; sans [equations], sans équation. */
suspend fun analyserValeursNutritionnellesRationSelective(
    ration: Ration,
    nutrimentsSelectionnes: List<String>,
    equations: EquationSource? = null,
    referenceEv: ReferenceEv? = null
): Map<String, ValeurNutritionnelle> {
    val demandes = nutrimentsSelectionnes.toSet()
    return nutrimentsAnalyses().filter { it.label in demandes }.associate {
        it.label to
            if (equations == null) analyserSansEquations(ration, it)
            else analyserAvecEquations(ration, it, equations, referenceEv)
    }
}

/** Nutriments de l'application, puis ceux que l'utilisateur a déclarés. */
private fun nutrimentsAnalyses(): List<Nutrient> =
    NUTRIMENTS_ANALYSES + CustomNutrientRegistry.all().filter { it.label !in ETIQUETTES_ANALYSEES }

/** Étiquettes des nutriments choisis dans les préférences d'une espèce ; une catégorie inconnue est ignorée. */
fun convertirPreferencesVersLabelsNutriments(preferencesEspece: PreferencesEspece): List<String> =
    preferencesEspece.nutrimentsSelectionnes.flatMap { (categorie, coefs) ->
        val nutriments = MainNutrientEnum.entries.find { it.name == categorie }
            ?.let(NutrientUtils::getNutrientsForCategory).orEmpty()
        coefs.mapNotNull { coef -> nutriments.find { it.coef == coef }?.label }
    }.distinct()
