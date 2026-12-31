package fr.vetbrain.vetnutri_mp.Utils

/** Saisie facultative sans espaces autour ; null si elle est vide. */
internal fun String?.ouNullSiVide(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
