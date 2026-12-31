package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Data.ConformiteStatus
import fr.vetbrain.vetnutri_mp.Localization.enFrancais
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.virguleDecimale
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Utils.sansZerosFinaux
import fr.vetbrain.vetnutri_mp.Utils.texteDecimal
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number

/** Erreur à montrer telle quelle dans le document ou la macro qui a fait la demande. */
internal class ErreurModule(message: String) : Exception(message)

internal const val INSECABLE = "\u00a0"

/** « — » : ce qui n'est pas renseigné, dans un tableau comme dans un document. */
internal const val ABSENT = "—"

/** Nombre dans la langue de l'interface ; sans [decimales], la précision suit la grandeur, comme dans l'application. */
internal fun nombre(x: Double, decimales: Int? = null, zeros: Boolean = true): String {
    if (!x.isFinite()) return ABSENT
    val a = abs(x)
    val d = decimales ?: when {
        a == 0.0 || a >= 100 -> 0
        a >= 10 -> 1
        a >= 0.1 -> 2
        a >= 0.01 -> 3
        else -> 4
    }
    // Une somme de décimaux tombe à un cheveu de sa valeur : 0,765 s'écrit 0,77, comme dans le paquet R
    val arrondi = (a * (1 + 1e-12) * 10.0.pow(d)).roundToLong()
    var texte = texteDecimal(arrondi, d)
    if (!zeros) texte = sansZerosFinaux(texte)
    if (a >= 10000) {
        val entier = texte.substringBefore('.')
        texte = entier.reversed().chunked(3).joinToString(INSECABLE).reversed() + texte.removePrefix(entier)
    }
    texte = virguleDecimale(texte)
    return if (x < 0 && arrondi > 0) "−$texte" else texte
}

internal fun avecUnite(texte: String, unite: String): String = if (unite.isBlank()) texte else texte + INSECABLE + unite

/** Poids au dixième de kilo, au centième pour un petit animal ([plusGrand] : le plus grand de la série). */
internal fun poidsLisible(poids: Double, plusGrand: Double = poids): String =
    nombre(poids, if (plusGrand < 10) 2 else 1)

/** Nombre lu par un programme (R, LaTeX, macro) : point décimal, sans décimale inutile. */
internal fun nombreBrut(x: Double): String {
    val entier = x.roundToLong()
    return if (x == entier.toDouble() && abs(x) < 1e15) entier.toString() else x.toString()
}

/** « 40 % » en français, « 40% » ailleurs. */
internal fun pour100(x: Double, decimales: Int? = 0): String =
    nombre(x, decimales, zeros = decimales != null) + if (enFrancais()) "$INSECABLE%" else "%"

/** Note qui cite ce dont les données manquent, [max] noms au plus ; null si rien ne manque. */
internal fun noteSansDonnee(noms: List<String>, max: Int = Int.MAX_VALUE): String? {
    if (noms.isEmpty()) return null
    return translate("documents.note.sansDonnee", noms.take(max).joinToString(", ") + if (noms.size > max) "…" else "")
}

internal fun dateCourte(date: LocalDate?): String = date?.enTexte() ?: ABSENT

/** Nom du mois de [date] dans la liste traduite [cle]. */
private fun nomDuMois(cle: String, date: LocalDate): String = translate(cle).split(',')[date.month.number - 1]

internal fun dateLongue(date: LocalDate): String {
    val jour = if (date.day == 1) translate("documents.premierDuMois") else date.day.toString()
    return translate("documents.dateLongue", jour, nomDuMois("documents.mois", date), date.year.toString())
        .replace(" ", INSECABLE)
}

internal fun moisCourt(date: LocalDate): String =
    translate("documents.moisAnnee", nomDuMois("documents.moisCourts", date), date.year.toString())

/** Âge à une date : ans à partir de deux ans, mois, puis jours. */
internal fun age(naissance: LocalDate?, le: LocalDate?): String? {
    if (naissance == null || le == null || le < naissance) return null
    val entame = if (le.day < naissance.day) 1 else 0
    val mois = 12 * (le.year - naissance.year) + le.month.number - naissance.month.number - entame
    return when {
        mois >= 24 -> translate("documents.age.ans", (mois / 12).toString())
        mois >= 1 -> translate("documents.age.mois", mois.toString())
        else -> naissance.daysUntil(le).let { jours ->
            // Zéro est au singulier en français
            val singulier = jours == 1 || jours == 0 && enFrancais()
            translate(if (singulier) "documents.age.jour" else "documents.age.jours", jours.toString())
        }
    }.replace(" ", INSECABLE)
}

/** Apport écrit : « ≥ » devant un minimum, tiret sans donnée. */
internal fun LigneAnalyse.apportEcrit(): String =
    if (sansDonnee || !valeur.isFinite()) ABSENT else (if (minimum) "≥$INSECABLE" else "") + nombre(valeur)

/**
 * Statut en toutes lettres. Une teneur inconnue n'est pas une carence : l'application la compte pour
 * zéro, le document le dit.
 */
internal fun LigneAnalyse.statutEcrit(): String = when {
    sansDonnee -> translate("documents.statut.nonRenseigne")
    !aSeuil -> translate("documents.statut.sansSeuil")
    incomplet -> translate("documents.statut.incomplet")
    carence && statut == ConformiteStatus.CARENCE_MALADIE -> translate("documents.statut.sousMinimumMaladie")
    exces && statut == ConformiteStatus.EXCES_MALADIE -> translate("documents.statut.dessusMaximumMaladie")
    carence -> if (critique == true) translate("documents.statut.sousMinimum")
    else translate("documents.statut.sousOptimum")
    exces -> if (critique == true) translate("documents.statut.dessusMaximum")
    else translate("documents.statut.dessusOptimum")
    else -> translate("documents.statut.conforme")
}

/** Sous un seuil bas, mais l'apport connu n'est qu'un minimum : on ne sait pas s'il est vraiment dessous. */
internal val LigneAnalyse.incomplet: Boolean get() = !complet && carence && valeur > 0
