package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.RadioButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.sortedForDisplay
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.enTexte

/** Choix d'une ration à reprendre parmi celles d'autres [consultations], de la plus récente à la plus ancienne. */
@Composable
internal fun CopyRationDialog(
    consultations: List<ConsultationEv>,
    onDismiss: () -> Unit,
    onCopy: (ConsultationEv, Ration) -> Unit
) {
    var choisie by remember { mutableStateOf<Pair<ConsultationEv, Ration>?>(null) }
    val sources = remember(consultations) {
        consultations.filter { it.rations.isNotEmpty() }.sortedByDescending { it.date }
            .map { it to it.rations.sortedForDisplay() }
    }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(translate("copieRation.titre")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(translate("copieRation.aide"))
                if (sources.isEmpty()) Text(translate("copieRation.aucune"))
                else LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                    sources.forEach { (source, rations) ->
                        item(key = source.uuid) {
                            val date = source.date?.enTexte() ?: translate("copieRation.dateAbsente")
                            Text(
                                listOf(date, source.objectConsult).filter { it.isNotBlank() }.joinToString(" — "),
                                style = MaterialTheme.typography.subtitle2,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                        items(rations, key = { "${source.uuid}/${it.uuid}" }) { ration ->
                            val selectionnee =
                                choisie?.let { (c, r) -> c.uuid == source.uuid && r.uuid == ration.uuid } == true
                            OutlinedButton({ choisie = source to ration }, Modifier.fillMaxWidth()) {
                                RadioButton(selected = selectionnee, onClick = null)
                                Spacer(Modifier.width(8.dp))
                                Text(resume(ration), Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            BoutonPrincipal(translate("copieRation.copier"), enabled = choisie != null) {
                choisie?.let { (consultation, ration) -> onCopy(consultation, ration) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(translate("general.cancel")) } }
    )
}

/** « Entretien · Proposée · 4 aliments ». */
private fun resume(ration: Ration): String = listOf(
    ration.name.ifBlank { translate("copieRation.rationNumero", "${ration.number}") },
    translate(if (ration.actual) "copieRation.actuelle" else "copieRation.proposee"),
    translate("copieRation.nbAliments", ration.alimentMutableList.size.toString())
).joinToString(" · ")
