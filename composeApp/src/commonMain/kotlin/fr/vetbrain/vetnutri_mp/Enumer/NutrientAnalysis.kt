package fr.vetbrain.vetnutri_mp.Enumer

/** Rapports entre nutriments, sommes d'acides aminés et parts, calculés sur la ration. */
enum class NutrientAnalysis(
    override val coef: Int,
    override val unite: String,
    override val label: String
) : Nutrient {
    NaK(0, "", "KNA"),
    PCa(1, "", "CAP"),
    o6o3(2, "", "O6O3"),
    ZnCu(3, "", "ZNCU"),
    nonOsPhos(7, "%", "nonOsPhos"),
    nonOsProt(8, "%", "nonOsProt"),
    nonOsPP(9, "", "nonOsPP"),
    PhosphProt(4, "", "PROTP"),
    MethCys(5, "g", "METHCYS"),
    PhenTyr(6, "g", "PHENTYR"),
    // Étiquettes en « DM » : une version antérieure les prend pour la matière sèche, sans autre fin pour du potassium
    /** Fourrages dans la matière sèche de la ration, en % : un rapport, comme Ca/P. */
    PartFourrage(10, "", "PARTFOURRAGEDM"),
    /** Matière sèche apportée par les aliments du type « Fourrage » : ce que cite l'équation de [PartFourrage]. */
    MSFourrage(11, "g", "FOURRAGEDM");

    /** Acides aminés dont ce nutriment est la somme ; vide pour les autres. */
    val acidesAmines: List<AAEnum>
        get() = when (this) {
            MethCys -> listOf(AAEnum.METHIONINE, AAEnum.CYSTEINE)
            PhenTyr -> listOf(AAEnum.PHENYLALANINE, AAEnum.TYROSINE)
            else -> emptyList()
        }

    override val ue get() = if (unite == "g") UnitEnum.BUg else UnitEnum.NO

    override fun getMNE() = MainNutrientEnum.ANA

    companion object {
        /** Nutriments de cette liste qu'une équation peut citer. */
        val VARIABLES: List<NutrientAnalysis> = listOf(MSFourrage)
    }
}
