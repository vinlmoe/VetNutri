package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ApiException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Erreurs à montrer à l'utilisateur au lieu de faire planter l'application.
 *
 * `UserErrorDialog` (monté une fois dans `App.kt`) affiche le message courant. À utiliser quand
 * une donnée attendue manque au moment d'agir, typiquement une sélection qui a changé pendant
 * une attente asynchrone ou entre l'affichage d'un bouton et le clic.
 */
object UserErrors {
    private val _current = MutableStateFlow<String?>(null)
    /** Message à montrer ; null s'il n'y en a pas. */
    val current: StateFlow<String?> = _current.asStateFlow()

    /** Montre [message] à l'utilisateur et le journalise avec sa [cause]. */
    fun report(message: String, cause: Throwable? = null) {
        AppLog.w("UserErrors", message, cause)
        _current.value = message
    }

    /** Ferme le message. */
    fun dismiss() {
        _current.value = null
    }
}

/**
 * La valeur, ou null après avoir dit à l'utilisateur « Action impossible : [raison] ».
 * Usage : `val ration = selectedRation.orUserError(translate("erreur.raison.aucuneRation")) ?: return@launch`
 */
fun <T : Any> T?.orUserError(raison: String): T? {
    if (this == null) UserErrors.report(translate("erreur.actionImpossible", raison))
    return this
}

/** Message d'une erreur à citer dans une phrase ; jamais « null ». */
fun Throwable?.messageLisible(): String =
    this?.message?.takeIf { it.isNotBlank() } ?: translate("general.unknownError")

/**
 * Dit à l'utilisateur qu'un enregistrement (ou une suppression) qu'il a demandé n'a pas eu lieu : sans
 * message, il croirait la modification faite.
 */
fun signalerEchecEnregistrement(erreur: Throwable) = signalerEchec("commun.enregistrementImpossible", erreur)

/** Montre l'[erreur] dans le texte [cle]. Session en ligne perdue : la page de connexion suffit. */
internal fun signalerEchec(cle: String, erreur: Throwable) {
    if (erreur is ApiException && erreur.authentificationRequise) return
    UserErrors.report(translate(cle, erreur.messageLisible()), erreur)
}
