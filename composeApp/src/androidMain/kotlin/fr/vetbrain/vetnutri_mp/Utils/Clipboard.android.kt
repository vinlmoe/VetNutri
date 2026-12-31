package fr.vetbrain.vetnutri_mp.Utils

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString

@Composable
actual fun copyToClipboardComposable(text: String) {
    LocalClipboardManager.current.setText(AnnotatedString(text))
}
