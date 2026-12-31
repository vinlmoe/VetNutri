package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin

/**
 * Affichage des besoins d'une espèce. [nutrimentsSelectionnes] : catégorie ([MainNutrientEnum], par son nom) →
 * coefficients des nutriments cochés ; [equationsComplementaires] : nutriment → UUID d'équation.
 */
data class PreferencesEspece(
    val espece: String = Espece.CHIEN.name,
    val typeExpressionBesoinId: Int = TypeExpressionBesoin.DEFAULT.id,
    val nutrimentsSelectionnes: Map<String, List<Int>> = DefaultPreferencesConfig.NUTRIMENTS,
    val equationsComplementaires: Map<String, String> = emptyMap()
) {
    /** Unité dans laquelle les besoins sont exprimés. */
    fun getTypeExpressionBesoinEnum(): TypeExpressionBesoin = TypeExpressionBesoin.getById(typeExpressionBesoinId)

    /** Vrai si le nutriment est coché dans cette catégorie. */
    fun isNutrientSelected(category: String, nutrientId: Int): Boolean =
        nutrientId in nutrimentsSelectionnes[category].orEmpty()

    /** Les mêmes préférences, nutriment coché. */
    fun addNutrient(category: MainNutrientEnum, nutrientCoef: Int): PreferencesEspece {
        if (isNutrientSelected(category.name, nutrientCoef)) return this
        return avecSelection(category, nutrimentsSelectionnes[category.name].orEmpty() + nutrientCoef)
    }

    /** Les mêmes préférences, nutriment décoché. */
    fun removeNutrient(category: MainNutrientEnum, nutrientCoef: Int): PreferencesEspece {
        val coches = nutrimentsSelectionnes[category.name] ?: return this
        return avecSelection(category, coches - nutrientCoef)
    }

    private fun avecSelection(category: MainNutrientEnum, coefs: List<Int>): PreferencesEspece =
        copy(nutrimentsSelectionnes = nutrimentsSelectionnes + (category.name to coefs))
}

/** Préférences de toutes les espèces, et coordonnées du praticien imprimées sur ses documents. */
data class PreferencesApplication(
    val preferencesParEspece: Map<String, PreferencesEspece> = emptyMap(),
    val versionPreferences: Int = DefaultPreferencesConfig.DEFAULT_VERSION,
    val nomUtilisateur: String = "",
    val numeroOrdre: String = "",
    val adressePostale: String = "",
    val codePostal: String = "",
    val ville: String = "",
    val telephone: String = "",
    val email: String = ""
) {
    /** Préférences de l'espèce, celles par défaut si elle n'en a pas. */
    fun getPreferencesEspece(espece: Espece): PreferencesEspece =
        preferencesParEspece[espece.name] ?: DefaultPreferencesConfig.getDefaultPreferencesForSpecies(espece)

    /** Remplace les préférences de l'espèce [PreferencesEspece.espece]. */
    fun updatePreferencesEspece(preferences: PreferencesEspece): PreferencesApplication =
        copy(preferencesParEspece = preferencesParEspece + (preferences.espece to preferences))

    companion object {
        /** Préférences par défaut de toutes les espèces, sans coordonnées. */
        fun createDefault(): PreferencesApplication =
            PreferencesApplication(
                Espece.valuesExcept().associate {
                    it.name to DefaultPreferencesConfig.getDefaultPreferencesForSpecies(it)
                }
            )
    }
}
