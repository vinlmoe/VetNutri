package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Tab
import androidx.compose.material.TabRow
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalDetail
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/**
 * Section « Graphique aliments » : choix des aliments puis leur analyse. La sélection est au ViewModel : elle reste
 * quand on change de section. [versDocuments] faux : rien ne sort de l'écran.
 */
@Composable
internal fun GraphiqueAliments(
    viewModel: AnimalDetailViewModel,
    versDocuments: Boolean
) {
    val aliments by viewModel.availableFoods.collectAsState()
    val analyse by viewModel.showAnalyseGraphique.collectAsState()
    val groupeA by viewModel.alimentsSelectionnes.collectAsState()
    when {
        aliments.isEmpty() -> MessageCentre {
            Text(
                text = translate(AnimalDetail.NO_FOOD_AVAILABLE),
                style = MaterialTheme.typography.h5,
                color = VetNutriColors.Primary
            )
            TexteAttenue(AnimalDetail.NO_FOOD_GRAPH_AVAILABLE)
        }
        analyse && groupeA.isNotEmpty() -> Analyse(viewModel, groupeA, versDocuments)
        else -> ChoixDesGroupes(viewModel, aliments, groupeA)
    }
}

@Composable
private fun MessageCentre(
    arrangement: Arrangement.Vertical = Arrangement.Center,
    contenu: @Composable () -> Unit
) = Column(
    modifier = Modifier.fillMaxSize().padding(AppSizes.paddingMedium),
    verticalArrangement = arrangement,
    horizontalAlignment = Alignment.CenterHorizontally
) { contenu() }

@Composable
private fun TexteAttenue(cle: String) = Text(
    text = translate(cle),
    style = MaterialTheme.typography.body1,
    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
)

/** Analyse du groupe A, comparé au groupe B si la comparaison est active. */
@Composable
private fun Analyse(
    viewModel: AnimalDetailViewModel,
    groupeA: List<AlimentEv>,
    versDocuments: Boolean
) {
    val groupeB by viewModel.alimentsGroupeB.collectAsState()
    val comparaison by viewModel.comparaisonActive.collectAsState()
    val nomGroupeA by viewModel.nomGroupeA.collectAsState()
    val nomGroupeB by viewModel.nomGroupeB.collectAsState()
    // Peut être chargée après l'ouverture
    val reference by viewModel.referenceUtilisee.collectAsState()
    val completsA = avecNutriments(viewModel, groupeA)
    val completsB = avecNutriments(viewModel, groupeB)
    if (completsA == null) {
        MessageCentre(Arrangement.spacedBy(AppSizes.paddingMedium, Alignment.CenterVertically)) {
            CircularProgressIndicator(color = VetNutriColors.Primary)
            TexteAttenue(AnimalDetail.LOADING_NUTRITION)
        }
        return
    }
    AnalyseGraphiqueAlimentsView(
        aliments = completsA,
        referenceEv = reference,
        viewModel = viewModel,
        onClose = { viewModel.hideAnalyseGraphique() },
        modifier = Modifier.fillMaxSize(),
        alimentsComparaison = completsB.takeIf { comparaison }.orEmpty(),
        nomGroupeA = nomGroupeA,
        nomGroupeB = nomGroupeB,
        versDocuments = versDocuments
    )
}

/**
 * [aliments] avec leurs valeurs nutritionnelles, lues en quelques requêtes ; null pendant la lecture. Un aliment
 * introuvable garde sa version sans valeurs.
 */
@Composable
private fun avecNutriments(viewModel: AnimalDetailViewModel, aliments: List<AlimentEv>): List<AlimentEv>? {
    val complets by produceState<List<AlimentEv>?>(null, aliments) {
        value = null
        val lus = lireOuNull("GraphiqueAliments", "Valeurs nutritionnelles illisibles") {
            viewModel.getAlimentsComplets(aliments.map { it.uuid })
        }.orEmpty()
        value = aliments.map { lus[it.uuid] ?: it }
    }
    return complets
}

/** Choix des aliments à analyser ; avec la comparaison, un onglet et un nom par groupe. */
@Composable
private fun ChoixDesGroupes(viewModel: AnimalDetailViewModel, aliments: List<AlimentEv>, groupeA: List<AlimentEv>) {
    val groupeB by viewModel.alimentsGroupeB.collectAsState()
    val comparaison by viewModel.comparaisonActive.collectAsState()
    val filtres by viewModel.analyseSelectionFilters.collectAsState()
    var ongletB by remember { mutableStateOf(false) }
    // Sans comparaison, seul le groupe A existe
    val surA = !comparaison || !ongletB

    Column(Modifier.fillMaxSize()) {
        if (comparaison) OngletsDesGroupes(viewModel, surA, groupeA.size, groupeB.size) { ongletB = it }
        else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { viewModel.setComparaisonActive(true) }) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(AppSizes.paddingSmall))
                Text(translate("graph.comparaison.enable"))
            }
        }
        // Chaque groupe a sa propre vue, qui garde sa sélection
        key(surA) {
            AnalyseSelectionAlimentsView(
                aliments = aliments,
                // Depuis le groupe B, l'analyse porte toujours sur le groupe A
                onPrimaryAction = { viewModel.lancerAnalyseGraphique(if (surA) it else groupeA) },
                alimentsInitialementSelectionnes = if (surA) groupeA else groupeB,
                onSelectionChanged = {
                    if (surA) viewModel.setAlimentsSelectionnes(it) else viewModel.setAlimentsGroupeB(it)
                },
                filtersInitial = filtres,
                onFiltersChange = { viewModel.setAnalyseSelectionFilters(it) },
                onLoadNutrients = { ids, nutriments -> viewModel.loadNutrientsForFoods(ids, nutriments) },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        }
    }
}

/** Onglets des groupes A et B, arrêt de la comparaison et nom du groupe de l'onglet. */
@Composable
private fun OngletsDesGroupes(
    viewModel: AnimalDetailViewModel,
    surA: Boolean,
    nombreA: Int,
    nombreB: Int,
    onOngletB: (Boolean) -> Unit
) {
    val nomGroupeA by viewModel.nomGroupeA.collectAsState()
    val nomGroupeB by viewModel.nomGroupeB.collectAsState()

    @Composable
    fun onglet(texte: String, choisi: Boolean, groupeB: Boolean) = Tab(
        selected = choisi,
        onClick = { onOngletB(groupeB) },
        text = { Text(texte, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        TabRow(
            selectedTabIndex = if (surA) 0 else 1,
            modifier = Modifier.weight(1f),
            backgroundColor = MaterialTheme.colors.surface
        ) {
            onglet(libelleGroupe("A", nomGroupeA, nombreA), choisi = surA, groupeB = false)
            onglet(libelleGroupe("B", nomGroupeB, nombreB), choisi = !surA, groupeB = true)
        }
        IconButton(onClick = { viewModel.setComparaisonActive(false) }) {
            Icon(Icons.Default.Close, contentDescription = translate("graph.comparaison.disable"))
        }
    }
    // Repris dans la comparaison et l'export
    ChampTexte(
        value = if (surA) nomGroupeA else nomGroupeB,
        onValueChange = { viewModel.setNomGroupe(surA, it) },
        label = { Text(translate("graph.groupe.nameLabel", if (surA) "A" else "B")) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = AppSizes.paddingSmall)
    )
    if (!surA) Text(
        text = translate("graph.groupe.info"),
        style = MaterialTheme.typography.caption,
        modifier = Modifier.padding(AppSizes.paddingSmall)
    )
}
