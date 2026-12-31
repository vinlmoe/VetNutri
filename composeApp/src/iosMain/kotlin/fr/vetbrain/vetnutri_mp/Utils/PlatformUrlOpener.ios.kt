package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Localization.translate
import platform.Foundation.NSURL
import platform.UIKit.UIApplication

actual object PlatformUrlOpener {
    actual fun openUrl(url: String) {
        val adresse = NSURL.URLWithString(url) ?: throw UpdateException(translate("lien.adresseRefusee", url))
        // Pas openURL(adresse) : obsolète, il n'ouvre plus rien à partir d'iOS 18
        UIApplication.sharedApplication.openURL(adresse, emptyMap<Any?, Any>(), completionHandler = null)
    }
}
