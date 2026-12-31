package fr.vetbrain.vetnutri_mp.Utils

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.number

private val DATE_ISO = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})""")
private val DATE_FRANCAISE = Regex("""(\d{1,2})[/.\-](\d{1,2})[/.\-](\d{4})""")

private fun deuxChiffres(nombre: Int): String = nombre.toString().padStart(2, '0')

/** Date affichée à l'utilisateur, partout la même : 25/10/2026 (la forme ISO reste pour le stockage). */
fun LocalDate.enTexte(): String = "${deuxChiffres(day)}/${deuxChiffres(month.number)}/$year"

/** Date et heure affichées à l'utilisateur : 25/10/2026 09:05. */
fun LocalDateTime.enTexte(): String = "${date.enTexte()} ${deuxChiffres(hour)}:${deuxChiffres(minute)}"

/**
 * Date saisie par l'utilisateur : 25/10/2026 (aussi 25-10-2026, 25.10.2026, 5/3/2026) ou la forme
 * ISO 2026-10-25 ; null si le texte n'est pas une date valide.
 */
fun lireDate(texte: String): LocalDate? {
    val saisie = texte.trim()
    DATE_ISO.matchEntire(saisie)?.destructured?.let { (annee, mois, jour) -> return dateOuNull(annee, mois, jour) }
    val (jour, mois, annee) = DATE_FRANCAISE.matchEntire(saisie)?.destructured ?: return null
    return dateOuNull(annee, mois, jour)
}

private fun dateOuNull(annee: String, mois: String, jour: String): LocalDate? =
    try {
        LocalDate(annee.toInt(), mois.toInt(), jour.toInt())
    } catch (e: IllegalArgumentException) {
        null
    }
