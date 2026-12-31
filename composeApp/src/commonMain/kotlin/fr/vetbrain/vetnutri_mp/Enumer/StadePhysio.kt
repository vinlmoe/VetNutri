package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/** Stades physiologiques d'un référentiel. */
enum class StadePhysio(override val label: String) : Labelable {
    ADULTE("Adulte"),
    CROISSANCE("Croissance"),
    LACTATION("Lactation"),
    GESTATION("Gestation"),
    HOSPIT("Hospit");

    override fun toString(): String = label

    companion object {
        /** Stade du libellé [name] ; [ADULTE] à défaut. */
        fun getFromString(name: String): StadePhysio = entries.find { it.label == name } ?: ADULTE
    }
}
