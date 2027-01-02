package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.material.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Examens.MAX_ENONCE
import fr.vetbrain.vetnutri_mp.Localization.translate

/** Choix « fiche sans valeurs » de l'enseignant, et l'énoncé qui les donne. */
internal class EtatFicheARemplir {
    var choisie by mutableStateOf(false)

    /** Null : pas encore proposé ni tapé. */
    var texte by mutableStateOf<String?>(null)

    /** Dès qu'il a écrit, un autre choix de consultations ne remplace plus son texte. */
    var tape by mutableStateOf(false)

    /** Énoncé à envoyer ; null : la fiche garde ses valeurs. */
    val enonce: String? get() = texte.orEmpty().trim().takeIf { choisie }

    val pret: Boolean get() = enonce?.isNotEmpty() != false
}

/**
 * Case « L'étudiant remplit la fiche », puis l'énoncé à lui donner, prérempli par [proposer] avec ce que la fiche disait ;
 * il suit le choix des [consultations].
 */
@Composable
internal fun ChoixFicheARemplir(
    etat: EtatFicheARemplir, consultations: Set<String>, proposer: suspend (Set<String>) -> String?
) {
    val courant by rememberUpdatedState(proposer)
    LaunchedEffect(etat.choisie, consultations) {
        if (etat.choisie && !etat.tape && consultations.isNotEmpty())
            courant(consultations)?.let { if (!etat.tape) etat.texte = it.take(MAX_ENONCE) }
    }
    LigneACocher(
        translate("ficheARemplir.choix"), etat.choisie, { etat.choisie = it }, Modifier.fillMaxWidth()
    )
    if (!etat.choisie) return
    TexteDiscret(translate("ficheARemplir.aide"))
    ChampTexte(
        value = etat.texte.orEmpty(),
        onValueChange = {
            etat.tape = true
            etat.texte = it.take(MAX_ENONCE)
        },
        label = { Text(translate("ficheARemplir.enonce")) },
        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 260.dp)
    )
}

@Composable
internal fun rememberFicheARemplir(cle: Any?): EtatFicheARemplir = remember(cle) { EtatFicheARemplir() }
