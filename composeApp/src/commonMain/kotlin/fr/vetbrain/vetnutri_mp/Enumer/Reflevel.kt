package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/** Niveaux de seuil d'un nutriment dans un référentiel. */
enum class Reflevel(override val label: String) : Labelable {
    MIN("minimum"),
    MAX("maximum"),
    OPTIMIN("optimumMin"),
    OPTIMAX("optimumMax");

    override fun toString(): String = label
}
