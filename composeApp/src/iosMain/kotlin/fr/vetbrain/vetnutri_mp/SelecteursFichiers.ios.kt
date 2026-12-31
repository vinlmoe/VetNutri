@file:OptIn(ExperimentalForeignApi::class)

package fr.vetbrain.vetnutri_mp

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.Foundation.*
import platform.UIKit.*
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

// Sélecteur de documents et feuille de partage d'iOS, pour les fonctions `suspend` communes.

/** Écran au premier plan, sur lequel présenter un sélecteur ou une feuille de partage. */
internal fun ecranAuPremierPlan(): UIViewController? {
    val fenetre = UIApplication.sharedApplication.keyWindow
            ?: UIApplication.sharedApplication.windows.firstOrNull() as? UIWindow
    return generateSequence(fenetre?.rootViewController) { it.presentedViewController }.lastOrNull()
}

private class DelegueSelecteur(val fini: (List<NSURL>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        fini(didPickDocumentsAtURLs.mapNotNull { it as? NSURL })
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        fini(emptyList())
    }
}

/** UIKit ne retient pas le délégué d'un sélecteur : gardé ici jusqu'à la réponse ou à l'annulation. */
private var delegueActif: DelegueSelecteur? = null

/** Fait choisir un ou [plusieurs] documents des [types] donnés ; liste vide si l'utilisateur annule. */
internal suspend fun choisirDocuments(types: List<*>, plusieurs: Boolean = false): List<NSURL> =
        withContext(Dispatchers.Main) {
            check(delegueActif == null) { translate("fichier.selectionOuverte") }
            val ecran = checkNotNull(ecranAuPremierPlan()) { translate("fichier.selecteurIndisponible") }
            suspendCancellableCoroutine<List<NSURL>> { suite ->
                val selecteur = UIDocumentPickerViewController(forOpeningContentTypes = types)
                selecteur.allowsMultipleSelection = plusieurs
                val delegue = DelegueSelecteur { urls ->
                    delegueActif = null
                    if (suite.isActive) suite.resume(urls)
                }
                delegueActif = delegue
                selecteur.delegate = delegue
                suite.invokeOnCancellation {
                    dispatch_async(dispatch_get_main_queue()) {
                        if (delegueActif === delegue) {
                            selecteur.dismissViewControllerAnimated(true, null)
                            delegueActif = null
                        }
                    }
                }
                ecran.presentViewController(selecteur, true, null)
            }
        }

/** Lit un document choisi hors du fil principal ; rangé hors de l'application, il demande un accès temporaire. */
internal suspend fun <T> lireDocument(url: NSURL, lecture: (NSURL) -> T): T = withContext(AppDispatchers.IO) {
    val acces = url.startAccessingSecurityScopedResource()
    try {
        lecture(url)
    } finally {
        if (acces) url.stopAccessingSecurityScopedResource()
    }
}

/** Texte UTF-8 de [url] ; null s'il est illisible. */
internal fun texteOuNull(url: NSURL): String? = NSString.stringWithContentsOfURL(url, NSUTF8StringEncoding, null)

/** Texte UTF-8 de [url] ; une exception au message affichable s'il est illisible. */
internal fun texteDe(url: NSURL): String = texteOuNull(url) ?: error(translate("fichier.illisible"))

/** Feuille de partage de [elements] ; sur iPad, elle s'ouvre en bulle et doit être ancrée à [ecran]. */
internal fun feuilleDePartage(elements: List<*>, ecran: UIViewController): UIActivityViewController =
        UIActivityViewController(elements, null).apply {
            popoverPresentationController?.let {
                it.sourceView = ecran.view
                it.sourceRect = ecran.view.bounds
            }
        }

/**
 * Fait écrire [nom] dans un dossier temporaire, puis le propose dans la feuille de partage (Fichiers, AirDrop,
 * courriel). Vrai si l'utilisateur va au bout ; un échec est affiché, à ne pas confondre avec une annulation.
 */
internal suspend fun partagerFichier(nom: String, ecrire: (chemin: String) -> Unit): Boolean = try {
    val chemin = withContext(AppDispatchers.IO) {
        val dossier = NSTemporaryDirectory() + NSUUID().UUIDString
        check(NSFileManager.defaultManager.createDirectoryAtPath(dossier, true, null, null))
        "$dossier/${nom.substringAfterLast('/').substringAfterLast('\\')}".also(ecrire)
    }
    withContext(Dispatchers.Main) {
        val ecran = ecranAuPremierPlan() ?: return@withContext false
        val feuille = feuilleDePartage(listOf(NSURL.fileURLWithPath(chemin)), ecran)
        suspendCancellableCoroutine<Boolean> { suite ->
            feuille.completionWithItemsHandler = { _, termine, _, _ ->
                if (suite.isActive) suite.resume(termine)
            }
            suite.invokeOnCancellation {
                dispatch_async(dispatch_get_main_queue()) { feuille.dismissViewControllerAnimated(true, null) }
            }
            ecran.presentViewController(feuille, true, null)
        }
    }
} catch (e: Exception) {
    e.rethrowIfCancellation()
    UserErrors.report(translate("fichier.ecritureImpossible", nom, e.messageLisible()), e)
    false
}
