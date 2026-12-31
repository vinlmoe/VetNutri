package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlin.math.exp
import kotlin.math.pow

/** Mois moyen, en jours : celui des axes en âge des graphiques et des documents. */
internal const val JOURS_PAR_MOIS = 30.44

/** Début des courbes, en semaines : avant, les pesées manquent ou leur âge est trop incertain. */
internal const val DEBUT_COURBE_SEMAINES = 6

/** Centile d'une courbe : poids adulte [max] (kg), âge [half] (semaines) à la moitié de ce poids, et [slope]. */
data class CurveParamP(
    val name: String,
    val max: Double,
    val half: Double,
    val slope: Double,
    /** Début de la courbe recalé sur des pesées ; null : la courbe ajustée, à tout âge. */
    val debut: DebutRecale? = null
)

/**
 * Avant [raccord] (semaines), le poids est multiplié par exp([coefficient] × ([raccord] − âge)^[puissance]), qui vaut
 * 1 au raccord.
 */
data class DebutRecale(val raccord: Int, val puissance: Int, val coefficient: Double)

/** Courbe de croissance publiée et ses centiles. */
data class CurveP(
    /** Clé de traduction du nom de la courbe. */
    val description: String,
    val params: List<CurveParamP>,
    val biblioRef: String,
    /** Âge (mois) où finit la courbe. */
    val ageMax: Int,
    /** Jeu de pesées qui a servi à recaler le début de la courbe. */
    val donneesRef: String
)

/** Nom du centile médian. */
internal const val MEDIANE = "50%"

/** Âges où tracer une courbe, en mois : son début, puis chaque mois jusqu'à [CurveP.ageMax]. */
internal val CurveP.agesTraces: List<Double>
    get() {
        val debut = DEBUT_COURBE_SEMAINES * 7 / JOURS_PAR_MOIS
        return listOf(debut) + (1..ageMax).map { it.toDouble() }.filter { it > debut }
    }

/** Semaine où commence la partie publiée de la courbe. */
internal val CurveP.debutPublie: Int
    get() = params.firstNotNullOfOrNull { it.debut }?.raccord ?: DEBUT_COURBE_SEMAINES

/** D'où vient le début de la courbe, et les pesées qui l'ont donné. */
internal fun CurveP.noteDebut(): String =
    translate("graph.croissance.debut", DEBUT_COURBE_SEMAINES.toString(), debutPublie.toString(), donneesRef)

/** Poids attendu à un âge en mois : les courbes sont en semaines, et un mois en compte 4,35 (pas 4). */
fun calculerPoidsCroissance(param: CurveParamP, ageInMonths: Double): Double =
    calculerPoidsCroissanceSemaines(param, ageInMonths * JOURS_PAR_MOIS / 7)

/** Poids attendu à un âge en semaines, l'unité des courbes publiées ([CurveP.biblioRef]). */
fun calculerPoidsCroissanceSemaines(param: CurveParamP, ageEnSemaines: Double): Double {
    val ajuste = param.max - param.max / (1 + (ageEnSemaines / param.half).coerceAtLeast(0.0).pow(param.slope))
    val debut = param.debut ?: return ajuste
    val avance = debut.raccord - ageEnSemaines
    return if (avance <= 0) ajuste else ajuste * exp(debut.coefficient * avance.pow(debut.puissance))
}
