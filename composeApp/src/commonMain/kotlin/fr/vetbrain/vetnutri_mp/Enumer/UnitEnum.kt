package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/**
 * Unités d'enregistrement des nutriments. Seules deux unités de même famille se convertissent : [conv] donne la valeur
 * d'une unité dans l'unité de référence de sa famille (g, ou UI d'une vitamine).
 */
enum class UnitEnum(
    val displayName: String,
    private val id: Int,
    private val idFamily: Int,
    val conv: Double,
    override val label: String
) : Labelable {
    BUg("g", 1, 1, 1.0, "BUg"),
    BUmg("mg", 2, 1, 0.001, "BUmg"),
    BUmu("µg", 3, 1, 0.000001, "BUmu"),
    AUui("UI", 4, 2, 1.0, "AUui"),
    AUmu("µg", 5, 2, 3.33, "AUmu"),
    DUui("UI", 6, 3, 1.0, "DUui"),
    DUmu("µg", 7, 3, 40.0, "DUmu"),
    EUui("UI", 8, 4, 1.0, "EUui"),
    EUmg("mg", 9, 4, 1.0, "EUmg"),
    KCAL("kcal", 10, 6, 1.0, "KCAL"),
    NO("", 0, 5, 0.0, "NO");

    fun getID(): Int = id

    fun getIDFamily(): Int = idFamily

    companion object {
        /** Première unité affichée [name] ; [NO] à défaut. */
        fun fromDisplayName(name: String): UnitEnum = entries.find { it.displayName == name } ?: NO
    }
}
