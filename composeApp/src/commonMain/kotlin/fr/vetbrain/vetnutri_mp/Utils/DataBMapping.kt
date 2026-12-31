package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Localization.translate

/** Bases dont viennent les aliments ; [code] est ce qui est enregistré dans leur champ « dataB ». */
enum class DataB(val code: String, private val nomPropre: String? = null) {
    CIQUAL("0", "CIQUAL"),
    FCEN("1", "FCEN"),
    PETFOOD_DIVERS("2"),
    GENERIQUE("4"),
    ALIMENT_BARF("5"),
    VETFOOD_2024("VF24", "VetFood 2024"),
    VETFOOD_2026("VF2026", "VetFood 2026"),
    CHEVAL("CHEVAL"),
    FEEDIPEDIA("FEEDIPEDIA", "Feedipedia");

    /** Nom propre de la base, ou nom traduit. */
    val displayName: String
        get() = nomPropre ?: translate("donnees.base.$name")

    companion object {
        /** Base de ce code ; null s'il est vide ou inconnu. */
        fun fromCode(code: String?): DataB? = code?.trim()?.let { cherche -> entries.find { it.code == cherche } }

        /** Nom de la base de ce code ; le code lui-même s'il est inconnu. */
        fun getDisplayName(code: String?): String =
            if (code.isNullOrBlank()) translate("donnees.baseInconnue") else fromCode(code)?.displayName ?: code

        /** Nom de chaque base, par code. */
        fun getAllMappings(): Map<String, String> = entries.associate { it.code to it.displayName }
    }
}
