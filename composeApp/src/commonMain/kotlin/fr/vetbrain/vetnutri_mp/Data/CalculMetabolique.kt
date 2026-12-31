package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Utils.ExpressionEvaluator

/**
 * Poids métabolique et besoin énergétique standard (BEE) à partir des équations BW et BEE d'un référentiel. Partagé
 * entre l'analyse d'une consultation et l'exploration multiration, pour qu'elles calculent exactement les mêmes
 * besoins.
 */
object CalculMetabolique {

    /**
     * Variables d'anciennes équations qu'aucun écran ne demande : valeur neutre. Toutes les autres se
     * saisissent et n'ont pas de valeur par défaut.
     */
    val valeursParDefaut = mapOf("BCS" to 5.0, "REI" to 1.0, "AF" to 1.0, "TE" to 1.0, "GE" to 1.0, "ME" to 1.0)

    /** Variables que l'équation cite et que ni [connues] ni une valeur neutre ne donnent. */
    fun variablesManquantes(equationScript: String, connues: Set<String>): List<String> =
        ExpressionEvaluator.extraireVariables(equationScript).filter { it !in connues && it !in valeursParDefaut }

    /** Poids métabolique par l'équation BW du référentiel ; null si l'équation ou une de ses variables est absente. */
    fun poidsMetabolique(
        poids: Double,
        reference: ReferenceEv,
        variablesSupp: List<SupplementalvariableP> = emptyList()
    ): Double? = evaluer(reference.equationBW, poids, variablesSupp)

    /**
     * Besoin énergétique standard par l'équation BEE du référentiel ; null si l'équation est absente ou si
     * une de ses variables n'est pas renseignée : comptée zéro, la semaine de gestation oubliée donnerait
     * à une chienne gestante le besoin d'entretien.
     */
    fun besoinEnergetiqueStandard(
        poids: Double,
        reference: ReferenceEv,
        variablesSupp: List<SupplementalvariableP> = emptyList()
    ): Double? =
        evaluer(reference.equationBEE, poids, variablesSupp, poidsMetabolique(poids, reference, variablesSupp))

    /**
     * Part du poids idéal (%) que représente un point de NEC. Cheval : 16 à 20 kg pour un cheval de
     * 500 kg selon le NRC (2007), donc 4 % ; 10 % lui ferait perdre plus de deux fois trop.
     */
    private fun pourcentParPointDeNec(espece: Espece?): Int = if (espece == Espece.CHEVAL) 4 else 10

    /** Poids idéal estimé (kg) à partir du poids et de la note d'état corporel sur 9, l'idéal étant 5. */
    fun estimerPoidsIdeal(poids: Double, nec: Int, espece: Espece?): Double =
        poids * 100 / (100 + (nec - 5) * pourcentParPointDeNec(espece))

    private fun evaluer(
        equation: Equation?,
        poids: Double,
        variablesSupp: List<SupplementalvariableP>,
        poidsMetabolique: Double? = null
    ): Double? {
        val script = equation?.equationScript?.ifEmpty { null } ?: return null
        val variables = BesoinsCalcules.variables(poids, poidsMetabolique, null, variablesSupp)
        if (variablesManquantes(script, variables.keys).isNotEmpty()) return null
        return ExpressionEvaluator.evaluer(script, valeursParDefaut + variables)?.takeIf { it.isFinite() }
    }
}
