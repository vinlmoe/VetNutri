package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Chart
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.View.Components.BarreRechercheAliments
import fr.vetbrain.vetnutri_mp.View.Components.BoutonTriAvance
import fr.vetbrain.vetnutri_mp.View.Components.ChargeurDeTeneurs
import fr.vetbrain.vetnutri_mp.View.Components.FiltreBase
import fr.vetbrain.vetnutri_mp.View.Components.FiltreEspece
import fr.vetbrain.vetnutri_mp.View.Components.FiltreIndications
import fr.vetbrain.vetnutri_mp.View.Components.FiltreType
import fr.vetbrain.vetnutri_mp.View.Components.GrilleFiltres
import fr.vetbrain.vetnutri_mp.View.Components.rememberAlimentsTrouves

/**
 * Choix de plusieurs aliments parmi [aliments] : une recherche, les aliments disponibles et ceux déjà choisis, puis
 * l'action [onPrimaryAction] sur la sélection. Celle-ci et les filtres peuvent être gardés par l'appelant.
 */
@Composable
fun AnalyseSelectionAlimentsView(
    aliments: List<AlimentEv>,
    onPrimaryAction: ((List<AlimentEv>) -> Unit)? = null,
    primaryActionLabel: String = translate(Chart.VIEW_GRAPHIC_ANALYSIS_ACTION),
    alimentsInitialementSelectionnes: List<AlimentEv> = emptyList(),
    onSelectionChanged: ((List<AlimentEv>) -> Unit)? = null,
    onLoadNutrients: ChargeurDeTeneurs? = null,
    filtersInitial: FoodSearchFilters = FoodSearchFilters(),
    onFiltersChange: ((FoodSearchFilters) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var choisis by remember { mutableStateOf(alimentsInitialementSelectionnes) }
    LaunchedEffect(choisis) { onSelectionChanged?.invoke(choisis) }
    LaunchedEffect(alimentsInitialementSelectionnes) { choisis = alimentsInitialementSelectionnes }

    var filtres by remember { mutableStateOf(filtersInitial) }
    LaunchedEffect(filtersInitial) { filtres = filtersInitial }
    LaunchedEffect(filtres) { onFiltersChange?.invoke(filtres) }

    val trouves = rememberAlimentsTrouves(aliments, filtres, chargerTeneurs = onLoadNutrients)
    val disponibles = remember(trouves, choisis) {
        val dejaChoisis = choisis.mapTo(HashSet()) { it.uuid }
        trouves.orEmpty().filter { it.uuid !in dejaChoisis }
    }
    val ajouter = { aliment: AlimentEv -> choisis = choisis + aliment }
    val retirer = { aliment: AlimentEv -> choisis = choisis.filter { it.uuid != aliment.uuid } }
    val boutons = BoutonsTout(
        onAjouter = { choisis = choisis + disponibles },
        onRetirer = { choisis = emptyList() },
        ajoutPossible = disponibles.isNotEmpty(),
        retraitPossible = choisis.isNotEmpty()
    )
    val titreDisponibles = translate(Chart.AVAILABLE_FOODS_COUNT, "${disponibles.size}")
    val titreChoisis = translate(Chart.SELECTED_FOODS_COUNT, "${choisis.size}")

    Card(modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
        Column(
            modifier = Modifier.fillMaxSize().padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            CarteRecherche(aliments, filtres, onFiltres = { filtres = it })
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                if (maxWidth < 800.dp) {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
                    ) {
                        CarteAliments(titreDisponibles, 4.dp) {
                            ListeAliments(disponibles, ajout = true, ajouter, Modifier.height(180.dp), 1.dp)
                        }
                        BoutonsToutEnLigne(boutons)
                        CarteAliments(titreChoisis, 4.dp) {
                            if (choisis.isEmpty()) Text(
                                translate("auto.view.analyseselectionalimentsview.aucun_aliment_selectionne"),
                                style = MaterialTheme.typography.caption,
                                color = couleurDiscrete(),
                                modifier = Modifier.padding(AppSizes.paddingSmall)
                            ) else ListeAliments(choisis, ajout = false, retirer, Modifier.height(120.dp), 1.dp)
                        }
                    }
                } else {
                    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
                        CarteAliments(titreDisponibles, AppSizes.paddingSmall, Modifier.weight(1f)) {
                            ListeAliments(disponibles, ajout = true, ajouter, Modifier.weight(1f), 2.dp)
                        }
                        BoutonsToutEnColonne(boutons)
                        CarteAliments(titreChoisis, AppSizes.paddingSmall, Modifier.weight(1f)) {
                            ListeAliments(choisis, ajout = false, retirer, Modifier.weight(1f), 2.dp)
                        }
                    }
                }
            }
            if (onPrimaryAction != null) Button(
                onClick = { onPrimaryAction(choisis) },
                enabled = choisis.isNotEmpty(),
                modifier = Modifier.align(Alignment.End)
            ) {
                Text(primaryActionLabel)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Default.ArrowForward, contentDescription = null)
            }
        }
    }
}

/** Recherche et filtres ; les résultats s'affichent dans les listes, pas ici. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CarteRecherche(
    aliments: List<AlimentEv>,
    filtres: FoodSearchFilters,
    onFiltres: (FoodSearchFilters) -> Unit
) = Card(Modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
    Column(
        modifier = Modifier.padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TitreDeListe(translate(Chart.SEARCH_FILTERS_TITLE))
            BoutonTriAvance(filtres, onFiltres)
        }
        BarreRechercheAliments(filtres, onFiltres, Modifier.fillMaxWidth())
        GrilleFiltres {
            FiltreType(filtres, onFiltres)
            FiltreEspece(filtres, onFiltres)
            FiltreBase(translate(Chart.FILTER_DATABASE_LABEL), aliments, filtres, onFiltres)
            FiltreIndications(filtres, onFiltres)
        }
    }
}

@Composable
private fun CarteAliments(
    titre: String,
    ecart: Dp,
    modifier: Modifier = Modifier,
    liste: @Composable ColumnScope.() -> Unit
) = Card(modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
    Column(Modifier.padding(AppSizes.paddingSmall)) {
        TitreDeListe(titre)
        Spacer(Modifier.height(ecart))
        liste()
    }
}

@Composable
private fun ListeAliments(
    aliments: List<AlimentEv>,
    ajout: Boolean,
    onClick: (AlimentEv) -> Unit,
    modifier: Modifier,
    espacement: Dp
) = LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(espacement)) {
    items(aliments, key = { it.uuid }) { aliment ->
        LigneSelection(
            titre = aliment.nom ?: translate("commun.sansNom"),
            sousTitre = listOfNotNull(aliment.brand, aliment.gamme).filter { it.isNotBlank() }.joinToString(" - ")
                .ifEmpty { translate("aliment.sansMarque") },
            ajout = ajout,
            onClick = { onClick(aliment) },
            styleSousTitre = MaterialTheme.typography.caption.copy(
                fontSize = 11.sp, color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
            )
        )
    }
}

/** [BoutonsToutEnColonne] pour un écran étroit. */
@Composable
private fun BoutonsToutEnLigne(boutons: BoutonsTout) = Card(Modifier.fillMaxWidth(), elevation = 1.dp) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(AppSizes.paddingSmall),
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BoutonTout(ajout = true, boutons, Modifier.weight(1f), tailleIcone = 16.dp)
        BoutonTout(ajout = false, boutons, Modifier.weight(1f), tailleIcone = 16.dp)
    }
}
