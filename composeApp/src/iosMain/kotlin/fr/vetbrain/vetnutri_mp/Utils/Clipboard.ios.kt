package fr.vetbrain.vetnutri_mp.Utils

import androidx.compose.runtime.Composable
import platform.UIKit.UIPasteboard

@Composable
actual fun copyToClipboardComposable(text: String) {
    UIPasteboard.generalPasteboard.string = text
}
