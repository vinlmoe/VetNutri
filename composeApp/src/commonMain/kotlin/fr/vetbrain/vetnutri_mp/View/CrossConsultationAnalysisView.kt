package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.CaseACocher
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneValeur
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Animal as AnimalKeys
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.CrossConsultationAnalysis
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Startup as StartupKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.ConsultationItem
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.SelectionSummary

/**
 * Sélection des consultations à analyser ensemble : recherche, filtres (espèce, mots-clés,
 * examen), liste à cocher et résumé de la sélection avec le bouton d'analyse.
 *
 * Grand écran : résumé à droite. Sous [AppSizes.breakpointCompact] : résumé en barre fixe en bas.
 */
@Composable
fun CrossConsultationAnalysisView(
    viewModel: CrossConsultationAnalysisViewModel,
    onNavigateBack: () -> Unit,
    onOpenResults: () -> Unit,
    onOpenGrading: () -> Unit,
    modifier: Modifier = Modifier
) {
    val summary by viewModel.summary.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadConsultations() }

    Column(modifier = modifier.fillMaxSize()) {
        TopBarSimple(title = translate(CrossConsultationAnalysis.TITLE), onNavigateBack = onNavigateBack) {
            TextButton(onClick = onOpenGrading) {
                Icon(
                    Icons.AutoMirrored.Filled.Assignment, contentDescription = null,
                    modifier = Modifier.size(18.dp), tint = VetNutriColors.Primary
                )
                Spacer(Modifier.width(6.dp))
                Text(translate(CrossConsultationAnalysis.OPEN_GRADING), color = VetNutriColors.PrimaryVariant)
            }
        }
        Divider()

        BoxWithConstraints(Modifier.fillMaxSize()) {
            val largeur = maxWidth
            if (largeur < AppSizes.breakpointCompact) {
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Filtres(viewModel)
                        ListeConsultations(viewModel, Modifier.weight(1f))
                    }
                    BarreSelection(summary, onOpenResults, onReset = viewModel::clearSelection)
                }
            } else {
                Row(
                    Modifier.fillMaxSize().padding(AppSizes.paddingMedium),
                    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
                ) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Filtres(viewModel)
                        ListeConsultations(viewModel, Modifier.weight(1f))
                    }
                    PanneauSelection(
                        summary, onOpenResults, onReset = viewModel::clearSelection,
                        modifier = Modifier.width(if (largeur < 1000.dp) 260.dp else 300.dp).fillMaxHeight()
                    )
                }
            }
        }
    }
}

/** Recherche et filtres (espèce, mots-clés, examen), repliables. */
@Composable
private fun Filtres(viewModel: CrossConsultationAnalysisViewModel) {
    val searchQuery by viewModel.searchQuery.collectAsState()
    val speciesFilter by viewModel.speciesFilter.collectAsState()
    val keywordFilter by viewModel.keywordFilter.collectAsState()
    val examIdFilter by viewModel.examIdFilter.collectAsState()
    val examExerciseIdFilter by viewModel.examExerciseIdFilter.collectAsState()
    // Repliés par défaut : la liste des consultations reste visible ; le bouton indique les filtres actifs
    var ouverts by remember { mutableStateOf(false) }
    val actifs = keywordFilter.size +
        listOf(speciesFilter != null, examIdFilter.isNotBlank(), examExerciseIdFilter.isNotBlank()).count { it }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChampRecherche(
                searchQuery, viewModel::setSearchQuery, translate(CrossConsultationAnalysis.SEARCH_LABEL),
                Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            TextButton(onClick = { ouverts = !ouverts }) {
                Icon(
                    if (ouverts) Icons.Default.ExpandLess else Icons.Default.FilterList,
                    contentDescription = null, modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (actifs > 0) translate("crossConsultation.filtresActifs", actifs.toString())
                    else translate("crossConsultation.filtres"),
                    fontSize = 13.sp
                )
            }
        }
        if (!ouverts) return@Column

        Card(elevation = 0.dp, border = BorderStroke(1.dp, VetNutriColors.Filet), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TitreDeFiltre(translate("animal.species"))
                FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
                    PuceFiltre(
                        translate("commun.toutes"), selectionnee = speciesFilter == null,
                        onClick = { viewModel.setSpeciesFilter(null) }
                    )
                    Espece.valuesExcept().forEach { e ->
                        PuceFiltre(
                            e.translateEnum(), selectionnee = speciesFilter == e,
                            onClick = { viewModel.setSpeciesFilter(e) }
                        )
                    }
                }
                TitreDeFiltre(translate(CrossConsultationAnalysis.KEYWORDS_LABEL))
                FiltreMotsCles(viewModel, keywordFilter)
                TitreDeFiltre(translate("crossConsultation.examen"))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChampExamen(translate(StartupKeys.EXAM_STUDENT_NUMBER), examIdFilter, viewModel::setExamIdFilter)
                    ChampExamen(
                        translate(AnimalKeys.EXAM_EXERCISE_ID), examExerciseIdFilter,
                        viewModel::setExamExerciseIdFilter
                    )
                }
            }
        }
    }
}

@Composable
private fun TitreDeFiltre(texte: String) =
    Text(texte, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = couleurDiscrete())

@Composable
private fun FiltreMotsCles(viewModel: CrossConsultationAnalysisViewModel, choisis: Set<String>) {
    val disponibles by viewModel.availableKeywords.collectAsState()
    if (disponibles.isEmpty()) {
        Text(
            translate(CrossConsultationAnalysis.KEYWORDS_EMPTY), style = MaterialTheme.typography.caption,
            color = couleurDiscrete()
        )
        return
    }
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        PuceFiltre(
            translate("commun.tous"), selectionnee = choisis.isEmpty(),
            onClick = { viewModel.clearKeywordFilter() }
        )
        disponibles.forEach { keyword ->
            PuceFiltre(
                keyword.label, selectionnee = keyword.uuid in choisis,
                onClick = { viewModel.toggleKeywordFilter(keyword.uuid) }
            )
        }
    }
}

@Composable
private fun RowScope.ChampExamen(libelle: String, valeur: String, onValeur: (String) -> Unit) {
    ChampTexte(
        value = valeur, onValueChange = onValeur, modifier = Modifier.weight(1f), singleLine = true,
        label = { Text(libelle, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    )
}

/** Consultations retenues par les filtres, à cocher une à une ou toutes ensemble. */
@Composable
private fun ListeConsultations(viewModel: CrossConsultationAnalysisViewModel, modifier: Modifier) {
    val isLoading by viewModel.isLoading.collectAsState()
    val consultations by viewModel.consultations.collectAsState()
    val toutes by viewModel.allItems.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    val visibles = remember(consultations) { consultations.map { it.consultationId } }
    val cochees = remember(visibles, selectedIds) { visibles.count { it in selectedIds } }
    val toutesCochees = visibles.isNotEmpty() && cochees == visibles.size

    Column(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
                .background(
                    VetNutriColors.Primary.copy(alpha = 0.06f), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)
                )
                .padding(end = 8.dp)
        ) {
            CaseACocher(
                toutesCochees,
                {
                    if (toutesCochees) viewModel.deselectAllVisible(visibles) else viewModel.selectAllVisible(visibles)
                },
                enabled = visibles.isNotEmpty()
            )
            val total = toutes.size.toString()
            Text(
                if (consultations.size == toutes.size) translate("crossConsultation.nbConsultations", total)
                else translate("crossConsultation.nbConsultationsFiltrees", consultations.size.toString(), total),
                fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f)
            )
            Text(
                translate("crossConsultation.nbCochees", cochees.toString()),
                fontSize = 12.sp, color = couleurDiscrete()
            )
        }
        Divider()

        when {
            isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = VetNutriColors.Primary)
            }
            consultations.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.SearchOff, contentDescription = null, tint = couleurDiscrete(),
                        modifier = Modifier.size(36.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(translate(CrossConsultationAnalysis.EMPTY), color = couleurDiscrete())
                }
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(consultations, key = { it.consultationId }) { item ->
                    LigneConsultation(item, item.consultationId in selectedIds) {
                        viewModel.toggleSelection(item.consultationId)
                    }
                    Divider(color = VetNutriColors.Filet)
                }
            }
        }
    }
}

@Composable
private fun LigneConsultation(item: ConsultationItem, cochee: Boolean, onBasculer: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .background(if (cochee) VetNutriColors.Primary.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onBasculer)
            .padding(end = 10.dp, top = 4.dp, bottom = 4.dp)
    ) {
        CaseACocher(cochee, { onBasculer() })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.animalName, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(Modifier.width(8.dp))
                Text(item.dateLabel, fontSize = 12.sp, color = couleurDiscrete())
            }
            Text(item.objective, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 4.dp) {
                Etiquette(item.speciesLabel)
                Etiquette(item.referenceLabel ?: translate("general.none"))
                Etiquette(translate("crossConsultation.nbRations", item.rationCount.toString()))
            }
        }
    }
}

@Composable
private fun Etiquette(texte: String) {
    Text(
        texte,
        fontSize = 11.sp,
        color = VetNutriColors.PrimaryVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.widthIn(max = 260.dp)
            .background(VetNutriColors.Primary.copy(alpha = 0.08f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp)
    )
}

/** Résumé de la sélection (grand écran). */
@Composable
private fun PanneauSelection(
    summary: SelectionSummary,
    onOpenResults: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier
) {
    Card(modifier, elevation = 0.dp, border = BorderStroke(1.dp, VetNutriColors.Filet)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(translate("crossConsultation.selectionTitre"), style = MaterialTheme.typography.h6)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    summary.selectedCount.toString(), fontSize = 34.sp, fontWeight = FontWeight.Bold,
                    color = VetNutriColors.PrimaryVariant
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    translate("crossConsultation.consultationsCochees"), fontSize = 13.sp,
                    modifier = Modifier.padding(bottom = 7.dp)
                )
            }
            Divider()
            LigneValeur(translate("crossConsultation.resume.animaux"), summary.distinctAnimals.toString())
            LigneValeur(translate("crossConsultation.resume.referentiels"), summary.distinctReferences.toString())
            LigneValeur(translate("crossConsultation.resume.rations"), summary.totalRations.toString())
            Spacer(Modifier.height(4.dp))
            BoutonPrincipal(
                onClick = onOpenResults, enabled = summary.selectedCount > 0,
                modifier = Modifier.fillMaxWidth().height(42.dp)
            ) {
                Icon(Icons.Default.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(translate(CrossConsultationAnalysis.OPEN_ANALYSIS))
            }
            if (summary.selectedCount == 0) {
                Text(translate("crossConsultation.aideSelection"), fontSize = 12.sp, color = couleurDiscrete())
            } else {
                TextButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
                    Text(translate("crossConsultation.viderSelection"), color = couleurDiscrete())
                }
            }
        }
    }
}

/** Résumé de la sélection (téléphone) : barre fixe sous la liste. */
@Composable
private fun BarreSelection(summary: SelectionSummary, onOpenResults: () -> Unit, onReset: () -> Unit) {
    Surface(elevation = 8.dp, color = MaterialTheme.colors.surface) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    translate("crossConsultation.nbSelectionnees", summary.selectedCount.toString()),
                    fontWeight = FontWeight.Bold, fontSize = 14.sp
                )
                Text(
                    translate(
                        "crossConsultation.resumeCourt",
                        summary.distinctAnimals.toString(), summary.totalRations.toString()
                    ),
                    fontSize = 12.sp, color = couleurDiscrete()
                )
            }
            if (summary.selectedCount > 0) {
                IconButton(onClick = onReset) {
                    Icon(Icons.Default.Close, contentDescription = translate("crossConsultation.viderSelection"))
                }
            }
            BoutonPrincipal(
                translate("crossConsultation.analyser"), enabled = summary.selectedCount > 0, onClick = onOpenResults
            )
        }
    }
}
