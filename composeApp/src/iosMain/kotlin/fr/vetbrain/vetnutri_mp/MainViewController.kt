package fr.vetbrain.vetnutri_mp

import androidx.compose.ui.window.ComposeUIViewController
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import platform.UIKit.UIViewController

/** Point d'entrée d'iOS, appelé par `ContentView.swift`. */
fun MainViewController(): UIViewController {
    LocalizationManager.initialize()
    return ComposeUIViewController { ApplicationMobile() }
}
