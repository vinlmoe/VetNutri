package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.runtime.staticCompositionLocalOf
import fr.vetbrain.vetnutri_mp.Utils.ecranTactile

/**
 * Vrai si l'on touche l'écran du doigt : les actions ont alors des cibles de 48 dp, quelle que soit la largeur. Une
 * tablette a la place d'un écran de bureau, pas la précision de sa souris.
 */
val LocalEcranTactile = staticCompositionLocalOf { ecranTactile }
