package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import fr.vetbrain.vetnutri_mp.Sync.RythmeReception
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Sync.receptionsRegulieres
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Gestes de l'utilisateur. Sans geste, rien n'est demandé au serveur : un poste laissé allumé ne
 * consomme rien et ne passe pas pour un poste au travail, et une page oubliée finit par se fermer
 * (une demande prolonge la session du site).
 */
class ActiviteUtilisateur {
    private val gestes = MutableStateFlow(0L)

    fun noter() = gestes.update { it + 1 }

    /**
     * Attente propre à celui qui la demande : rend la main au premier geste, aussitôt s'il y en a eu
     * un depuis son attente précédente (la première fois : depuis cet appel).
     */
    fun attente(): suspend () -> Unit {
        var vus = gestes.value
        return { vus = gestes.first { it != vus } }
    }

    /** À poser sur la racine de l'application : observe sans rien retenir. */
    val modifier: Modifier = Modifier
            .pointerInput(this) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        noter()
                    }
                }
            }
            .onPreviewKeyEvent { noter(); false }
}

/**
 * Reçoit ce qui a été fait sur les autres postes : au retour dans l'application, à l'ouverture
 * d'une fiche ([ficheOuverte]), puis au rythme de [RythmeReception] tant que l'application est à
 * l'écran et utilisée ([activite]).
 */
@Composable
fun ReceptionReguliere(synchronisation: SynchronisationService, activite: ActiviteUtilisateur, ficheOuverte: Boolean) {
    val cycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(synchronisation, cycle) {
        val attendreGeste = activite.attente()
        launch { cycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { synchronisation.recevoirModifications() } }
        cycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            receptionsRegulieres(
                    prochaine = synchronisation.prochaineReception,
                    aEnvoyer = { synchronisation.etat.value.modificationsEnAttente > 0 },
                    attendreGeste = attendreGeste,
                    recevoir = synchronisation::recevoirModifications
            )
        }
    }
    LaunchedEffect(synchronisation, ficheOuverte) {
        if (ficheOuverte) synchronisation.recevoirModifications()
    }
}
