package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.ReferenceEv

/** Référentiels nutritionnels ([ReferenceEv]). Implémentation Room : [DatabaseReferenceEvRepository]. */
interface ReferenceEvRepositoryInterface {

    /** Tous les référentiels complets ; liste vide si la base est illisible (erreur journalisée). */
    suspend fun getAllReferenceEv(): List<ReferenceEv>

    /** Nombre de référentiels ; 0 si la base est illisible (erreur journalisée). */
    suspend fun getReferencesCount(): Int

    /** Référentiel complet ; null s'il n'existe pas ou si la base est illisible (erreur journalisée). */
    suspend fun getReferenceEvById(id: String): ReferenceEv?

    /** Enregistre un nouveau référentiel et renvoie son identifiant ; celui qui le porte déjà est remplacé. */
    suspend fun saveReferenceEv(referenceEv: ReferenceEv): String

    /** Remplace la fiche, les équations liées, les coefficients K et les seuils d'un référentiel existant. */
    suspend fun updateReferenceEv(referenceEv: ReferenceEv)

    suspend fun deleteReferenceEv(id: String)

    /** [saveReferenceEv] sans exception : false si la base refuse (erreur journalisée). */
    suspend fun create(reference: ReferenceEv): Boolean

    /** [updateReferenceEv] sans exception : false si la base refuse (erreur journalisée). */
    suspend fun update(reference: ReferenceEv): Boolean

    /** [deleteReferenceEv] sans exception : false si la base refuse (erreur journalisée). */
    suspend fun delete(id: String): Boolean

    /** Supprime tous les référentiels ; renvoie le nombre de référentiels supprimés. */
    suspend fun clearAllReferences(): Int
}
