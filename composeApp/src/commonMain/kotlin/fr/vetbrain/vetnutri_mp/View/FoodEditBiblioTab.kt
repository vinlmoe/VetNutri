package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Components.IconeOuvrirReference
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Reference
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.Recherche

/** Publications attachées à l'aliment, et choix d'une nouvelle parmi celles de la base. */
@Composable
internal fun OngletBiblio(
    choisies: List<BiblioRef>,
    disponibles: List<BiblioRef>,
    onAjouter: (BiblioRef) -> Unit,
    onRetirer: (BiblioRef) -> Unit
) {
    var choixOuvert by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(vertical = 8.dp)) {
        BoutonPrincipal(onClick = { choixOuvert = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(translate("food_edit.biblio.add_button"))
        }
        Spacer(Modifier.height(8.dp))
        if (choisies.isEmpty()) Text(
            translate("food_edit.biblio.empty"),
            style = MaterialTheme.typography.body2,
            color = Color.Gray,
            modifier = Modifier.padding(vertical = 16.dp)
        )
        LazyColumn(Modifier.fillMaxSize()) {
            items(choisies, key = { it.uuid }) { ref ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp), elevation = 2.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Publication(ref, lignes = 2, Modifier.weight(1f))
                        IconeOuvrirReference(ref)
                        IconButton(onClick = { onRetirer(ref) }) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = translate(General.DELETE),
                                tint = MaterialTheme.colors.error
                            )
                        }
                    }
                }
            }
        }
    }
    if (choixOuvert) ChoixPublication(
        publications = remember(choisies, disponibles) {
            val dejaChoisies = choisies.mapTo(HashSet()) { it.uuid }
            disponibles.filter { it.uuid !in dejaChoisies }
        },
        onChoisir = {
            onAjouter(it)
            choixOuvert = false
        },
        onFermer = { choixOuvert = false }
    )
}

@Composable
private fun ChoixPublication(publications: List<BiblioRef>, onChoisir: (BiblioRef) -> Unit, onFermer: () -> Unit) {
    var recherche by remember { mutableStateOf("") }
    val trouvees = remember(publications, recherche) {
        publications.filter { Recherche.correspond(recherche, it.firstAuthor, it.completeRef, it.year.toString()) }
    }
    AppAlertDialog(
        onDismissRequest = onFermer,
        title = { Text(translate("food_edit.biblio.picker_title")) },
        text = {
            Column {
                ChampRecherche(recherche, { recherche = it }, translate("food_edit.biblio.search_placeholder"))
                Spacer(Modifier.height(8.dp))
                if (trouvees.isEmpty()) Text(translate(Reference.NONE_AVAILABLE), color = Color.Gray)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                    items(trouvees, key = { it.uuid }) { ref ->
                        TextButton(onClick = { onChoisir(ref) }, modifier = Modifier.fillMaxWidth()) {
                            Publication(ref, lignes = 1, Modifier.fillMaxWidth())
                        }
                        Divider()
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onFermer) { Text(translate(General.CLOSE)) } }
    )
}

/** Auteur et année, puis la référence complète sur [lignes] lignes au plus. */
@Composable
private fun Publication(ref: BiblioRef, lignes: Int, modifier: Modifier) = Column(modifier) {
    Text("${ref.firstAuthor} (${ref.year})", style = MaterialTheme.typography.subtitle2)
    if (ref.completeRef.isNotBlank()) Text(
        ref.completeRef,
        style = MaterialTheme.typography.caption,
        color = Color.Gray,
        maxLines = lignes
    )
}
