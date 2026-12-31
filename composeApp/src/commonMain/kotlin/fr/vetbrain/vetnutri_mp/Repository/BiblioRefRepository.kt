package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import kotlinx.coroutines.flow.Flow

/** Références bibliographiques citées par les aliments, les équations et les référentiels. */
interface BiblioRefRepository {
    suspend fun getBiblioRefById(uuid: String): BiblioRef?

    /** Références lues dans la base à chaque collecte ; le flux se termine après les avoir données. */
    fun getAllBiblioRefs(): Flow<List<BiblioRef>>

    /** Crée la référence, ou remplace celle qui porte son identifiant ; un champ vide reçoit un texte par défaut. */
    suspend fun insertBiblioRef(biblioRef: BiblioRef)

    suspend fun updateBiblioRef(biblioRef: BiblioRef)

    suspend fun deleteBiblioRef(biblioRef: BiblioRef)

    /** Supprime toutes les références ; renvoie le nombre de références supprimées. */
    suspend fun clearAllBiblioRefs(): Int
}
