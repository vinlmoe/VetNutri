package fr.vetbrain.vetnutri_mp.Enumer

/** Constituants de l'aliment et énergie. [color] : couleur du constituant dans les graphiques. */
enum class NutrientMain(
    override val coef: Int,
    override val unite: String,
    override val ue: UnitEnum,
    override val label: String,
    val color: String
) : Nutrient {
    HUMIDITE(0, "g", UnitEnum.BUg, "HUMIDITE", "#9CC9DD"),
    PROTEINE(1, "g", UnitEnum.BUg, "PROTEINE", "#008B8B"),
    LIPIDE(2, "g", UnitEnum.BUg, "LIPIDE", "#E0A030"),
    GLUCIDE(3, "g", UnitEnum.BUg, "GLUCIDE", "#C0645A"),
    ENA(4, "g", UnitEnum.BUg, "ENA", "#C0645A"),
    CELLULOSE(6, "g", UnitEnum.BUg, "CELLULOSE", "#527A3A"),
    CENDRE(7, "g", UnitEnum.BUg, "CENDRE", "#8C8C8C"),
    ENERGIE(8, "kcal", UnitEnum.KCAL, "ENERGIE", "#FF8C00"),
    SUCRE(9, "g", UnitEnum.BUg, "SUCRE", "#C3A900"),
    AMIDON(10, "g", UnitEnum.BUg, "AMIDON", "#820326"),
    FIBRESOL(11, "g", UnitEnum.BUg, "FIBRESOL", "#20C300"),
    FIBRETOT(12, "g", UnitEnum.BUg, "FIBRETOT", "#1A7D07"),
    NDF(13, "g", UnitEnum.BUg, "NDF", "#20C300"),
    ADF(14, "g", UnitEnum.BUg, "ADF", "#1A7D07"),
    ADL(16, "g", UnitEnum.BUg, "ADL", "#0F4A04"),
    DM(15, "g", UnitEnum.BUg, "DM", "#5DFFFA");

    override fun getMNE() = MainNutrientEnum.BASE
}
