package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum

/**
 * Apport d'un nutriment par une ration. [description] : part de chaque ingrédient, ou absence de valeur. [complete]
 * faux : un ingrédient au moins n'a pas de teneur connue, [valeur] est alors un minimum. [industrielle] : part de
 * [valeur] qui vient des aliments industriels.
 */
data class ValeurNutritionnelle(
    val nutriment: Nutrient,
    val unite: UnitEnum,
    val valeur: Double,
    val description: String,
    val complete: Boolean,
    val industrielle: Double = 0.0
)
