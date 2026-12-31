package fr.vetbrain.vetnutri_mp.Utils

import androidx.compose.runtime.Composable

/** Copie [text] dans le presse-papiers pendant la composition ; pour un clic, voir [rememberCopierTexte]. */
@Composable
expect fun copyToClipboardComposable(text: String)

/**
 * Copie depuis un clic : dans le navigateur, avec une seconde méthode quand l'accès direct au presse-papiers est refusé
 * (`LocalClipboardManager` y échouait sans le dire).
 */
@Composable
expect fun rememberCopierTexte(): (String) -> Unit
