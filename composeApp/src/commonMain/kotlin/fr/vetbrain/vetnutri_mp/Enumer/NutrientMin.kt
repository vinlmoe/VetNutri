package fr.vetbrain.vetnutri_mp.Enumer

/** Oligoéléments. */
enum class NutrientMin(
    override val coef: Int,
    override val unite: String,
    override val ue: UnitEnum,
    override val label: String
) : Nutrient {
    FE(0, "mg", UnitEnum.BUmg, "FE"),
    CU(1, "mg", UnitEnum.BUmg, "CU"),
    ZN(2, "mg", UnitEnum.BUmg, "ZN"),
    MN(3, "mg", UnitEnum.BUmg, "MN"),
    I(4, "µg", UnitEnum.BUmu, "I"),
    SE(5, "µg", UnitEnum.BUmu, "SE");

    override fun getMNE() = MainNutrientEnum.MIN
}
