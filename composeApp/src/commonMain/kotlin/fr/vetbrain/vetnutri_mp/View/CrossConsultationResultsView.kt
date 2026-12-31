package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Tab
import androidx.compose.material.TabRow
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import fr.vetbrain.vetnutri_mp.Components.AdaptiveTabRow
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.RationSummary
import kotlin.math.roundToInt

/** Rations analysées : actuelles, proposées ou toutes. */
private enum class FiltreRations(val actualOnly: Boolean?) {
    ACTUELLES(true),
    PROPOSEES(false),
    TOUTES(null)
}

/** Rations de la sélection : celles du filtre, et les deux groupes que les boîtes comparent. */
private class RationsSelectionnees(
    val affichees: List<RationSummary>,
    val actuelles: List<RationSummary>,
    val proposees: List<RationSummary>
)

/** Réglages du graphique, gardés d'un onglet à l'autre. */
@Stable
private class ReglagesGraphique(initiale: MetriqueCroisee) {
    var metrique by mutableStateOf(initiale)
    var expression by mutableStateOf(ApportExpression.ABSOLU)
    var boites by mutableStateOf(false)
    var points by mutableStateOf(true)
    var trier by mutableStateOf(false)
    val mesure: MesureCroisee get() = MesureCroisee(metrique, expression)
}

private const val ONGLET_RATIONS = 0
private const val ONGLET_GRAPHIQUE = 1
private const val ONGLET_STATISTIQUES = 2

/**
 * Résultats de l'analyse croisée : rations des consultations sélectionnées, graphique d'un
 * nutriment ou d'un rapport (barres par ration ou boîtes à moustaches actuelles / proposées) et
 * statistiques comparées des rations actuelles et proposées.
 *
 * Grand écran : liste des rations à gauche, graphique et statistiques à droite. Sous
 * [AppSizes.breakpointCompact] : trois onglets.
 */
@Composable
fun CrossConsultationResultsView(
    viewModel: CrossConsultationAnalysisViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val selected by viewModel.selectedIds.collectAsState()
    val metriques = remember { metriquesCroisees() }
    val reglages = remember {
        ReglagesGraphique(metriques.first { it.cle == cleNutriment(NutrientMain.PROTEINE) })
    }
    var filtre by remember { mutableStateOf(FiltreRations.ACTUELLES) }
    var onglet by remember { mutableStateOf(ONGLET_RATIONS) }
    val rations = remember(selected, filtre) {
        RationsSelectionnees(
            affichees = viewModel.getSelectedRations(filtre.actualOnly),
            actuelles = viewModel.getSelectedRations(actualOnly = true),
            proposees = viewModel.getSelectedRations(actualOnly = false)
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        TopBarSimple(
            title = translate("auto.view.crossconsultationresultsview.analyse_des_consultations"),
            onNavigateBack = onNavigateBack
        )
        Divider()
        if (selected.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    translate(
                        "auto.view.crossconsultationresultsview." +
                            "aucune_selection_active_revenez_sur_l_ecran_prec"
                    ),
                    color = couleurDiscrete()
                )
            }
            return
        }

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val largeur = maxWidth
            if (largeur < AppSizes.breakpointCompact) {
                Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    FiltresRations(rations, filtre) { filtre = it }
                    TabRow(
                        selectedTabIndex = onglet, backgroundColor = MaterialTheme.colors.surface,
                        contentColor = VetNutriColors.Primary
                    ) {
                        listOf("rations", "graphique", "statistiques").forEachIndexed { i, cle ->
                            Tab(selected = onglet == i, onClick = { onglet = i }, text = {
                                Text(translate("crossConsultation.onglet.$cle"), fontSize = 12.sp, maxLines = 1)
                            })
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                        when (onglet) {
                            ONGLET_RATIONS -> ListeRations(rations.affichees, reglages.mesure, Modifier.fillMaxSize())
                            ONGLET_GRAPHIQUE ->
                                OngletGraphique(viewModel, metriques, reglages, rations, Modifier.fillMaxSize())
                            else -> StatistiquesNutriments(viewModel, compact = true, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxSize().padding(AppSizes.paddingMedium),
                    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
                ) {
                    Column(Modifier.width(if (largeur < 1100.dp) 280.dp else 340.dp).fillMaxHeight()) {
                        Text(translate("crossConsultation.rationsLabel"), style = MaterialTheme.typography.h6)
                        Spacer(Modifier.height(6.dp))
                        FiltresRations(rations, filtre) { filtre = it }
                        ListeRations(rations.affichees, reglages.mesure, Modifier.weight(1f))
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        val statistiques = onglet == ONGLET_STATISTIQUES
                        AdaptiveTabRow(
                            tabCount = 2, selectedTabIndex = if (statistiques) 1 else 0,
                            backgroundColor = MaterialTheme.colors.surface
                        ) {
                            OngletLarge("graphique", !statistiques) { onglet = ONGLET_GRAPHIQUE }
                            OngletLarge("statistiques", statistiques) { onglet = ONGLET_STATISTIQUES }
                        }
                        Spacer(Modifier.height(8.dp))
                        val place = Modifier.fillMaxWidth().weight(1f)
                        if (statistiques) StatistiquesNutriments(viewModel, compact = false, modifier = place)
                        else OngletGraphique(viewModel, metriques, reglages, rations, place)
                    }
                }
            }
        }
    }
}

@Composable
private fun OngletLarge(cle: String, choisi: Boolean, onChoisir: () -> Unit) {
    Tab(
        selected = choisi, onClick = onChoisir,
        selectedContentColor = VetNutriColors.Primary, unselectedContentColor = couleurDiscrete(),
        text = { Text(translate("crossConsultation.onglet.$cle")) }
    )
}

@Composable
private fun FiltresRations(rations: RationsSelectionnees, choisi: FiltreRations, onChoisir: (FiltreRations) -> Unit) {
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp, modifier = Modifier.padding(bottom = 6.dp)) {
        FiltreRations.entries.forEach { f ->
            val nombre = when (f) {
                FiltreRations.ACTUELLES -> rations.actuelles.size
                FiltreRations.PROPOSEES -> rations.proposees.size
                FiltreRations.TOUTES -> rations.actuelles.size + rations.proposees.size
            }
            PuceFiltre(
                translate("crossConsultation.filtre.${f.name}", nombre.toString()),
                selectionnee = choisi == f, onClick = { onChoisir(f) }
            )
        }
    }
}

/** Choix de la métrique et de son tracé, résumé chiffré des séries tracées, puis graphique. */
@Composable
private fun OngletGraphique(
    viewModel: CrossConsultationAnalysisViewModel,
    metriques: List<MetriqueCroisee>,
    reglages: ReglagesGraphique,
    rations: RationsSelectionnees,
    modifier: Modifier
) {
    val mesure = reglages.mesure
    val affichees = remember(rations, mesure, reglages.trier) {
        mesure.mesurer(rations.affichees).let { l -> if (reglages.trier) l.sortedByDescending { it.valeur } else l }
    }
    val actuelles = remember(rations, mesure) { mesure.mesurer(rations.actuelles) }
    val proposees = remember(rations, mesure) { mesure.mesurer(rations.proposees) }
    val nonTracees =
        if (!reglages.boites) rations.affichees.size - affichees.size
        else rations.actuelles.size + rations.proposees.size - actuelles.size - proposees.size

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoixDeLaMesure(metriques, reglages)
        FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
            PuceFiltre(
                translate("auto.view.crossconsultationresultsview.barres"),
                selectionnee = !reglages.boites, onClick = { reglages.boites = false }
            )
            PuceFiltre(
                translate("crossConsultation.boites"),
                selectionnee = reglages.boites, onClick = { reglages.boites = true }
            )
            if (reglages.boites) {
                PuceFiltre(
                    translate("crossConsultation.points"),
                    selectionnee = reglages.points, onClick = { reglages.points = !reglages.points }
                )
            } else {
                PuceFiltre(
                    translate("crossConsultation.trierValeur"),
                    selectionnee = reglages.trier, onClick = { reglages.trier = !reglages.trier }
                )
            }
        }

        val groupes = listOf(
            GroupeCompare(
                translate("auto.view.crossconsultationresultsview.actuelles"), couleurActuelle, actuelles
            ),
            GroupeCompare(
                translate("auto.view.crossconsultationresultsview.proposees"), couleurProposee, proposees
            )
        )
        Column(
            Modifier.fillMaxWidth()
                .background(VetNutriColors.Primary.copy(alpha = 0.05f), RoundedCornerShape(6.dp))
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (reglages.boites) groupes.forEach { ResumeSerie(viewModel, it.libelle, it.rations) }
            else ResumeSerie(viewModel, translate("crossConsultation.rationsAffichees"), affichees)
            if (nonTracees > 0) {
                Text(
                    translate("crossConsultation.nonTracees", nonTracees.toString()),
                    fontSize = 12.sp, color = couleurDiscrete()
                )
            }
        }

        val place = Modifier.fillMaxWidth().weight(1f).heightIn(min = 220.dp)
        if (reglages.boites) BoitesComparees(groupes, reglages.points, mesure, place)
        else BarresParRation(affichees, mesure, place)
    }
}

/** Nutriment ou rapport tracé, et expression des apports. */
@Composable
private fun ChoixDeLaMesure(metriques: List<MetriqueCroisee>, reglages: ReglagesGraphique) {
    var ouvert by remember { mutableStateOf(false) }
    val metrique = reglages.metrique
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(
                translate("auto.view.crossconsultationresultsview.nutriment_rapport"),
                fontSize = 10.sp, color = couleurDiscrete()
            )
            OutlinedButton(
                onClick = { ouvert = true }, modifier = Modifier.fillMaxWidth().height(40.dp),
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Text(
                    "${metrique.libelle} (${metrique.unite})", fontSize = 13.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, color = MaterialTheme.colors.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
        }
        DropdownField(
            label = translate("auto.view.crossconsultationresultsview.expression_des_apports"),
            selectedValue = reglages.expression,
            options = ApportExpression.entries,
            onValueChange = { reglages.expression = it },
            valueToString = { it.libelle },
            enabled = !metrique.estRapport,
            modifier = Modifier.weight(1f)
        )
    }
    if (ouvert) {
        SelecteurMetrique(
            metriques, metrique,
            onChoix = {
                reglages.metrique = it
                ouvert = false
            },
            onDismiss = { ouvert = false }
        )
    }
}

@Composable
private fun ResumeSerie(viewModel: CrossConsultationAnalysisViewModel, nom: String, rations: List<RationMesuree>) {
    val s = remember(rations) { viewModel.describe(rations.map { it.valeur.toDouble() }) }
    Text(
        if (s == null) translate("crossConsultation.resumeSerieVide", nom)
        else translate(
            "crossConsultation.resumeSerie", nom, s.count.toString(), formaterStatistique(s.mean),
            formaterStatistique(s.stdDev), formaterStatistique(s.median), formaterStatistique(s.min),
            formaterStatistique(s.max)
        ),
        fontSize = 12.sp
    )
}

/** Liste des nutriments et rapports, groupée, avec recherche. */
@Composable
private fun SelecteurMetrique(
    metriques: List<MetriqueCroisee>,
    actuelle: MetriqueCroisee,
    onChoix: (MetriqueCroisee) -> Unit,
    onDismiss: () -> Unit
) {
    var requete by remember { mutableStateOf("") }
    val index = remember(metriques) { metriques.map { it to Recherche.indexer(it.libelle, it.groupe) } }
    val groupes = remember(index, requete) {
        val mots = Recherche.mots(requete)
        index.filter { (_, texte) -> Recherche.correspond(mots, texte) }.map { it.first }.groupBy { it.groupe }
    }
    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth().heightIn(max = 560.dp), elevation = 8.dp) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        translate("crossConsultation.choisirMetrique"), style = MaterialTheme.typography.h6,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = translate("general.close"))
                    }
                }
                ChampRecherche(requete, { requete = it }, translate("crossConsultation.rechercherNutriment"))
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    groupes.forEach { (groupe, liste) ->
                        item(key = "g:$groupe") {
                            Text(
                                groupe, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                color = VetNutriColors.PrimaryVariant,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
                            )
                        }
                        items(liste, key = { it.cle }) { LigneMetrique(it, it.cle == actuelle.cle) { onChoix(it) } }
                    }
                    if (groupes.isEmpty()) item {
                        Text(
                            translate("crossConsultation.aucunNutriment"), color = couleurDiscrete(),
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LigneMetrique(metrique: MetriqueCroisee, choisie: Boolean, onChoisir: () -> Unit) {
    val fond = if (choisie) VetNutriColors.Primary.copy(alpha = 0.12f) else Color.Transparent
    Row(
        Modifier.fillMaxWidth()
            .background(fond, RoundedCornerShape(4.dp))
            .clickable(onClick = onChoisir)
            .padding(horizontal = 8.dp, vertical = 7.dp)
    ) {
        Text(metrique.libelle, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(metrique.unite, fontSize = 12.sp, color = couleurDiscrete())
    }
}

/** Rations du filtre et leur valeur pour la mesure choisie. */
@Composable
private fun ListeRations(rations: List<RationSummary>, mesure: MesureCroisee, modifier: Modifier) {
    if (rations.isEmpty()) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
                translate("crossConsultation.aucuneRation"), color = couleurDiscrete(), textAlign = TextAlign.Center
            )
        }
        return
    }
    LazyColumn(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(rations, key = { it.rationId }) { CarteRation(it, mesure) }
    }
}

@Composable
private fun CarteRation(ration: RationSummary, mesure: MesureCroisee) {
    Card(elevation = 0.dp, border = BorderStroke(1.dp, VetNutriColors.Filet), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier.padding(top = 4.dp).size(width = 4.dp, height = 34.dp)
                    .background(ration.couleur, RoundedCornerShape(2.dp))
            )
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    ration.name, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    "${ration.animalName} • ${ration.consultationDate}", fontSize = 12.sp,
                    color = couleurDiscrete(), maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOfNotNull(
                        ration.referenceLabel, ration.speciesLabel, "${ration.quantity.roundToInt()} g",
                        ration.libelleStatut
                    ).joinToString(" · "),
                    fontSize = 11.sp, color = couleurDiscrete(), maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                val valeur = mesure.valeur(ration)
                Text(
                    if (valeur.isFinite()) nombreCourt(valeur.toDouble(), 1) else "—",
                    fontWeight = FontWeight.Bold, fontSize = 13.sp, color = VetNutriColors.PrimaryVariant
                )
                Text(mesure.metrique.unite, fontSize = 10.sp, color = couleurDiscrete())
            }
        }
    }
}
