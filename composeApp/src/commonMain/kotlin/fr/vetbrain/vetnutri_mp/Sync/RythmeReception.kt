package fr.vetbrain.vetnutri_mp.Sync

import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest

/**
 * Quand redemander au serveur ce qui a été fait ailleurs, en dehors des moments où l'utilisateur en
 * a besoin tout de suite (retour dans l'application, ouverture d'une fiche).
 *
 * Seul dans l'espace, presque rien ne peut arriver : une demande toutes les [ATTENTE_SEUL_MS]. À
 * plusieurs, une minute après une nouveauté, puis de moins en moins souvent tant que rien n'arrive.
 */
class RythmeReception {
    private var attente = ATTENTE_COURTE_MS
    private var echecs = 0

    private val _prochaine = MutableStateFlow(0L)

    /** Heure de la prochaine demande ; 0 : aucune avant le premier passage. */
    val prochaine: StateFlow<Long> = _prochaine.asStateFlow()

    /**
     * Un passage est fini. [recu] : il a apporté quelque chose. [autrePosteActif] : quelqu'un d'autre
     * travaille dans l'espace ; null si le serveur ne le dit pas (version plus ancienne).
     */
    fun passage(recu: Boolean, autrePosteActif: Boolean?, maintenant: Long = maintenantMs()) {
        echecs = 0
        attente = suivante(attente, recu, autrePosteActif)
        _prochaine.value = maintenant + attente
    }

    /**
     * Le passage a échoué (réseau coupé, le plus souvent) : nouvel essai dans une minute, puis de plus en
     * plus tard.
     */
    fun echec(maintenant: Long = maintenantMs()) {
        attente = if (echecs++ == 0) ATTENTE_COURTE_MS else (attente * 2).coerceAtMost(ATTENTE_SEUL_MS)
        _prochaine.value = maintenant + attente
    }

    companion object {
        const val ATTENTE_COURTE_MS = 60_000L
        const val ATTENTE_LONGUE_MS = 5 * 60_000L

        /**
         * Moins que la fenêtre d'activité du serveur (`SessionManager::OTHERS_WINDOW`) : un poste utilisé
         * reste vu des autres.
         */
        const val ATTENTE_SEUL_MS = 10 * 60_000L

        internal fun suivante(precedente: Long, recu: Boolean, autrePosteActif: Boolean?): Long = when {
            autrePosteActif == false -> ATTENTE_SEUL_MS
            recu -> ATTENTE_COURTE_MS
            autrePosteActif == null -> (precedente * 2).coerceAtMost(ATTENTE_SEUL_MS)
            // Quelqu'un vient d'arriver dans l'espace.
            precedente > ATTENTE_LONGUE_MS -> ATTENTE_COURTE_MS
            else -> (precedente * 2).coerceAtMost(ATTENTE_LONGUE_MS)
        }
    }
}

/**
 * Appelle [recevoir] à chaque heure donnée par [prochaine], à condition que l'utilisateur soit là
 * ([attendreGeste] rend la main dès qu'il y a eu un geste) ou que des modifications d'ici attendent
 * encore de partir ([aEnvoyer]). Une heure repoussée entre-temps (autre passage) remplace l'attente.
 */
suspend fun receptionsRegulieres(
        prochaine: Flow<Long>,
        aEnvoyer: () -> Boolean,
        attendreGeste: suspend () -> Unit,
        recevoir: suspend () -> Unit,
        horloge: () -> Long = ::maintenantMs
) = prochaine.collectLatest { heure ->
    if (heure == 0L) return@collectLatest
    // Par petites attentes : l'heure compte aussi le temps passé en veille, que delay ignore. Une
    // horloge reculée ne bloque pas : au-delà de la plus longue attente, l'heure est réputée passée.
    while (true) {
        val reste = heure - horloge()
        if (reste !in 1..RythmeReception.ATTENTE_SEUL_MS) break
        delay(reste.coerceAtMost(30_000L))
    }
    if (!aEnvoyer()) attendreGeste()
    recevoir()
}
