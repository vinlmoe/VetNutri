package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Components.TexteReference
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.ViewModel.BiblioRefViewModel

/** Liste des références bibliographiques ; [onEditBiblioRef] reçoit l'identifiant de celle à ouvrir. */
@Composable
fun BiblioRefListView(
    viewModel: BiblioRefViewModel,
    onEditBiblioRef: (String) -> Unit,
    onCreateBiblioRef: () -> Unit
) {
    val biblioRefs by viewModel.allBiblioRefs.collectAsState()
    val message by viewModel.operationMessage.collectAsState()
    var recherche by remember { mutableStateOf("") }
    var aSupprimer by remember { mutableStateOf<BiblioRef?>(null) }
    val trouvees = lignesTrouvees(biblioRefs, recherche) {
        listOf(it.firstAuthor, it.year.toString(), it.completeRef, it.comments)
    }

    // Relue à chaque affichage de la vue
    LaunchedEffect(Unit) { viewModel.refreshBiblioRefs() }

    EcranCatalogue(
        bouton = { BoutonNouvelleFiche(translate("food_edit.biblio.add_button"), onCreateBiblioRef) },
        message = message,
        onMessageLu = viewModel::clearOperationMessage
    ) {
        ChampRecherche(recherche, { recherche = it }, translate("general.search"))
        Spacer(Modifier.height(AppSizes.paddingMedium))
        CartesCatalogue(
            fiches = trouvees,
            cle = { it.uuid },
            titre = translate("biblioRef.list.countTitleFormat", trouvees.size.toString()),
            vide = translate(if (recherche.isBlank()) "biblioRef.list.empty" else "biblioRef.list.noSearchResults")
        ) { biblioRef ->
            CarteBiblioRef(biblioRef, onEdit = { onEditBiblioRef(biblioRef.uuid) }) {
                ActionsFiche(
                    onModifier = { onEditBiblioRef(biblioRef.uuid) },
                    onDupliquer = { viewModel.saveBiblioRefDuplicated(biblioRef) },
                    onSupprimer = { aSupprimer = biblioRef }
                )
            }
        }
    }

    SuppressionFiche(
        table = "BIBLIO_REFS",
        fiche = aSupprimer,
        cle = { it.uuid },
        message = { translate("biblioRef.list.deleteConfirmMessageFormat", it.firstAuthor, it.year.toString()) },
        onFermer = { aSupprimer = null },
        onSupprimer = { viewModel.deleteBiblioRef(it) }
    )
}

/** Auteur et année, référence complète, commentaire, et les [actions] à droite. */
@Composable
private fun CarteBiblioRef(biblioRef: BiblioRef, onEdit: () -> Unit, actions: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onEdit), elevation = AppSizes.cardElevationNormal) {
        Row(Modifier.padding(AppSizes.paddingMedium), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)) {
                Text("${biblioRef.firstAuthor}, ${biblioRef.year}", style = MaterialTheme.typography.subtitle1)
                TexteReference(biblioRef, style = MaterialTheme.typography.body2)
                if (biblioRef.comments.isNotBlank()) Text(
                    translate("biblioRef.card.commentPrefixFormat", biblioRef.comments),
                    style = MaterialTheme.typography.caption
                )
            }
            actions()
        }
    }
}
