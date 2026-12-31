package fr.vetbrain.vetnutri_mp.DataBase

import androidx.room.PooledConnection
import androidx.sqlite.SQLiteStatement

internal fun SQLiteStatement.texte(i: Int): String? = if (isNull(i)) null else getText(i)

internal fun SQLiteStatement.entier(i: Int): Long? = if (isNull(i)) null else getLong(i)

/** Lit chaque ligne du résultat par [lire]. */
internal inline fun <T> SQLiteStatement.lignes(lire: (SQLiteStatement) -> T): List<T> = buildList {
    while (step()) add(lire(this@lignes))
}

/** Lie [valeurs] aux paramètres de l'instruction, dans l'ordre ; un booléen devient 0 ou 1. */
internal fun SQLiteStatement.lier(valeurs: List<Any?>) = valeurs.forEachIndexed { i, v ->
    val index = i + 1
    when (v) {
        null -> bindNull(index)
        is Long -> bindLong(index, v)
        is Int -> bindLong(index, v.toLong())
        is Double -> bindDouble(index, v)
        is Boolean -> bindLong(index, if (v) 1L else 0L)
        else -> bindText(index, v.toString())
    }
}

/** Exécute [sql], paramètres [valeurs] liés. */
internal suspend fun PooledConnection.executer(sql: String, vararg valeurs: Any?) {
    usePrepared(sql) { s ->
        s.lier(valeurs.asList())
        s.step()
    }
}

/** Premier nombre rendu par la requête (`COUNT(*)`, `changes()`…). */
internal suspend fun PooledConnection.compter(sql: String): Int = usePrepared(sql) { s ->
    s.step()
    s.getLong(0).toInt()
}

/** Nombre de lignes touchées par la dernière écriture de la connexion. */
internal suspend fun PooledConnection.changements(): Int = compter("SELECT changes()")
