package fr.vetbrain.vetnutri_mp.Data

/** Durée (semaines) d'un cône sans objectif de poids, ou dont l'objectif n'est jamais atteint. */
const val SEMAINES_CONE = 26

/**
 * Fin d'un bord du cône de perte de poids : semaines depuis la pesée de départ, et poids (kg) à ce moment.
 * [variation] : part du poids de [depart] perdue chaque semaine (-0,02 pour 2 %) ; un [objectif] plus lourd en fait
 * une reprise de poids.
 */
fun finDuCone(depart: Double, objectif: Double?, variation: Double): Pair<Double, Double> {
    val parSemaine = if (objectif != null && objectif > depart && variation < 0) -variation else variation
    if (objectif != null && parSemaine != 0.0 && depart > 0) {
        val semaines = (objectif / depart - 1) / parSemaine
        if (semaines > 0 && semaines.isFinite()) return semaines to objectif
    }
    return SEMAINES_CONE.toDouble() to depart * (1 + parSemaine * SEMAINES_CONE)
}
