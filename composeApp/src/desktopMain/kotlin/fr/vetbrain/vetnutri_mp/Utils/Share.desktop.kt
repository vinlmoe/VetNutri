package fr.vetbrain.vetnutri_mp.Utils

import androidx.compose.runtime.Composable

/** Un ordinateur n'a pas de menu de partage commun : le texte va dans le presse-papiers. */
@Composable
actual fun rememberShareLauncher(): (String) -> Unit = ::copierTexte
