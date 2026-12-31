package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlin.time.Instant

/** Dates utiles à la synchronisation. */
internal object DatesSync {
    private val ISO = Regex("""^(\d{4})-(\d{2})-(\d{2})""")
    private val FR = Regex("""^(\d{2})/(\d{2})/(\d{4})""")

    /** Jour d'une date du catalogue (`2026-08-01`, `04/07/2026`) sous la forme 20260801. */
    fun jour(texte: String?): Int? {
        val t = texte?.trim().orEmpty()
        val (annee, mois, jour) = ISO.find(t)?.destructured?.toList()
                ?: FR.find(t)?.destructured?.toList()?.reversed()
                ?: return null
        return annee.toInt() * 10000 + mois.toInt() * 100 + jour.toInt()
    }

    /** Instant ISO 8601 du serveur en millisecondes (null si illisible). */
    fun millisecondes(iso: String?): Long? = try {
        iso?.let { Instant.parse(it).toEpochMilliseconds() }
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        null
    }
}
