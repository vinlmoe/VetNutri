package fr.vetbrain.vetnutri_mp.Enumer

/** Sucres simples, fibres fermentescibles (FOS, MOS) et autres nutriments sans catégorie propre. */
enum class NutrientOther(
    override val coef: Int,
    override val unite: String,
    override val ue: UnitEnum,
    override val label: String
) : Nutrient {
    TAURINE(0, "g", UnitEnum.BUg, "TAURINE"),
    CARNITINE(1, "mg", UnitEnum.BUmg, "CARNITINE"),
    FOS(2, "g", UnitEnum.BUg, "FOS"),
    MOS(3, "g", UnitEnum.BUg, "MOS"),
    SUCR(5, "g", UnitEnum.BUg, "SACC"),
    FRUCT(6, "g", UnitEnum.BUg, "FRUCT"),
    LACT(7, "g", UnitEnum.BUg, "LACTO"),
    MALT(8, "g", UnitEnum.BUg, "MALT"),
    AcOx(9, "mg", UnitEnum.BUmg, "AcOx"),
    GAL(10, "g", UnitEnum.BUg, "GAL"),
    GLUCOSE(11, "g", UnitEnum.BUg, "GLUCOSE"),
    DEXTROSE(12, "g", UnitEnum.BUg, "DEXTROSE");

    override fun getMNE() = MainNutrientEnum.OTHER
}
