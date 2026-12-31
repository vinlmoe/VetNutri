package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate

private const val BADGES_MAX = 5

/**
 * Carte à choix multiple : les premiers éléments choisis en badges, tous les autres à cocher dans une fenêtre, par
 * ordre alphabétique. [getIdentifiant] distingue les lignes de la liste et n'est jamais affiché.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> MultiSelectionCard(
    titre: String,
    elementsDisponibles: List<T>,
    elementsSelectionnes: List<T>,
    onSelectionChange: (List<T>) -> Unit,
    getLabel: (T) -> String,
    getIdentifiant: (T) -> String,
    couleurArrierePlan: Color,
    modifier: Modifier = Modifier
) {
    var afficherDialogue by remember { mutableStateOf(false) }

    Card(modifier = modifier.fillMaxWidth(), elevation = 4.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = titre, style = MaterialTheme.typography.h6)
            OutlinedButton(onClick = { afficherDialogue = true }, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (elementsSelectionnes.isEmpty()) translate(General.SELECT_PLACEHOLDER)
                        else translate("cards.selectedItemsCount", elementsSelectionnes.size.toString())
                    )
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                }
            }
            if (elementsSelectionnes.isNotEmpty()) FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                elementsSelectionnes.take(BADGES_MAX).forEach { element ->
                    Surface(
                        color = couleurArrierePlan.copy(alpha = 0.2f),
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.padding(vertical = 2.dp)
                    ) { Text(getLabel(element), Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) }
                }
                val restants = elementsSelectionnes.size - BADGES_MAX
                if (restants > 0) Text(translate("cards.moreItemsCount", restants.toString()))
            }
        }
    }

    if (afficherDialogue) Dialog(onDismissRequest = { afficherDialogue = false }) {
        val tries = remember(elementsDisponibles) { elementsDisponibles.sortedBy(getLabel) }
        Surface(
            shape = MaterialTheme.shapes.medium,
            elevation = 8.dp,
            modifier = Modifier.fillMaxWidth(0.9f).heightIn(max = 450.dp)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(titre, style = MaterialTheme.typography.h6, modifier = Modifier.padding(bottom = 16.dp))
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    tries.forEach { element ->
                        key(getIdentifiant(element)) {
                            LigneACocher(
                                getLabel(element),
                                element in elementsSelectionnes,
                                { coche ->
                                    onSelectionChange(
                                        if (coche) elementsSelectionnes + element else elementsSelectionnes - element
                                    )
                                },
                                Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                Button(
                    onClick = { afficherDialogue = false },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp)
                ) { Text(translate(General.CLOSE)) }
            }
        }
    }
}
