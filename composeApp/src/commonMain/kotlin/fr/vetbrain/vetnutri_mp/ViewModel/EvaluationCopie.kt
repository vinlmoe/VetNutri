package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.ExamGradeDetail
import fr.vetbrain.vetnutri_mp.Data.ExamGradingRuleSet
import fr.vetbrain.vetnutri_mp.Data.FlexibleCriterionResult
import fr.vetbrain.vetnutri_mp.Data.FlexibleCriterionRule
import fr.vetbrain.vetnutri_mp.Data.FlexibleMetricKind
import fr.vetbrain.vetnutri_mp.Data.MinMaxPointsRule
import fr.vetbrain.vetnutri_mp.Data.NutrientResult
import fr.vetbrain.vetnutri_mp.Data.RationScope
import fr.vetbrain.vetnutri_mp.Data.dansBornes
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.ConsultationItem
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.RationSummary

/** Relève dans la [copie] ce que demande chaque critère du [bareme] : valeurs, réussites et points. */
internal fun evaluerCopie(bareme: ExamGradingRuleSet, copie: ConsultationItem): ExamGradeDetail {
    val aliments = copie.rations.flatMap { it.ingredients }.map { Recherche.normaliser(it.name) }.toSet()
    val conseils = Recherche.normaliser(copie.adviceText)
    val densite = densiteMoyenne(copie.rations)
    val quantite = copie.rations.somme { it.quantity }

    val ingredients = bareme.ingredientRule
    val ingredientOk = ingredients.enabled &&
        motsRespectes(ingredients.required, ingredients.forbidden) { it in aliments }
    val rationOk = bareme.rationQuantityRule.respectee(quantite)
    val energyOk = bareme.energyDensityRule.respectee(densite)
    val reference = bareme.referenceRule
    val referenceOk = reference.enabled && !copie.referenceId.isNullOrBlank() &&
        reference.allowedReferenceIds.any { it.trim() == copie.referenceId }
    val adviceOk = bareme.adviceRule.enabled &&
        motsRespectes(bareme.adviceRule.requiredWords, bareme.adviceRule.forbiddenWords) { it in conseils }

    return ExamGradeDetail(
        ingredientOk = ingredientOk,
        ingredientPoints = if (ingredientOk) ingredients.points else 0,
        rationQuantity = quantite,
        rationOk = rationOk,
        rationPoints = if (rationOk) bareme.rationQuantityRule.points else 0,
        energyDensity = densite,
        energyOk = energyOk,
        energyPoints = if (energyOk) bareme.energyDensityRule.points else 0,
        nutrientResults = bareme.nutrientRules.map { regle ->
            val apport = apportTotal(copie.rations, regle.nutrientLabel)
            val ok = regle.enabled && dansBornes(apport, regle.min, regle.max)
            NutrientResult(regle.nutrientLabel, apport, ok, if (ok) regle.points else 0)
        },
        referenceId = copie.referenceId,
        referenceOk = referenceOk,
        referencePoints = if (referenceOk) reference.points else 0,
        adviceOk = adviceOk,
        advicePoints = if (adviceOk) bareme.adviceRule.points else 0,
        customCriteriaResults = bareme.customCriteria.map { evaluerCritere(it, copie) }
    )
}

/** Points obtenus à tous les critères et aux questions, avant le calcul de la note. */
internal fun pointsObtenus(detail: ExamGradeDetail): Double {
    val entiers = detail.ingredientPoints + detail.rationPoints + detail.energyPoints +
        detail.nutrientResults.sumOf { it.points } + detail.referencePoints + detail.advicePoints
    return entiers.toDouble() + detail.customCriteriaResults.sumOf { it.pointsAwarded } +
        detail.questionResults.sumOf { it.points }
}

private fun MinMaxPointsRule.respectee(valeur: Double?) = enabled && dansBornes(valeur, min, max)

/** Somme des valeurs connues ; null si aucune ne l'est, ou sans ration : une mesure absente n'est pas un zéro. */
private inline fun List<RationSummary>.somme(valeur: (RationSummary) -> Double?): Double? =
    mapNotNull(valeur).takeIf { it.isNotEmpty() }?.sum()

/** Densité énergétique (kcal/g) de l'ensemble des [rations] où elle est connue ; null si aucune ne la donne. */
private fun densiteMoyenne(rations: List<RationSummary>): Double? {
    val connues = rations.filter { it.energyDensity != null }
    val quantite = connues.sumOf { it.quantity }
    return if (quantite > 0.0) connues.somme { r -> r.energyDensity?.times(r.quantity) }?.div(quantite) else null
}

private fun apportTotal(rations: List<RationSummary>, nutriment: String): Double? =
    rations.somme { it.nutrientValues[nutriment] }

/**
 * Vrai si les mots [exiges] (tous, ou un seul au moins si [tous] est faux) sont [presents] et aucun des [interdits].
 * Mots comparés sans casse, accents ni ligatures (« oeuf » = « œuf ») ; sans aucun mot, la condition n'est pas remplie.
 */
private fun motsRespectes(
    exiges: List<String>,
    interdits: List<String>,
    tous: Boolean = true,
    presents: (String) -> Boolean
): Boolean {
    fun normaliser(mots: List<String>) = mots.map { Recherche.normaliser(it) }.filter { it.isNotBlank() }
    val requis = normaliser(exiges)
    val exclus = normaliser(interdits)
    if (requis.isEmpty() && exclus.isEmpty()) return false
    val requisPresents = requis.isEmpty() || if (tous) requis.all(presents) else requis.any(presents)
    return requisPresents && exclus.none(presents)
}

private fun rationsDe(copie: ConsultationItem, portee: RationScope): List<RationSummary> = when (portee) {
    RationScope.ALL -> copie.rations
    RationScope.CURRENT_ONLY -> copie.rations.filter { it.actual }
    RationScope.PROPOSED_ONLY -> copie.rations.filter { !it.actual }
    RationScope.FIRST_PROPOSED -> listOfNotNull(copie.premiereProposee)
}

private fun evaluerCritere(critere: FlexibleCriterionRule, copie: ConsultationItem): FlexibleCriterionResult {
    val resultat = FlexibleCriterionResult(
        id = critere.id.ifBlank { "${critere.metric.name}:${critere.label}" },
        label = critere.label,
        metric = critere.metric,
        rationScope = critere.rationScope
    )
    if (!critere.enabled) return resultat
    val rations = rationsDe(copie, critere.rationScope)

    fun nombre(valeur: Double?): FlexibleCriterionResult {
        val ok = dansBornes(valeur?.takeIf { it.isFinite() }, critere.min, critere.max)
        return resultat.copy(
            measuredNumber = valeur, measuredText = valeur?.toString().orEmpty(),
            ok = ok, pointsAwarded = if (ok) critere.points else 0.0
        )
    }

    /** [exact] : le texte entier doit être un des mots (identifiant de référentiel). */
    fun texte(valeur: String, exact: Boolean = false): FlexibleCriterionResult {
        val cherche = Recherche.normaliser(valeur)
        val ok = motsRespectes(critere.includes, critere.excludes, critere.requireAllIncludes) {
            if (exact) cherche.trim() == it else it in cherche
        }
        return resultat.copy(measuredText = valeur, ok = ok, pointsAwarded = if (ok) critere.points else 0.0)
    }

    return when (critere.metric) {
        FlexibleMetricKind.TOTAL_RATION_QUANTITY -> nombre(rations.somme { it.quantity })
        FlexibleMetricKind.ENERGY_DENSITY -> nombre(densiteMoyenne(rations))
        FlexibleMetricKind.BEE_KCAL -> nombre(rations.firstNotNullOfOrNull { it.beeKcal })
        FlexibleMetricKind.ENERGY_INTAKE_KCAL -> nombre(rations.somme { it.energyTotalKcal })
        FlexibleMetricKind.PROTEIN_INTAKE_G -> nombre(rations.somme { it.proteins })
        FlexibleMetricKind.ANIMAL_WEIGHT_KG -> nombre(rations.firstOrNull()?.animalWeightKg)
        FlexibleMetricKind.NUTRIENT_TOTAL ->
            nombre(critere.nutrientLabel.trim().takeIf { it.isNotEmpty() }?.let { apportTotal(rations, it) })
        FlexibleMetricKind.RATION_COUNT -> nombre(rations.size.toDouble())
        FlexibleMetricKind.INGREDIENT_KEYWORDS ->
            texte(rations.flatMap { it.ingredients }.joinToString(" | ") { it.name })
        FlexibleMetricKind.ADVICE_KEYWORDS -> texte(copie.adviceText)
        FlexibleMetricKind.REFERENCE_ID -> texte(copie.referenceId.orEmpty(), exact = true)
    }
}
