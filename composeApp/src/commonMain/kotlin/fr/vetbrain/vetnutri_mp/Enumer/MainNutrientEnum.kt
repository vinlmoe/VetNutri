package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/** Catégories de nutriments. */
enum class MainNutrientEnum(override val label: String) : Labelable {
    MIN("Minéraux"),
    ANA("Acides aminés"),
    MACRO("Macronutriments"),
    VITAM("Vitamines"),
    BASE("Base de données"),
    LIPID("Acides gras"),
    OTHER("Autres"),
    ENERGIE("Énergie"),
    NO("Aucun"),
    AMA("Acides aminés"),
    INGREDIENT("Ingrédients"),
    INDICAT("Indicateurs");

    override fun toString(): String = label
}
