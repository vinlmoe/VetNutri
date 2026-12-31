package fr.vetbrain.vetnutri_mp.Utils

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Dispatcher des entrées-sorties de la plateforme : `Dispatchers.IO` pour les applications
 * installées, `Dispatchers.Default` pour la version web (wasmJs n'a qu'un fil d'exécution).
 */
internal expect val dispatcherEntreesSorties: CoroutineDispatcher

/** Fil de l'interface : Swing pour l'application de bureau. Lu à chaque appel, il peut échouer hors d'une interface. */
internal expect val dispatcherInterface: CoroutineDispatcher

/** Dispatchers de l'application, remplaçables dans les tests. */
object AppDispatchers {
    /** Base de données, fichiers et réseau. */
    var IO: CoroutineDispatcher = dispatcherEntreesSorties
        private set

    /** Calculs. */
    var Default: CoroutineDispatcher = Dispatchers.Default
        private set

    /** Interface. */
    var Main: CoroutineDispatcher = dispatcherPrincipal()
        private set

    /** Le dispatcher d'interface de la plateforme, ou celui de kotlinx.coroutines s'il ne se charge pas. */
    private fun dispatcherPrincipal(): CoroutineDispatcher =
        try {
            dispatcherInterface
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            Dispatchers.Main
        }

    /** Remplace les dispatchers le temps d'un test ; [resetDispatchers] les rétablit. */
    internal fun setDispatchers(
        io: CoroutineDispatcher = dispatcherEntreesSorties,
        default: CoroutineDispatcher = Dispatchers.Default,
        main: CoroutineDispatcher
    ) {
        IO = io
        Default = default
        Main = main
    }

    /** Rétablit les dispatchers de l'application. */
    internal fun resetDispatchers() = setDispatchers(main = dispatcherPrincipal())
}
