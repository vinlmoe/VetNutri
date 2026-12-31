package fr.vetbrain.vetnutri_mp.Utils

import kotlinx.coroutines.TimeoutCancellationException
import kotlin.coroutines.cancellation.CancellationException

/** Journal de l'application, écrit sur la sortie standard. */
object AppLog {
    /** Détail utile au développement : seulement en version de développement. */
    fun d(tag: String, message: String) {
        if (debugEnabled) println("D/$tag: $message")
    }

    /** Information toujours émise (bilan d'une opération longue : synchronisation…). */
    fun i(tag: String, message: String) {
        println("I/$tag: $message")
    }

    /** Anomalie sans conséquence pour l'utilisateur. */
    fun w(tag: String, message: String, throwable: Throwable? = null) {
        println("W/$tag: $message" + throwable.suffix())
    }

    /** Échec d'une opération. */
    fun e(tag: String, message: String, throwable: Throwable? = null) {
        println("E/$tag: $message" + throwable.suffix())
    }

    private val debugEnabled: Boolean by lazy {
        try {
            isDebugBuild()
        } catch (t: Throwable) {
            false
        }
    }

    private fun Throwable?.suffix(): String =
        if (this == null) "" else "\n" + stackTraceToString()
}

/**
 * À appeler en tête d'un `catch (e: Exception)` ou `catch (e: Throwable)` : relance
 * l'annulation de coroutine au lieu de l'avaler, sinon un écran fermé ou une tâche
 * annulée continue de tourner et peut écrire un état obsolète.
 * Les expirations de `withTimeout` ne sont pas relancées : elles restent gérées
 * localement comme avant.
 */
fun Throwable.rethrowIfCancellation() {
    if (this is CancellationException && this !is TimeoutCancellationException) throw this
}

/**
 * Résultat de [lecture], ou null si elle échoue : [echec] est écrit au journal sous l'étiquette [tag],
 * l'écran ou l'opération continue sans cette donnée.
 */
inline fun <T> lireOuNull(tag: String, echec: String, lecture: () -> T): T? = try {
    lecture()
} catch (e: Exception) {
    e.rethrowIfCancellation()
    AppLog.w(tag, "$echec : $e")
    null
}
