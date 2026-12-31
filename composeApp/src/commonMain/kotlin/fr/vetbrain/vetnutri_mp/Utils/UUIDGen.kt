package fr.vetbrain.vetnutri_mp.Utils

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** Nouvel identifiant de fiche : un UUID tiré au hasard. */
@OptIn(ExperimentalUuidApi::class)
fun genUUID(): String = Uuid.random().toString()
