package fr.vetbrain.vetnutri_mp.Enumer

/** Grandeurs énergétiques calculées : énergie de l'aliment, besoins, coefficients et poids métabolique. */
enum class NutrientEnergy(
    override val coef: Int,
    override val unite: String,
    override val label: String
) : Nutrient {
    TOT(0, "kcal", "TOT"),
    DE(1, "kcal/100 g", "DE"),
    DEDM(2, "kcal/100 g", "DEDM"),
    K(4, "", "Kener"),
    PERC(4, "%", "PERC"),
    BEE(4, "kcal", "BEE"),
    BE(4, "kcal", "BE"),
    MW(4, "kg", "MW"),
    KPRED(4, "", "KPRED");

    override val ue = UnitEnum.NO

    override fun getMNE() = MainNutrientEnum.ENERGIE
}
