package fr.vetbrain.vetnutri_mp.Enumer

/**
 * Niveaux d'activité du cheval (NRC, 2007) : valeur de la variable `ACT` dans les équations. Les trois
 * premiers sont un entretien, les quatre suivants un travail, le dernier un étalon pendant la monte.
 */
enum class ActivitePhysique(val valeur: Double) {
    CALME(-1.0),
    MOYENNE(0.0),
    VIVE(0.5),
    TRAVAIL_LEGER(1.0),
    TRAVAIL_MODERE(2.0),
    TRAVAIL_INTENSE(3.0),
    TRAVAIL_TRES_INTENSE(4.0),
    MONTE(5.0);

    companion object {
        /** null si la valeur n'est pas de la liste (fichier écrit à la main). */
        fun deValeur(valeur: Double?): ActivitePhysique? = entries.find { it.valeur == valeur }
    }
}
