package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.DataBase.dossierDuBacASable
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager

/**
 * iOS : dossier Caches du bac à sable de l'application, exclu des sauvegardes iCloud et iTunes. Le
 * système peut le vider : il faut alors simplement se reconnecter.
 */
actual object EmplacementSessionSync {
    actual fun chemin(): String = "${dossierDuBacASable(NSCachesDirectory)}/sync_session.json"

    actual fun creerFichierPrive(chemin: String) {
        // Le bac à sable de l'application n'est lisible que par elle.
        NSFileManager.defaultManager.createFileAtPath(chemin, contents = null, attributes = null)
    }
}
