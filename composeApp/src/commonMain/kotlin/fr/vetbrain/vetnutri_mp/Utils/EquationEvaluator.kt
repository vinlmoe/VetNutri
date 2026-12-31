package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.BesoinsCalcules
import fr.vetbrain.vetnutri_mp.Data.CalculMetabolique
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Data.apportTotal
import fr.vetbrain.vetnutri_mp.Data.cumuler
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import kotlin.math.pow

/** Équations d'un référentiel appliquées à un aliment, à une ration ou à un animal. */
object EquationEvaluator {

    /** Besoin d'entretien du chien (kcal par kg de poids métabolique), sans équation du référentiel. */
    private const val ENTRETIEN_CHIEN = 130.0

    /** Ce que l'animal donnerait à une équation qui ne dépend que de l'aliment ou de la ration. */
    private val SANS_ANIMAL =
        mapOf(VariableKind.BW.label to 0.0, VariableKind.BEE.label to 0.0, VariableKind.MW.label to 0.0)

    /**
     * Donne à la cellulose et à l'ENA absentes de la fiche la valeur que les équations complémentaires du référentiel
     * en déduisent. Une teneur connue ne se recalcule jamais, même nulle : un poisson sans glucides compterait sinon en
     * glucides la part que son analyse n'explique pas. La cellulose (approchée par la fibre totale) passe avant l'ENA,
     * dont l'équation la soustrait : sinon la fibre serait comptée deux fois dans l'énergie. Seules les équations du
     * référentiel servent.
     */
    private fun completerAbsents(
        variables: MutableMap<String, Double>,
        aliment: AlimentEv,
        referenceEv: ReferenceEv?,
        enaDeduite: Double? = null
    ) {
        val equations = referenceEv?.equationsNut.orEmpty()
            .filter { it.kind == EquationKind.COMPLEMENTARY_NUTRIENT && it.equationScript.isNotBlank() }
        for (nutriment in listOf(NutrientMain.CELLULOSE, NutrientMain.ENA)) {
            if (aliment.getNutrient(nutriment) != null) continue
            if (nutriment == NutrientMain.ENA && enaDeduite != null) {
                variables[nutriment.label] = enaDeduite
                continue
            }
            equations.filter { it.nutrient?.label == nutriment.label }
                .cumuler { ExpressionEvaluator.evaluer(it.equationScript, variables) }
                ?.takeIf { it.isFinite() }?.let { variables[nutriment.label] = it.coerceAtLeast(0.0) }
        }
    }

    /** Teneurs connues d'un aliment que ses équations peuvent citer ; une variable absente y vaut zéro. */
    private fun teneursCitables(aliment: AlimentEv): MutableMap<String, Double> {
        val variables = mutableMapOf<String, Double>()
        VariablesEquation.nutrimentsStandard.forEach { nutriment ->
            aliment.getNutrient(nutriment)?.takeIf { it.isFinite() }?.let { variables[nutriment.label] = it }
        }
        aliment.valMap.forEach { (nutriment, teneur) ->
            if (nutriment is CustomNutrient) variables[nutriment.label] = teneur.value
        }
        return variables
    }

    /**
     * Énergie (kcal pour 100 g) que donne [equation] à un aliment, d'après ses teneurs et celles que le référentiel en
     * déduit ([completerAbsents]) ; null si le calcul échoue. Le même calcul sert à la ration et à la fiche de
     * l'aliment.
     */
    fun energieParEquation(
        aliment: AlimentEv,
        equation: Equation,
        referenceEv: ReferenceEv?,
        enaDeduite: Double? = null
    ): Double? {
        val variables = teneursCitables(aliment)
        completerAbsents(variables, aliment, referenceEv, enaDeduite)
        return ExpressionEvaluator.evaluer(equation.equationScript, variables)
            ?.takeIf { it.isFinite() }?.coerceAtLeast(0.0)
    }

    /**
     * Rapport d'une ration donné par une équation, d'après les apports de tous ses aliments (équations complémentaires
     * comprises) ; null si le calcul échoue. Seuls les nutriments que l'équation cite sont sommés.
     */
    suspend fun evaluerRapportRation(
        expression: String,
        ration: Ration,
        equations: EquationSource,
        referenceEv: ReferenceEv? = null
    ): Double? {
        val apports = apportsCites(
            VariablesEquation.nutrimentsStandard, listOf(expression), ration, equations, referenceEv
        )
        return ExpressionEvaluator.evaluer(expression, SANS_ANIMAL + apports + apportsPersonnels(ration))
    }

    /** Apport de la ration en chaque nutriment que citent ces équations, par étiquette. */
    private suspend fun apportsCites(
        nutriments: List<Nutrient>,
        scripts: List<String>,
        ration: Ration,
        equations: EquationSource?,
        referenceEv: ReferenceEv?
    ): Map<String, Double> {
        val cites = scripts.flatMap(ExpressionEvaluator::extraireVariables).toSet()
        return nutriments.filter { it.label in cites }
            .associate { it.label to ration.alimentMutableList.apportTotal(it, equations, referenceEv) }
    }

    /**
     * Énergie d'un aliment (kcal pour 100 g) : celle de sa fiche, sinon celle de l'équation que [referenceEv] prévoit
     * pour son type ; null si ni l'une ni l'autre ne la donne. Aucune autre équation de la base ne sert.
     */
    suspend fun calculerEnergiePour100g(
        aliment: AlimentRation,
        equations: EquationSource,
        referenceEv: ReferenceEv? = null
    ): Double? {
        val fiche = aliment.aliment ?: return null
        fiche.energieDeLaFiche(referenceEv?.espece)?.let { return it }
        val equation = referenceEv?.equationEnergie(fiche.typeAliment) ?: return null
        // ENA absente : même valeur que dans l'analyse de la ration, équation relue en base comprise
        val ena =
            if (fiche.getNutrient(NutrientMain.ENA) != null) null
            else aliment.getNutrientWithComplementary(NutrientMain.ENA, equations, referenceEv)
        return energieParEquation(fiche, equation, referenceEv, ena)
    }

    /** Énergie apportée par toute la ration (kcal) ; un aliment dont l'énergie est inconnue compte pour zéro. */
    suspend fun calculerApportEnergetiqueRation(
        ration: Ration,
        equations: EquationSource,
        referenceEv: ReferenceEv? = null
    ): Double = ration.alimentMutableList.sumOf {
        (calculerEnergiePour100g(it, equations, referenceEv) ?: 0.0) * (it.quantite / 100.0)
    }

    /**
     * Énergie complémentaire des référentiels de maladie : somme de leurs équations ENERCOMP, jamais
     * négative ; 0 sans équation ou si une évaluation échoue. Null si une équation cite une variable de
     * l'animal qui n'est pas renseignée (distance d'un déplacement) : le besoin n'est alors pas connu.
     */
    suspend fun calculerEnergieAdditionnelle(
        referencesMaladies: List<ReferenceEv>,
        poidsCorps: Double,
        besoinEnergetiqueApresK: Double,
        besoinEnergetiqueStandard: Double,
        poidsMetabolique: Double?,
        variablesSupp: List<SupplementalvariableP> = emptyList(),
        ration: Ration,
        referenceEv: ReferenceEv? = null,
        equations: EquationSource? = null
    ): Double? {
        val scripts = equationsComplement(referencesMaladies).map { it.equationScript }
        if (scripts.isEmpty()) return 0.0
        val variables = variablesComplement(
            scripts, poidsCorps, besoinEnergetiqueApresK, besoinEnergetiqueStandard, poidsMetabolique, variablesSupp
        ) ?: return null
        val apports =
            apportsCites(VariablesEquation.nutriments(), scripts, ration, equations, referenceEv)
        return sommeComplement(scripts, variables + apports)
    }

    /**
     * Même énergie avant de connaître la ration de l'animal, que donne justement son besoin (troupeau) : les
     * équations qui citent la ration ([citeLaRation]) n'y sont pas comptées, à l'appelant de le dire.
     */
    fun energieAdditionnelleSansRation(
        referencesMaladies: List<ReferenceEv>,
        poidsCorps: Double,
        besoinEnergetiqueApresK: Double,
        besoinEnergetiqueStandard: Double,
        poidsMetabolique: Double?,
        variablesSupp: List<SupplementalvariableP>
    ): Double? {
        val scripts = equationsComplement(referencesMaladies).filterNot(::citeLaRation).map { it.equationScript }
        if (scripts.isEmpty()) return 0.0
        return variablesComplement(
            scripts, poidsCorps, besoinEnergetiqueApresK, besoinEnergetiqueStandard, poidsMetabolique, variablesSupp
        )?.let { sommeComplement(scripts, it) }
    }

    /** Équations d'énergie complémentaire (ENERCOMP) des référentiels de maladie. */
    fun equationsComplement(referencesMaladies: List<ReferenceEv>): List<Equation> =
        referencesMaladies.flatMap { it.equationsNut }
            .filter { it.kind == EquationKind.ENERCOMP && it.equationScript.isNotBlank() }

    /** Vrai si [equation] cite un nutriment, donc la ration. */
    fun citeLaRation(equation: Equation): Boolean =
        ExpressionEvaluator.extraireVariables(equation.equationScript).any(VariablesEquation::estNutriment)

    /**
     * Ce que l'animal donne à ces équations ; null si l'une cite une variable que l'on n'a pas, poids métabolique
     * compris.
     */
    private fun variablesComplement(
        scripts: List<String>,
        poidsCorps: Double,
        besoinEnergetiqueApresK: Double,
        besoinEnergetiqueStandard: Double,
        poidsMetabolique: Double?,
        variablesSupp: List<SupplementalvariableP>
    ): Map<String, Double>? {
        val besoin = listOf(VariableKind.BE.label, VariableKind.BE.variable).associateWith { besoinEnergetiqueApresK }
        val variables =
            BesoinsCalcules.variables(poidsCorps, poidsMetabolique, besoinEnergetiqueStandard, variablesSupp) + besoin
        return variables.takeIf {
            scripts.all { script ->
                CalculMetabolique.variablesManquantes(script, variables.keys).all(VariablesEquation::estNutriment)
            }
        }
    }

    private fun sommeComplement(scripts: List<String>, variables: Map<String, Double>): Double {
        val connues = CalculMetabolique.valeursParDefaut + variables
        return scripts.sumOf { ExpressionEvaluator.evaluer(it, connues)?.takeIf(Double::isFinite) ?: 0.0 }
            .coerceAtLeast(0.0)
    }

    /**
     * Teneur (pour 100 g) qu'une équation donne à un aliment, d'après ses teneurs ; null si le calcul échoue. La
     * cellulose et l'ENA absentes sont d'abord déduites, comme pour l'énergie : l'équation de l'ENA soustrait la
     * cellulose, celle de l'amidon inconnu du cheval cite l'ENA. Sans récursivité.
     */
    fun evaluerBesoinNutritionnelPourAliment(
        expression: String,
        aliment: AlimentRation,
        referenceEv: ReferenceEv? = null
    ): Double? {
        val variables = SANS_ANIMAL.toMutableMap()
        aliment.aliment?.let { fiche ->
            variables += teneursCitables(fiche)
            completerAbsents(variables, fiche, referenceEv)
        }
        return ExpressionEvaluator.evaluer(expression, variables)?.takeIf { it.isFinite() }
    }

    /** Besoin d'entretien d'un chien de [poidsCorps] kg (kcal par jour), quand le référentiel n'a pas d'équation. */
    fun calculerBesoinEnergetiqueBase(poidsCorps: Double): Double = ENTRETIEN_CHIEN * poidsCorps.pow(0.75)

    /**
     * Apports de la ration en nutriments personnalisés, lus dans les fiches. Deux fiches peuvent porter le même
     * nutriment sous deux objets différents : l'étiquette fait foi.
     */
    private fun apportsPersonnels(ration: Ration): Map<String, Double> =
        ration.alimentMutableList.flatMap { it.aliment?.valMap?.keys.orEmpty() }
            .filterIsInstance<CustomNutrient>().map { it.label }.distinct()
            .associateWith { etiquette ->
                ration.alimentMutableList.sumOf { ligne ->
                    val teneur = ligne.aliment?.valMap?.entries
                        ?.find { it.key.label.equals(etiquette, ignoreCase = true) }?.value?.value ?: 0.0
                    (teneur * ligne.quantite) / 100.0
                }
            }
}
