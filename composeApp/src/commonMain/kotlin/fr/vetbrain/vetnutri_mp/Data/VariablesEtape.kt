package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.VariableKind

/**
 * Résolution unique du poids et des variables d'énergie utilisés pour calculer les besoins d'une
 * ration.
 *
 * - Ration principale (y compris la ration parente d'un plan) : poids effectif de la consultation
 *   (`idealWeight ?: weight`) et variables de la consultation.
 * - Étape de plan évolutif (ration rangée sous une ration parente) : poids propre de l'étape
 *   (null = poids réel `weight`, jamais le poids idéal) et variables fusionnées, celles de l'étape
 *   étant prioritaires sur celles de la consultation.
 */
object VariablesEtape {

    /** Vrai si la ration est une étape de plan évolutif (rangée sous une ration parente). */
    fun estEtape(ration: Ration?): Boolean = etape(ration) != null

    /** La [ration] si elle est une étape. */
    private fun etape(ration: Ration?): Ration? = ration?.takeIf { it.refRationParente != null }

    /** Poids (kg) à utiliser pour les calculs de la ration. */
    fun poidsEtape(consultation: ConsultationEv, ration: Ration?): Double? {
        val etape = etape(ration) ?: return consultation.effectiveWeight
        return etape.poids ?: consultation.weight
    }

    /** Variables supplémentaires : étape > consultation (une seule valeur par variable). */
    fun variablesFusionnees(
        consultation: ConsultationEv,
        ration: Ration?
    ): List<SupplementalvariableP> {
        val propres = etape(ration)?.suppVarp.orEmpty()
        if (propres.isEmpty()) return consultation.suppVarp
        val parVariable = LinkedHashMap<VariableKind, SupplementalvariableP>()
        consultation.suppVarp.forEach { sv -> sv.variable?.let { parVariable[it] = sv } }
        propres.forEach { sv -> sv.variable?.let { parVariable[it] = sv } }
        return parVariable.values.toList()
    }

    /**
     * Consultation « vue depuis l'étape » : copie dont le poids et les variables sont ceux de
     * l'étape, pour réutiliser tels quels les calculs écrits pour une consultation. Renvoie la
     * consultation elle-même si la ration n'est pas une étape.
     */
    fun consultationPourEtape(consultation: ConsultationEv, ration: Ration?): ConsultationEv {
        if (!estEtape(ration)) return consultation
        return consultation.copy(
            weight = poidsEtape(consultation, ration),
            idealWeight = null,
            suppVarp = variablesFusionnees(consultation, ration).toMutableList()
        )
    }

    /** Clé de cache stable pour un couple (poids, variables) d'étape. */
    fun signature(consultation: ConsultationEv, ration: Ration?): String {
        val poids = poidsEtape(consultation, ration)
        val vars =
            variablesFusionnees(consultation, ration)
                .mapNotNull { sv -> sv.variable?.let { "${it.label}=${sv.varue}" } }
                .sorted()
                .joinToString(",")
        return "$poids|$vars"
    }
}
