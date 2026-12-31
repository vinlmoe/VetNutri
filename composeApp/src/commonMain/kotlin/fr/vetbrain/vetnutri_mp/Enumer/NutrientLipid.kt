package fr.vetbrain.vetnutri_mp.Enumer

/** Acides gras, en grammes, et cholestérol. `AG183` : 18 carbones, 3 doubles liaisons. */
enum class NutrientLipid(override val coef: Int, override val label: String) : Nutrient {
    AGSATURE(0, "AGSATURE"),
    AGMONO(1, "AGMONO"),
    AGPOLY(2, "AGPOLY"),
    AG40(3, "AG40"),
    AG60(4, "AG60"),
    AG80(5, "AG80"),
    AG100(6, "AG100"),
    AG120(7, "AG120"),
    AG140(8, "AG140"),
    AG160(9, "AG160"),
    AG180(10, "AG180"),
    AG181(11, "AG181"),
    AG182(12, "AG182"),
    AG183(13, "AG183"),
    AG204(14, "AG204"),
    AG205(15, "AG205"),
    AG226(16, "AG226"),
    CHOL(17, "CHOLES"),
    O3(18, "O3"),
    O6(19, "O6"),
    EPADHA(20, "EPADHA");

    override val unite = "g"
    override val ue = UnitEnum.BUg

    override fun getMNE() = MainNutrientEnum.LIPID
}
