package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.CenteredMessage
import fr.vetbrain.vetnutri_mp.Components.IconWithTooltip
import fr.vetbrain.vetnutri_mp.Components.LocalEcranTactile
import fr.vetbrain.vetnutri_mp.Components.RationGroupItem
import fr.vetbrain.vetnutri_mp.Components.RationItem
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.PlanEvolutif
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationAggregator
import fr.vetbrain.vetnutri_mp.Data.sortedForDisplay
import fr.vetbrain.vetnutri_mp.Enumer.RationAnalysisScope
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Ration as RationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/**
 * Rations de la consultation, chacune suivie des étapes de son plan évolutif, et les groupes à analyser ensemble.
 * [compact] : une liste entière, puisque la page défile déjà, et des boutons au doigt, comme sur tout écran tactile.
 */
@Composable
internal fun CarteRations(
    etat: EtatRations,
    navigation: NavigationRations,
    viewModel: AnimalDetailViewModel,
    showSnackbar: (String) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val consultation = etat.consultation ?: return
    val tactile = compact || LocalEcranTactile.current
    val rations = remember(consultation) { rationsEtEtapes(consultation) }
    val groupes: @Composable () -> Unit = { GroupesDeRations(consultation, viewModel) }
    val ligne: @Composable (Ration) -> Unit = {
        LigneRation(
            it, consultation, choisie = it.uuid == etat.ration?.uuid, etat.lectureSeule, navigation, viewModel,
            showSnackbar, tactile = tactile
        )
    }
    Card(modifier, elevation = AppSizes.elevationMedium, backgroundColor = MaterialTheme.colors.surface) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (tactile) 0.dp else AppSizes.paddingXSmall),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = translate(RationKeys.CONSULTATION_RATIONS),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.subtitle2,
                    color = VetNutriColors.Primary
                )
                if (!etat.examen && !etat.lectureSeule) {
                    BoutonDeListe(Icons.Filled.ContentCopy, "copieRation.reprendre", tactile) {
                        navigation.fenetre = FenetreRations.CopieDeRation
                    }
                }
                if (!etat.lectureSeule) BoutonDeListe(Icons.Filled.Add, AnalNut.ADD_RATION, tactile) {
                    navigation.fenetre = FenetreRations.Edition(null)
                }
            }
            Divider()
            val espacement = Arrangement.spacedBy(8.dp)
            when {
                rations.isEmpty() -> CenteredMessage(
                    translate(RationKeys.NO_RATION_AVAILABLE),
                    if (compact) Modifier.fillMaxWidth() else Modifier.weight(1f)
                )
                compact -> Column(Modifier.fillMaxWidth(), verticalArrangement = espacement) {
                    groupes()
                    rations.forEach { ligne(it) }
                }
                else -> {
                    val liste = rememberLazyListState()
                    // Ration créée ou dupliquée : ajoutée en bas, souvent hors de la partie visible
                    LaunchedEffect(etat.ration?.uuid, rations.size) {
                        val rang = rations.indexOfFirst { it.uuid == etat.ration?.uuid } + 1
                        if (rang > 0) liste.montrer(rang)
                    }
                    LazyColumn(Modifier.weight(1f), liste, verticalArrangement = espacement) {
                        item(key = "groupes-rations") { groupes() }
                        items(rations, key = { it.uuid }) { ligne(it) }
                    }
                }
            }
        }
    }
}

/** Fait défiler jusqu'à l'élément [rang], seulement s'il n'est pas déjà visible en entier. */
private suspend fun LazyListState.montrer(rang: Int) {
    // Une image plus tard : la liste modifiée a pris sa place
    withFrameNanos {}
    val vue = layoutInfo
    val visible = vue.visibleItemsInfo.any {
        it.index == rang && it.offset >= vue.viewportStartOffset && it.offset + it.size <= vue.viewportEndOffset
    }
    if (!visible) animateScrollToItem(rang)
}

/** Rations principales dans l'ordre d'affichage, chacune suivie des étapes de son plan, triées par poids. */
private fun rationsEtEtapes(consultation: ConsultationEv): List<Ration> =
    PlanEvolutif.rationsPrincipales(consultation).sortedForDisplay().flatMap { parent ->
        listOf(parent) + PlanEvolutif.planTrie(consultation, parent).filter { it.uuid != parent.uuid }
    }

@Composable
private fun BoutonDeListe(icone: ImageVector, cleLibelle: String, tactile: Boolean, onClick: () -> Unit) {
    val libelle = translate(cleLibelle)
    if (tactile) IconButton(onClick) { Icon(icone, contentDescription = libelle, tint = VetNutriColors.Primary) }
    else IconWithTooltip(
        imageVector = icone,
        contentDescription = libelle,
        tooltip = libelle,
        onClick = onClick,
        tint = VetNutriColors.Primary,
        modifier = Modifier.size(32.dp),
        iconModifier = Modifier.size(AppSizes.iconSizeSmall)
    )
}

/** Une ration, ou une étape en retrait sous la sienne : l'étape ne porte ni étapes ni synthèse, et garde son nom. */
@Composable
private fun LigneRation(
    ration: Ration,
    consultation: ConsultationEv,
    choisie: Boolean,
    lectureSeule: Boolean,
    navigation: NavigationRations,
    viewModel: AnimalDetailViewModel,
    showSnackbar: (String) -> Unit,
    tactile: Boolean
) {
    val focusManager = LocalFocusManager.current
    val estEtape = !PlanEvolutif.estRationParente(ration)
    fun ouvrir(fenetre: FenetreRations) {
        navigation.fenetre = fenetre
    }
    RationItem(
        ration = ration,
        isSelected = choisie,
        onClick = {
            focusManager.clearFocus(force = true)
            viewModel.selectRation(ration)
        },
        onEdit = { ouvrir(if (estEtape) FenetreRations.EditionEtape(ration) else FenetreRations.Edition(ration)) },
        onDelete = { ouvrir(FenetreRations.Suppression(ration)) },
        onDuplicate = {
            viewModel.duplicateRation(ration)
            showSnackbar("${translate(RationKeys.DUPLICATED)} '${ration.name}'")
        },
        modifier = if (estEtape) Modifier.padding(start = 24.dp) else Modifier,
        estEtape = estEtape,
        onAjouterEtape = if (estEtape) null else ({ ouvrir(FenetreRations.NouvelleEtape(ration)) }),
        onSynthesePlan =
            if (PlanEvolutif.aUnPlan(consultation, ration)) ({ ouvrir(FenetreRations.Synthese(ration)) }) else null,
        lectureSeule = lectureSeule,
        tactile = tactile
    )
}

/**
 * Analyse de toutes les rations actuelles, ou de toutes les proposées, comme une seule. Rien sous deux rations : le
 * groupe se confondrait avec la ration.
 */
@Composable
private fun GroupesDeRations(consultation: ConsultationEv, viewModel: AnimalDetailViewModel) {
    val focusManager = LocalFocusManager.current
    val choisi by viewModel.rationAnalysisScope.collectAsState()
    val groupes = remember(consultation) {
        listOf(RationAnalysisScope.GROUPE_ACTUELLES, RationAnalysisScope.GROUPE_PROPOSEES)
            .associateWith { RationAggregator.rationsDuGroupe(consultation, it) }
    }
    if (groupes.values.sumOf { it.size } < 2) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        groupes.filterValues { it.isNotEmpty() }.forEach { (groupe, rations) ->
            RationGroupItem(
                scope = groupe,
                rations = rations,
                isSelected = choisi == groupe,
                onClick = {
                    focusManager.clearFocus(force = true)
                    viewModel.setRationAnalysisScope(groupe)
                }
            )
        }
    }
}
