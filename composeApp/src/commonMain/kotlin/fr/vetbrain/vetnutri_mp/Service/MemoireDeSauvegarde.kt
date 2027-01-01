package fr.vetbrain.vetnutri_mp.Service

/**
 * Ce que la dernière sauvegarde automatique contient déjà, retenu d'un lancement à l'autre : une base restée telle
 * quelle n'est pas exportée de nouveau à chaque lancement.
 */
interface MemoireDeSauvegarde {
    /** État actuel de la base ; toute écriture le change. null s'il est inconnu : la base est alors sauvegardée. */
    fun etat(): String?

    /** Copie notée par [noter], si la base est encore dans l'état noté avec elle ; null sinon. */
    fun copieAJour(): String?

    /** Retient que [copie] contient la base dans l'état [etat]. */
    fun noter(etat: String, copie: String)
}
