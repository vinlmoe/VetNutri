package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Scaffold
import androidx.compose.material.Snackbar
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.BulkAddBiblioToFoodsViewModel

/** Attache une ou plusieurs publications, choisies à gauche, à tous les aliments choisis à droite. */
@Composable
fun BulkAddBiblioToFoodsView(viewModel: BulkAddBiblioToFoodsViewModel, onNavigateBack: () -> Unit) {
    val aliments by viewModel.allFoods.collectAsState()
    val choisies by viewModel.selectedBiblioRefIds.collectAsState()
    val enChargement by viewModel.loading.collectAsState()
    val erreur by viewModel.error.collectAsState()
    val resultat by viewModel.resultMessage.collectAsState()
    var avertissement by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        Scaffold(topBar = { TopBarSimple(translate("biblioMasse.titre"), onNavigateBack) }) { marges ->
            Row(Modifier.fillMaxSize().padding(marges)) {
                ChoixPublications(viewModel, choisies, Modifier.weight(0.35f).fillMaxHeight().padding(16.dp))
                Divider(Modifier.fillMaxHeight().width(1.dp))
                Box(Modifier.weight(0.65f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    if (enChargement) CircularProgressIndicator(color = VetNutriColors.Primary)
                    else AnalyseSelectionAlimentsView(
                        aliments = aliments,
                        onPrimaryAction = { cibles ->
                            avertissement = if (choisies.isEmpty()) translate("biblioAliments.aChoisir") else null
                            if (choisies.isNotEmpty()) viewModel.applyToFoods(cibles.map { it.uuid })
                        },
                        primaryActionLabel = translate("biblioAliments.ajouter"),
                        modifier = Modifier.fillMaxSize().padding(16.dp)
                    )
                }
            }
        }
        (avertissement ?: erreur.ifEmpty { null } ?: resultat)?.let { message ->
            Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                action = {
                    TextButton(
                        onClick = {
                            avertissement = null
                            viewModel.clearMessages()
                        }
                    ) { Text(translate("general.ok")) }
                }
            ) { Text(message) }
        }
    }
}

/** Publications de la bibliothèque, filtrées par une recherche, et le nombre de celles qui sont cochées. */
@Composable
private fun ChoixPublications(viewModel: BulkAddBiblioToFoodsViewModel, choisies: Set<String>, modifier: Modifier) {
    val publications by viewModel.availableBiblioRefs.collectAsState()
    var recherche by remember { mutableStateOf("") }
    val trouvees = lignesTrouvees(publications, recherche) {
        listOf(it.firstAuthor, it.completeRef, it.year.toString())
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(translate("biblioMasse.references"), style = MaterialTheme.typography.h6)
        ChampTexte(
            value = recherche,
            onValueChange = { recherche = it },
            label = { Text(translate("biblioMasse.rechercher")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(translate("commun.nbSelectionnees", "${choisies.size}"), style = MaterialTheme.typography.caption)
        if (trouvees.isEmpty()) Text(translate("biblioAliments.aucune"), style = MaterialTheme.typography.body2)
        else LazyColumn(Modifier.weight(1f)) {
            items(trouvees, key = { it.uuid }) { publication ->
                LigneACocher(
                    coche = publication.uuid in choisies,
                    onCoche = { viewModel.toggleBiblioRef(publication.uuid) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    Column {
                        Text(
                            "${publication.firstAuthor} (${publication.year})", style = MaterialTheme.typography.body1
                        )
                        Text(publication.completeRef, style = MaterialTheme.typography.caption, maxLines = 2)
                    }
                }
                Divider()
            }
        }
    }
}
