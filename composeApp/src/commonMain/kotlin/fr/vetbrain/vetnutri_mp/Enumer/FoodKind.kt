package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/** Types d'aliments. La base enregistre le rang : un type s'ajoute toujours à la fin. */
enum class FoodKind(val coef: Int, override val label: String) : Labelable {
    ALL(100, "all"),
    COMPLET(2, "complete"),
    COMPLEMENTAIRE(3, "complementary"),
    MEN(4, "household"),
    BARF(5, "barf"),

    /** Foin, herbe, ensilage ou paille : compte dans la part de fourrage d'une ration. */
    FOURRAGE(6, "forage"),

    /** Grain, son, tourteau, pulpe et autre coproduit. */
    MATIERE_PREMIERE(7, "feed material");

    /** Aliment complet ou complémentaire du commerce : l'équation et les coefficients de son énergie sont à part. */
    val industriel: Boolean get() = this == COMPLET || this == COMPLEMENTAIRE

    override fun toString() = label

    companion object {
        fun byCoef(coef: Int): FoodKind = entries.find { it.coef == coef } ?: MEN

        /** Types à attribuer à un aliment : [ALL] ne sert qu'aux filtres. */
        fun valuesExcept(): List<FoodKind> = entries.filter { it != ALL }
    }
}
