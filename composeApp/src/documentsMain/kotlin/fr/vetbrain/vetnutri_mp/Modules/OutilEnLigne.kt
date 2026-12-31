package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.vetbrain.vetnutri_mp.Components.AlimentsAffiches
import fr.vetbrain.vetnutri_mp.Components.OutilDocuments
import fr.vetbrain.vetnutri_mp.Components.PoidsAffiche
import fr.vetbrain.vetnutri_mp.EnLigne.ConteneurWeb
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Outil des documents de la version web : la même fenêtre de choix que sur ordinateur, sans lien avec le document.
 * Ce qui est choisi se copie, écrit pour le logiciel où il sera collé.
 */
class OutilEnLigne(private val conteneur: ConteneurWeb) : OutilDocuments {
    private val demande = MutableStateFlow<DemandeChoix?>(null)
    private val enregistres = Enregistres(CarnetEnMemoire(), CarnetEnMemoire())

    override val aDesReglages = false

    @Composable
    override fun Reglages() = Unit

    override fun montrerAnimal(animal: String, consultation: String?, ration: String?, enTableau: Boolean) {
        val onglet = if (enTableau) OngletChoix.TABLEAU else OngletChoix.FIGURE
        demande.value = DemandeChoix(ModeChoix.COPIE, animal, consultation, ration = ration, onglet = onglet)
    }

    override fun montrerAliments(aliments: AlimentsAffiches) {
        demande.value = DemandeChoix(
            ModeChoix.COPIE, aliments.animal, aliments.consultation, onglet = OngletChoix.ALIMENTS, aliments = aliments
        )
    }

    override fun montrerPoids(animal: String, consultation: String?, poids: PoidsAffiche) {
        demande.value = DemandeChoix(ModeChoix.COPIE, animal, consultation, poids = ReglagePoids.de(poids))
    }

    @Composable
    override fun Fenetre() {
        val ouverte by demande.collectAsState()
        val d = ouverte ?: return
        fun fermer() { demande.value = null }
        Dialog(onDismissRequest = ::fermer, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val compact = maxWidth < AppSizes.breakpointCompact
                Box((if (compact) Modifier else Modifier.padding(20.dp).widthIn(max = 1280.dp)).fillMaxSize()) {
                    key(d) {
                        val viewModel = rememberViewModel(d) {
                            ChoixModulesViewModel(d, { SourceEnLigne(conteneur) }, enregistres)
                        }
                        val version by conteneur.magasin.version.collectAsState()
                        LaunchedEffect(version) { viewModel.relire() }
                        ContenuEnLigne(viewModel, ::fermer)
                    }
                }
            }
        }
    }
}

/** Fenêtre de la version web. */
@Composable
internal fun ContenuEnLigne(viewModel: ChoixModulesViewModel, fermer: () -> Unit) =
    ContenuFenetre(viewModel) { BarreCopie(it, fermer) }

@Composable
private fun BarreCopie(etat: EtatChoix, fermer: () -> Unit) {
    var refuse by remember(etat.apercu) { mutableStateOf<Boolean?>(null) }
    FlowRow(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        BoutonsCopie(etat, etat::copie) { refuse = !it }
        ResultatCopie(refuse, translate("documents.copie.refuse"), Modifier.weight(1f))
        TextButton(onClick = fermer) { Text(translate("general.close")) }
    }
}
