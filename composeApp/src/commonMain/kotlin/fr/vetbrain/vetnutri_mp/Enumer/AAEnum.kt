package fr.vetbrain.vetnutri_mp.Enumer

/** Acides aminés, enregistrés en g pour 100 g de protéines. */
enum class AAEnum(override val coef: Int, override val label: String) : Nutrient {
    ALANINE(0, "ALANINE"),
    ARGININE(1, "ARGININE"),
    ASPARAGINE(2, "ASPARAGINE"),
    ASPARATE(3, "ASPARATE"),
    CYSTEINE(4, "CYSTEINE"),
    GLUTAMATE(5, "GLUTAMATE"),
    GLUTAMINE(6, "GLUTAMINE"),
    GLYCINE(7, "GLYCINE"),
    HISTIDINE(8, "HISTIDINE"),
    ISOLEUCINE(9, "ISOLEUCINE"),
    LEUCINE(10, "LEUCINE"),
    LYSINE(11, "LYSINE"),
    METHIONINE(12, "METHIONINE"),
    PHENYLALANINE(13, "PHENYLALANINE"),
    PROLINE(14, "PROLINE"),
    PYRROLYSINE(15, "PYRROLYSINE"),
    SELENOCYSTEINE(16, "SELENOCYSTEINE"),
    SERINE(17, "SERINE"),
    THREONINE(18, "THREONINE"),
    TRYPTOPHANE(19, "TRYPTOPHANE"),
    TYROSINE(20, "TYROSINE"),
    VALINE(21, "VALINE");

    override val unite = "g"
    override val ue = UnitEnum.BUg

    override fun getMNE() = MainNutrientEnum.AMA
}
