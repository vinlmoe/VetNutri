package fr.vetbrain.vetnutri_mp.Data

/** Besoin d'énergie d'une consultation et part qu'en couvre une ration (kcal par jour). */
internal object RationAnalysisCalculations {
    /** Produit de K1 à K5 et du coefficient d'ajustement ; un K non renseigné vaut 1. */
    fun calculerCoefficientGlobal(consultation: ConsultationEv?): Double {
        if (consultation == null) return 1.0
        return listOf(
            consultation.k1Value,
            consultation.k2Value,
            consultation.k3Value,
            consultation.k4Value,
            consultation.k5Value
        ).fold(consultation.coefficientAjustement) { produit, coefficient -> produit * (coefficient ?: 1.0) }
    }

    fun calculerBesoinApresK(besoinEnergetiqueStandard: Double?, coefficientGlobal: Double): Double? =
        besoinEnergetiqueStandard?.times(coefficientGlobal)

    /** Null si le besoin ou l'énergie complémentaire n'a pas pu être calculé. */
    fun calculerBesoinTotal(besoinApresK: Double?, energieAdditionnelle: Double?): Double? =
        energieAdditionnelle?.let { besoinApresK?.plus(it) }

    /** Part du besoin couverte (%) ; 0 si le besoin est inconnu. */
    fun calculerPourcentageCouverture(energieApportee: Double, besoinEnergetiqueTotal: Double?): Double =
        calculerCoefficientObserve(energieApportee, besoinEnergetiqueTotal) * 100.0

    /** K que suit réellement la ration (énergie apportée ÷ besoin standard) ; 0 si le besoin est inconnu. */
    fun calculerCoefficientObserve(energieApportee: Double, besoinEnergetiqueStandard: Double?): Double =
        if (besoinEnergetiqueStandard != null && besoinEnergetiqueStandard > 0.0) {
            energieApportee / besoinEnergetiqueStandard
        } else {
            0.0
        }
}

/** Éloignement d'une valeur à sa cible (besoin couvert, K attendu) : à 10 % près, à 20 % près, ou au-delà. */
enum class EcartCible {
    PROCHE, ACCEPTABLE, ELOIGNE;

    companion object {
        fun de(valeur: Double, cible: Double): EcartCible = when (valeur) {
            in cible * 0.9..cible * 1.1 -> PROCHE
            in cible * 0.8..cible * 1.2 -> ACCEPTABLE
            else -> ELOIGNE
        }
    }
}

/** Énergie d'une ration (kcal par jour) face au besoin de l'animal ; un besoin non calculé est null. */
internal data class BilanEnergetique(
    val besoinStandard: Double?,
    val energieAdditionnelle: Double?,
    val energieApportee: Double,
    val kCalcule: Double
) {
    val besoinTotal: Double? = RationAnalysisCalculations.calculerBesoinTotal(
        RationAnalysisCalculations.calculerBesoinApresK(besoinStandard, kCalcule), energieAdditionnelle
    )
    val couverture: Double = RationAnalysisCalculations.calculerPourcentageCouverture(energieApportee, besoinTotal)
    val kObserve: Double = RationAnalysisCalculations.calculerCoefficientObserve(energieApportee, besoinStandard)
    val loinDuBesoin: Boolean get() = energieLoinDuBesoin(energieApportee, couverture)
}
