package fr.vetbrain.vetnutri_mp

import platform.UIKit.UIDevice

/** Système et version affichés au démarrage : « iOS 18.2 ». */
class IOSPlatform : Platform {
    override val name: String = UIDevice.currentDevice.systemName() + " " + UIDevice.currentDevice.systemVersion
}

actual fun getPlatform(): Platform = IOSPlatform()
