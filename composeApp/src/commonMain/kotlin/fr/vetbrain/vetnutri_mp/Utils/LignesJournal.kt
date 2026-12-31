package fr.vetbrain.vetnutri_mp.Utils

/** Lignes du journal d'un import ; celles des éléments refusés sont marquées, pour être reprises dans le résultat. */
object LignesJournal {
    private const val MARQUE = '\u0001'

    /** Ligne marquée comme un refus. */
    fun erreur(texte: String): String = MARQUE + texte

    /** Vrai pour une ligne marquée par [erreur]. */
    fun estErreur(ligne: String): Boolean = ligne.startsWith(MARQUE)

    /** Ligne sans sa marque. */
    fun texte(ligne: String): String = ligne.trimStart(MARQUE)
}
