package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.Utils.signalerEchec
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch

/**
 * Portée à passer au constructeur de `ViewModel`, qui l'annule à la fermeture de l'écran : l'échec
 * d'une tâche n'arrête pas les autres, et le fil principal reste remplaçable en test.
 */
internal fun porteeViewModel(dispatcher: CoroutineDispatcher = AppDispatchers.Main): CoroutineScope =
    CoroutineScope(dispatcher + SupervisorJob())

/** Partage d'un état calculé : gardé 5 s après le départ du dernier écran abonné (rotation, changement d'onglet). */
internal val PARTAGE_ECRAN: SharingStarted = SharingStarted.WhileSubscribed(5_000)

/** Lance une écriture demandée par l'utilisateur ; un échec lui est signalé par le texte [cleEchec], l'écran reste. */
internal fun CoroutineScope.lancerEcriture(
    cleEchec: String = "commun.enregistrementImpossible",
    ecriture: suspend CoroutineScope.() -> Unit
): Job = launch {
    try {
        ecriture()
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        signalerEchec(cleEchec, e)
    }
}

/**
 * Vrai si la base partagée (aliments, référentiels, équations) vient du serveur, qui la corrige : elle
 * ne doit alors être ni réécrite, ni vidée, ni mise à jour depuis les données intégrées.
 */
internal suspend fun SynchronisationService?.gereLeCatalogue(): Boolean =
    try {
        this?.catalogueGereParLeServeur() == true
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.w("SynchronisationService", "État de la synchronisation illisible", e)
        false
    }
