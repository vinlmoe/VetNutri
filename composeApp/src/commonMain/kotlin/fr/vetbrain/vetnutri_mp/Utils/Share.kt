package fr.vetbrain.vetnutri_mp.Utils

import androidx.compose.runtime.Composable

/** Partage d'un texte par la feuille de partage du système (copie dans le presse-papiers à défaut). */
@Composable
expect fun rememberShareLauncher(): (String) -> Unit
