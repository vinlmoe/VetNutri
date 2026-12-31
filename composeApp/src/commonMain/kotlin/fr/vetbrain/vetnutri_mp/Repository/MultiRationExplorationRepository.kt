package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.ExplorationEnregistree

/** Configurations d'exploration multiration enregistrées (nom, espèce, configuration JSON). */
interface MultiRationExplorationRepository {
    /** De la plus récente à la plus ancienne. */
    suspend fun getAllExplorations(): List<ExplorationEnregistree>

    suspend fun getExplorationById(uuid: String): ExplorationEnregistree?

    /** Crée ou remplace une exploration. */
    suspend fun saveExploration(exploration: ExplorationEnregistree)

    suspend fun deleteExploration(uuid: String)
}
