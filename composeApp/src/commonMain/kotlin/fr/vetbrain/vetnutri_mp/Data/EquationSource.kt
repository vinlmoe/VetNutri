package fr.vetbrain.vetnutri_mp.Data

/**
 * Lecture des équations dont ont besoin les calculs : le domaine ne dépend pas du dépôt complet (écriture,
 * observation). [fr.vetbrain.vetnutri_mp.Repository.EquationRepository] l'implémente.
 */
interface EquationSource {
    suspend fun getAllEquations(): List<Equation>

    /** Équation d'identifiant [uuid], null si absente. */
    suspend fun getEquationById(uuid: String): Equation?
}
