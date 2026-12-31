package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import kotlinx.serialization.Serializable

/** Valeur ([varue], sic) donnée à une variable d'équation par la consultation ou l'étape de ration. */
@Serializable
data class SupplementalvariableP(val variable: VariableKind? = null, val varue: Double? = null)
