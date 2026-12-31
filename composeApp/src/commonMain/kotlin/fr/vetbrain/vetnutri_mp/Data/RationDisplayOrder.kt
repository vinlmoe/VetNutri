package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.Recherche

/** Ordre d'affichage : sommes de groupe, rations actuelles, rations proposées, par ordre alphabétique dans chacune. */
fun List<Ration>.sortedForDisplay(): List<Ration> = sortedWith(
    compareBy<Ration> { !RationAggregator.estSomme(it.uuid) }
        .thenBy { !it.actual }
        .thenBy { Recherche.sansAccents(it.name.trim().lowercase()) }
)
