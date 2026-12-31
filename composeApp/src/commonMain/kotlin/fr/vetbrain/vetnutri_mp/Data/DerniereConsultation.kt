package fr.vetbrain.vetnutri_mp.Data

/** Consultation la plus récente parmi celles qui ont une date ; null si aucune n'en a. */
fun List<ConsultationEv>.derniereDatee(): ConsultationEv? =
    maxWithOrNull(compareBy { it.date })?.takeIf { it.date != null }
