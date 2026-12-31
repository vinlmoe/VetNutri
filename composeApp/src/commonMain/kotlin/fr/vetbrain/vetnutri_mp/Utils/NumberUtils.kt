package fr.vetbrain.vetnutri_mp.Utils

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.round

/** Arrondis à un pas de pesée. */
object NumberUtils {
    /**
     * Arrondit [valeur] au multiple de [pas] le plus proche. Le produit n × pas d'un pas décimal (0,1 ; 0,3) porte une
     * erreur binaire (3 × 0,1 = 0,30000000000000004) : le résultat est ramené au double le plus proche de la valeur
     * décimale attendue.
     */
    fun arrondirAuPas(valeur: Double, pas: Double): Double = multipleDuPas(round(valeur / pas), pas)

    /** Multiple de [pas] immédiatement supérieur ou égal à [valeur] (tolérance 1e-9 sur le quotient). */
    fun arrondirAuPasSuperieur(valeur: Double, pas: Double): Double = multipleDuPas(ceil(valeur / pas - 1e-9), pas)

    /** n × pas, nettoyé au milliardième (assez fin pour des grammes, exact jusqu'à 10⁶ g). */
    private fun multipleDuPas(n: Double, pas: Double): Double = round(n * pas * 1e9) / 1e9
}

/** Entier le plus proche ; une moitié monte (12,5 → 13), là où `round` choisit le nombre pair. */
internal fun moitieEnHaut(valeur: Double): Double = floor(valeur + 0.5)

/** [valeur] arrondie à [decimales] chiffres après la virgule. */
internal fun arrondirA(valeur: Double, decimales: Int): Double =
    10.0.pow(decimales).let { moitieEnHaut(valeur * it) / it }

internal fun puissanceDe10(n: Int): Long {
    var resultat = 1L
    repeat(n) { resultat *= 10 }
    return resultat
}

/**
 * Écrit [echelle] / 10^[decimales] avec toutes ses décimales. Le découpage se fait sur l'entier déjà arrondi :
 * recalculer la partie décimale en Double la tronquait ((1,38 − 1) × 100 = 37,999… → « 1.37 »).
 */
internal fun texteDecimal(echelle: Long, decimales: Int): String {
    val signe = if (echelle < 0) "-" else ""
    val valeur = abs(echelle)
    if (decimales == 0) return "$signe$valeur"
    val facteur = puissanceDe10(decimales)
    return "$signe${valeur / facteur}.${(valeur % facteur).toString().padStart(decimales, '0')}"
}

/** Retire les zéros qui terminent une partie décimale : « 1.50 » → « 1.5 », « 2.00 » → « 2 ». */
internal fun sansZerosFinaux(texte: String): String =
    if ('.' in texte) texte.trimEnd('0').trimEnd('.') else texte

/** [valeur] avec [decimales] décimales au plus, sans zéro final ni exposant (1.0E-4) ; vide si elle n'est pas finie. */
internal fun nombreCourt(valeur: Double, decimales: Int = 3): String =
    if (valeur.isFinite()) sansZerosFinaux(TextUtils.formatDecimal(valeur, decimales)) else ""
