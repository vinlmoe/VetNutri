package fr.vetbrain.vetnutri_mp.Utils

/** Ordre de deux versions « 1.2.3 », nombre par nombre : -1, 0 ou 1. Un segment absent ou illisible vaut 0. */
fun compareVersions(version1: String, version2: String): Int {
    fun segments(version: String) = version.split(".").map { it.toIntOrNull() ?: 0 }
    val segments1 = segments(version1)
    val segments2 = segments(version2)
    for (i in 0 until maxOf(segments1.size, segments2.size)) {
        val ordre = (segments1.getOrNull(i) ?: 0).compareTo(segments2.getOrNull(i) ?: 0)
        if (ordre != 0) return ordre
    }
    return 0
}
