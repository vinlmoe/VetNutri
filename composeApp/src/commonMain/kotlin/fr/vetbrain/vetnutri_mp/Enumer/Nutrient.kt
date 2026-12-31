package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/** Nutriment ou grandeur calculée, désigné par son étiquette dans la base, les fichiers et les équations. */
interface Nutrient : Labelable {
    /** Unité d'enregistrement. */
    val ue: UnitEnum

    /** Rang dans sa catégorie, enregistré dans les préférences d'affichage. */
    val coef: Int

    /** Unité affichée. */
    val unite: String

    /** Catégorie. */
    fun getMNE(): MainNutrientEnum
}
