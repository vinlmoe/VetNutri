package fr.vetbrain.vetnutri_mp.Utils

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn

/** Instant présent, en millisecondes depuis 1970. */
fun maintenantMs(): Long = Clock.System.now().toEpochMilliseconds()

/** Date du jour sur l'appareil. */
fun aujourdhui(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())

/** Date et heure locales « jj/mm/aaaa hh:mm » d'un instant en millisecondes. */
fun dateHeureLisible(millis: Long): String =
    Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault()).enTexte()

/** Comme [dateHeureLisible] pour une date ISO 8601 du serveur ; le texte tel quel s'il est illisible. */
fun dateHeureIsoLisible(iso: String?): String {
    iso ?: return ""
    return try {
        dateHeureLisible(Instant.parse(iso).toEpochMilliseconds())
    } catch (e: IllegalArgumentException) {
        AppLog.d("TimeUtils", "Date illisible : $iso")
        iso
    }
}
