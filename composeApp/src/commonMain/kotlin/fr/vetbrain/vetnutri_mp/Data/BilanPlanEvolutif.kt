package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.EquationEvaluator

/**
 * Bilan d'une étape : poids utilisé, besoin total (K + complémentaire), apport énergétique, et
 * apport en % des bornes basses (MIN/OPTIMIN) et hautes (MAX/OPTIMAX), par label de nutriment.
 */
data class BilanEtape(
    val poids: Double?,
    val besoinTotal: Double?,
    val energieApportee: Double,
    val couverturesMin: Map<String, PositionReference> = emptyMap(),
    val positionsMax: Map<String, PositionReference> = emptyMap()
)

/** Bilans des plans évolutifs d'une consultation (calcul pur, sans état ni base). */
object BilanPlanEvolutif {

    /**
     * Bilan de chaque ration des plans (rations parentes et étapes), indexé par UUID. Chaque
     * étape est calculée avec son poids et ses variables ([VariablesEtape]) ; sans [reference],
     * seul l'apport énergétique est connu.
     */
    suspend fun calculer(
        consultation: ConsultationEv,
        reference: ReferenceEv?,
        referencesMaladies: List<ReferenceEv>,
        equations: EquationSource?
    ): Map<String, BilanEtape> =
        consultation.rations
            .filter { it.refRationParente != null || PlanEvolutif.aUnPlan(consultation, it) }
            .associate { it.uuid to bilanEtape(consultation, it, reference, referencesMaladies, equations) }

    private suspend fun bilanEtape(
        consultation: ConsultationEv,
        etape: Ration,
        reference: ReferenceEv?,
        maladies: List<ReferenceEv>,
        equations: EquationSource?
    ): BilanEtape {
        val vue = VariablesEtape.consultationPourEtape(consultation, etape)
        val poids = vue.effectiveWeight
        val apport = etape.getDensiteEnergetiqueMoyenne(reference, equations) * etape.getQuantiteTotale()
        if (reference == null) return BilanEtape(poids, null, apport)

        val bee = poids?.let { CalculMetabolique.besoinEnergetiqueStandard(it, reference, vue.suppVarp) }
        val mw = poids?.let { CalculMetabolique.poidsMetabolique(it, reference, vue.suppVarp) }
        val besoin = bee?.let { standard ->
            val apresK = standard * RationAnalysisCalculations.calculerCoefficientGlobal(vue)
            EquationEvaluator.calculerEnergieAdditionnelle(
                referencesMaladies = maladies,
                poidsCorps = poids,
                besoinEnergetiqueApresK = apresK,
                besoinEnergetiqueStandard = standard,
                poidsMetabolique = mw,
                variablesSupp = vue.suppVarp,
                ration = etape,
                referenceEv = reference,
                equations = equations
            )?.let { apresK + it }
        }
        // Bornes converties avec le BEE brut, comme l'écran d'analyse et le PDF ; nutriments sans donnée ignorés
        val valeurs =
            equations?.let { analyserValeursNutritionnellesRationAvecEquations(etape, it, reference) }
                ?: analyserValeursNutritionnellesRation(etape)
        fun vuePar(referentiel: ReferenceEv) = referentiel.avecBesoinsCalcules(poids, mw, bee, vue.suppVarp)
        val (couverturesMin, positionsMax) = calculerPositionsReferences(
            valeurs = valeurs.values.filter { it.valeur > 0.0 },
            referenceUtilisee = vuePar(reference),
            besoinEnergetiqueEntretien = bee,
            poidsAnimal = poids,
            poidsMetabolique = mw,
            matiereSecheKg = etape.matiereSecheKg(),
            referencesMaladies = maladies.map(::vuePar)
        )
        return BilanEtape(poids, besoin, apport, couverturesMin, positionsMax)
    }
}
