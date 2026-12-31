package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Data.BesoinsCalcules
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind

/** Variables à saisir pour un animal, d'après les noms écrits dans les équations de ses référentiels. */
object VariablesEnergie {

    /**
     * Variables que demandent un référentiel et ses référentiels complémentaires (maladies).
     *
     * @param inclureEquationsNutritionnelles compte toutes les équations de nutriments du référentiel général (saisie
     * au niveau de la consultation). Faux pour une étape de plan évolutif : seules comptent les équations d'énergie,
     * d'énergie complémentaire (ENERCOMP) et de besoin (NEED).
     */
    fun variablesRequises(
        reference: ReferenceEv?,
        referencesComplementaires: List<ReferenceEv> = emptyList(),
        inclureEquationsNutritionnelles: Boolean = true
    ): List<VariableKind> {
        if (reference == null) return emptyList()
        val equations = listOfNotNull(
            reference.equationBW, reference.equationBEE, reference.equationDEcom, reference.equationDEraw,
            reference.equationME
        ) +
            (if (inclureEquationsNutritionnelles) reference.equationsNut else emptyList()) +
            (referencesComplementaires + reference).flatMap(BesoinsCalcules::equations) +
            referencesComplementaires.flatMap { it.equationsNut }.filter { it.kind == EquationKind.ENERCOMP }
        val noms = equations.flatMapTo(mutableSetOf()) { ExpressionEvaluator.extraireVariables(it.equationScript) }
        return VariableKind.entries
            .filter { (it.label in noms || it.variable in noms) && it !in BesoinsCalcules.calculees }
            .sortedBy { it.label }
    }

    /** Variables propres à une étape de plan évolutif (énergie, énergie complémentaire et besoins). */
    fun variablesEnergieRequises(
        reference: ReferenceEv?,
        referencesComplementaires: List<ReferenceEv> = emptyList()
    ): List<VariableKind> =
        variablesRequises(reference, referencesComplementaires, inclureEquationsNutritionnelles = false)
}
