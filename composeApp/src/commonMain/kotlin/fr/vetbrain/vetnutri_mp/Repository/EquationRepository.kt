package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.EquationSource

/** Équations enregistrées : celles des référentiels et celles de l'utilisateur. */
interface EquationRepository : EquationSource {
    /** Crée l'équation, ou remplace celle qui porte déjà son identifiant. */
    suspend fun saveEquation(equation: Equation)

    suspend fun updateEquation(equation: Equation)

    suspend fun deleteEquation(uuid: String)

    /** Supprime toutes les équations ; renvoie le nombre d'équations supprimées. */
    suspend fun clearAllEquations(): Int
}
