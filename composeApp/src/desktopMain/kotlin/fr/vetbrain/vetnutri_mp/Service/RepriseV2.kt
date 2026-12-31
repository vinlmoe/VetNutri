package fr.vetbrain.vetnutri_mp.Service

import fr.vetbrain.vetnutri_mp.DataBase.AppDatabase
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation

/** Éléments d'une sorte : repris, ou écartés parce que déjà présents (ou orphelins). */
internal class CompteV2 {
    var repris = 0
    var ecartes = 0
}

/** Reprise en cours : base de destination, comptes, erreurs et journal montré à l'écran. */
internal class RepriseV2(val base: AppDatabase, private val onLog: suspend (String) -> Unit) {
    val animaux = CompteV2()
    val consultations = CompteV2()
    val rations = CompteV2()
    val pesees = CompteV2()
    val aliments = CompteV2()
    val biblios = CompteV2()
    val equations = CompteV2()
    val referentiels = CompteV2()
    val erreurs = mutableListOf<String>()

    suspend fun journal(message: String) {
        AppLog.d(JOURNAL_V2, message)
        onLog(message)
    }

    /** Exécute [action]. Un échec, noté sous le nom que donne [quoi], n'arrête pas la reprise. */
    inline fun essayer(quoi: () -> String, action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            noter(quoi(), e)
        }
    }

    fun noter(quoi: String, e: Exception) {
        val message = "$quoi: ${e.message}"
        erreurs += message
        AppLog.e(JOURNAL_V2, message, e)
    }
}
