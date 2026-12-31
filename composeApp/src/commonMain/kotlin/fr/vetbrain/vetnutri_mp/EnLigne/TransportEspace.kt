package fr.vetbrain.vetnutri_mp.EnLigne

import fr.vetbrain.vetnutri_mp.Sync.ChangementEnvoye
import fr.vetbrain.vetnutri_mp.Sync.EtatServeur
import fr.vetbrain.vetnutri_mp.Sync.ReponseEnvoi
import fr.vetbrain.vetnutri_mp.Sync.ReponseNouvelleVersion
import fr.vetbrain.vetnutri_mp.Sync.ReponseReception
import fr.vetbrain.vetnutri_mp.Sync.ReponseVisible
import kotlinx.serialization.json.JsonObject

/**
 * D'où viennent et où partent les lignes d'un [MagasinEnLigne] : le serveur, avec la session du
 * compte ([ClientApiEnLigne]), ou la mémoire de la page ([TransportMemoire], accès public).
 */
interface TransportEspace {
    /**
     * Ce qui a changé dans l'espace, en une petite demande ; null si le serveur ne sait pas le dire (tout
     * est alors relu).
     */
    suspend fun etat(espace: String): EtatServeur? = null

    /** Lignes changées depuis la révision [depuis] (0 : tout l'espace). */
    suspend fun recevoir(espace: String, depuis: Long, limite: Int = 2000): ReponseReception

    /** Envoi tout ou rien ; [revisionDeBase] : voir `CorpsEnvoi.baseRevision`. */
    suspend fun envoyer(espace: String, changements: List<ChangementEnvoye>, revisionDeBase: Long? = null): ReponseEnvoi

    /** Fiches de groupe visibles par l'espace ([empreinte] connue : `unchanged` si rien n'a changé). */
    suspend fun fichesVisibles(espace: String, empreinte: String?): ReponseVisible

    /** Nouvelle version d'une fiche personnelle citée (`{table, rowId, rows}`). */
    suspend fun nouvelleVersion(
            espace: String,
            table: String,
            rowId: String,
            contenu: JsonObject
    ): ReponseNouvelleVersion
}
