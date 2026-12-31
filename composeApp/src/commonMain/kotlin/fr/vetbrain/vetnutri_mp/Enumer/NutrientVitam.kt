package fr.vetbrain.vetnutri_mp.Enumer

/** Vitamines et apparentés. [altLabels] : autres écritures de l'étiquette dans les fichiers. */
enum class NutrientVitam(
    override val coef: Int,
    override val unite: String,
    override val ue: UnitEnum,
    override val label: String,
    val altLabels: List<String> = emptyList()
) : Nutrient {
    VITA(0, "UI", UnitEnum.AUui, "VITA", listOf("VIT_A", "VITAMINE_A")),
    VITC(1, "mg", UnitEnum.BUmg, "VITC", listOf("VIT_C", "VITAMINE_C")),
    VITD(2, "UI", UnitEnum.DUui, "VITD", listOf("VIT_D", "VITAMINE_D")),
    VITE(3, "UI", UnitEnum.EUui, "VITE", listOf("VIT_E", "VITAMINE_E")),
    VITK(4, "mg", UnitEnum.BUmg, "VITK", listOf("VIT_K", "VITAMINE_K")),
    VITB1(5, "mg", UnitEnum.BUmg, "VITB1", listOf("VIT_B1", "VITAMINE_B1")),
    VITB2(6, "mg", UnitEnum.BUmg, "VITB2", listOf("VIT_B2", "VITAMINE_B2")),
    VITB3(7, "mg", UnitEnum.BUmg, "VITB3", listOf("VIT_B3", "VITAMINE_B3")),
    VITB5(8, "mg", UnitEnum.BUmg, "VITB5", listOf("VIT_B5", "VITAMINE_B5")),
    VITB6(9, "mg", UnitEnum.BUmg, "VITB6", listOf("VIT_B6", "VITAMINE_B6")),
    VITB8(10, "µg", UnitEnum.BUmu, "VITB8", listOf("VIT_B8", "VITAMINE_B8")),
    VITB9(11, "µg", UnitEnum.BUmu, "VITB9", listOf("VIT_B9", "VITAMINE_B9")),
    VITB12(12, "µg", UnitEnum.BUmu, "VITB12", listOf("VIT_B12", "VITAMINE_B12")),
    CHOLINE(13, "mg", UnitEnum.BUmg, "CHOLINE"),
    RETINOL(14, "µg", UnitEnum.BUmu, "RETINOL"),
    BETACAR(15, "µg", UnitEnum.BUmu, "BETACAR");

    override fun getMNE() = MainNutrientEnum.VITAM
}
