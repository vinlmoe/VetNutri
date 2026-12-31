package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.genUUID

/** Mot-clé (diagnostic, motif) attribué à des consultations et commun à toute la base. */
data class ConsultationKeyword(
    val uuid: String = genUUID(),
    val label: String
)
