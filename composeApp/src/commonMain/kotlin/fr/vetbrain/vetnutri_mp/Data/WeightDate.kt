package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlinx.datetime.LocalDate

/** Pesée d'un animal, en kg. */
data class WeightDate(
    var uuid: String = genUUID(),
    var refAnimal: String,
    var date: LocalDate,
    var value: Double
)
