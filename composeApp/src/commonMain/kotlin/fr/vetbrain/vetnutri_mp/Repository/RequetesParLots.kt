package fr.vetbrain.vetnutri_mp.Repository

/** Lignes par requête ou par écriture : SQLite borne le nombre de paramètres d'une requête `IN`. */
internal const val TAILLE_LOT_SQL = 900

/** Lignes que [lire] rend pour des identifiants, sans doublon et par requêtes de [TAILLE_LOT_SQL] au plus. */
internal suspend fun <T> parLots(ids: Collection<String>, lire: suspend (List<String>) -> List<T>): List<T> =
    ids.distinct().chunked(TAILLE_LOT_SQL).flatMap { lire(it) }
