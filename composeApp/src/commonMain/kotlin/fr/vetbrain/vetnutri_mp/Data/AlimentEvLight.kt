package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim

/** Aliment réduit à ce qu'affichent et filtrent les listes : chargé pour toute la base, sans les teneurs. */
data class AlimentEvLight(
    val uuid: String,
    val nom: String? = null,
    val brand: String? = null,
    val group: GroupAlim? = null,
    val typeAliment: FoodKind? = null,
    val gamme: String? = null,
    val especes: List<String> = emptyList(),
    val indicat: List<AlimIndic> = emptyList(),
    val deprecated: Boolean = false,
    val dataB: String? = null
)
