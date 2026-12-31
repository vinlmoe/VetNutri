package fr.vetbrain.vetnutri_mp.Enumer

/** Macroéléments minéraux. */
enum class NutrientMacro(
    override val coef: Int,
    override val unite: String,
    override val ue: UnitEnum,
    override val label: String
) : Nutrient {
    CAL(0, "g", UnitEnum.BUg, "CAL"),
    PHOS(1, "g", UnitEnum.BUg, "PHOS"),
    MG(2, "g", UnitEnum.BUg, "MG"),
    NA(3, "g", UnitEnum.BUg, "NA"),
    K(4, "g", UnitEnum.BUg, "K"),
    CHL(5, "g", UnitEnum.BUg, "CHL");

    override fun getMNE() = MainNutrientEnum.MACRO
}
