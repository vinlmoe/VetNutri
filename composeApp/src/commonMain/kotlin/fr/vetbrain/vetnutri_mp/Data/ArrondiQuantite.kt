package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Utils.NumberUtils
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt

// Arrondi des quantités distribuées (g), commun aux deux ajustements et à l'exploration multiration.

/** Pas des petites doses (sel, suppléments), sans conditionnement ni pas choisi. */
private const val PAS_FIN = 0.1

/** Pas d'arrondi au ½ contenant (dosette, sachet, boîte), ou null si l'aliment n'en a pas. */
fun pasConditionnement(aliment: AlimentEv): Double? =
    aliment.quantInt?.takeIf { it > 0.0 && aliment.cont != null && aliment.cont != ContEnum.NO }?.let { it / 2.0 }

/** Pas imposé par le conditionnement, sinon par l'utilisateur ; null sans l'un ni l'autre. */
internal fun pasImpose(aliment: AlimentEv, pasManuel: Double?): Double? =
    pasConditionnement(aliment) ?: pasManuel?.takeIf { it > 0.0 }

/** Pas d'arrondi d'une quantité : ½ contenant, sinon 1, 5 ou 25 g selon la quantité. */
fun pasArrondi(aliment: AlimentEv?, quantite: Double): Double =
    aliment?.let(::pasConditionnement) ?: when {
        quantite < 20.0 -> 1.0
        quantite < 200.0 -> 5.0
        else -> 25.0
    }

/** Quantité arrondie selon [pasArrondi], jamais négative. */
fun arrondirQuantiteSelonRegles(aliment: AlimentEv?, quantite: Double): Double =
    NumberUtils.arrondirAuPas(quantite, pasArrondi(aliment, quantite)).coerceAtLeast(0.0)

/** Dose minimale effective : premier multiple du ½ contenant atteignant la dose demandée. */
fun doseMinimaleEffective(aliment: AlimentEv, doseMinimale: Double): Double {
    if (doseMinimale <= 0.0) return 0.0
    val pas = pasConditionnement(aliment) ?: return doseMinimale
    return NumberUtils.arrondirAuPasSuperieur(doseMinimale, pas)
}

/**
 * Arrondit avec une dose minimale : sous cette dose, l'ingrédient n'est pas utilisé (moins de la moitié) ou est porté à
 * cette dose. [fin] : pas de 0,1 g à défaut d'un pas imposé.
 */
fun arrondirAvecDoseMinimale(
    aliment: AlimentEv,
    quantite: Double,
    doseMinimale: Double,
    fin: Boolean = false,
    auSuperieur: Boolean = false,
    pasManuel: Double? = null
): Double {
    if (quantite <= 0.0) return 0.0
    val minimum = doseMinimaleEffective(aliment, doseMinimale)
    val pas = pasImpose(aliment, pasManuel) ?: PAS_FIN.takeIf { fin }
    return when {
        auSuperieur -> {
            val cible = maxOf(quantite, minimum)
            NumberUtils.arrondirAuPasSuperieur(cible, pas ?: pasArrondi(aliment, cible))
        }
        quantite < minimum -> if (quantite >= minimum / 2.0) minimum else 0.0
        pas != null -> maxOf(minimum, NumberUtils.arrondirAuPas(quantite, pas))
        else -> arrondirQuantiteSelonRegles(aliment, quantite)
    }
}

/** Quantité affichée avec au plus une décimale ; un nombre entier n'en a pas, sur toutes les plateformes. */
fun formaterQuantite(quantite: Double): String = nombreCourt(quantite, 1)
