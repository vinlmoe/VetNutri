package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BasicNumberTextField
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.EtatModulePrevision
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.PreparateurPrevision
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ReglagesPrevisionPoids
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.SelectionRationsPrevision
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.selectionPrevision
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.enTexte

/** État du module (désactivé, silencieux, actif) et plancher d'apport. */
@Composable
internal fun DialogueReglagesPrevision(
    reglages: ReglagesPrevisionPoids,
    onDismiss: () -> Unit,
    onValider: (ReglagesPrevisionPoids) -> Unit
) {
    var etat by remember { mutableStateOf(reglages.etat) }
    var plancher by remember { mutableStateOf(energiePrevue(reglages.plancherKcalParKgMetabolique)) }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(translate("prevision.settings.title")) },
        text = {
            ColonneDeDialogue {
                EtatModulePrevision.entries.forEach { option ->
                    LigneRadio(etat == option, { etat = option }, Modifier.fillMaxWidth()) {
                        Column {
                            Text(translate("prevision.state.${option.name}"))
                            NotePrevision(translate("prevision.state.${option.name}.info"))
                        }
                    }
                }
                Text(translate("prevision.floor.label"), style = MaterialTheme.typography.subtitle2)
                BasicNumberTextField(plancher, { plancher = it }, Modifier.width(120.dp))
                NotePrevision(translate("prevision.floor.info"))
            }
        },
        confirmButton = {
            BoutonPrincipal(translate("general.save")) {
                val valeur = plancher.enNombre()?.takeIf { it > 0 } ?: ReglagesPrevisionPoids.PLANCHER_PAR_DEFAUT
                onValider(ReglagesPrevisionPoids(etat, valeur))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(translate("general.cancel")) } }
    )
}

@Composable
private fun ColonneDeDialogue(contenu: @Composable () -> Unit) = Column(
    modifier = Modifier.verticalScroll(rememberScrollState()),
    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
) { contenu() }

/**
 * Rations du suivi, consultation par consultation : ration réellement donnée avant (actuelle, le
 * passé) et ration donnée à partir de la consultation (proposée, le futur du modèle) ; plusieurs
 * rations cochées sont additionnées. « Début du suivi » fixe la première consultation du suivi.
 */
@Composable
internal fun DialogueRationsSuivi(
    animal: AnimalEv,
    onDismiss: () -> Unit,
    onEnregistrer: (ConsultationEv, SelectionRationsPrevision) -> Unit
) {
    val datees = remember(animal) { animal.consultations.filter { it.date != null }.sortedBy { it.date } }
    val suivi = remember(datees) { PreparateurPrevision.consultationsDuSuivi(datees).map { it.uuid }.toSet() }
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(translate("prevision.rations.title")) },
        text = {
            ColonneDeDialogue {
                NotePrevision(translate("prevision.rations.info"))
                datees.asReversed().forEach { c ->
                    key(c.uuid) { RationsDeConsultation(c, c.uuid in suivi) { onEnregistrer(c, it) } }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(translate("general.close")) } }
    )
}

/** Rations données avant et après la consultation [c] ; chaque changement est enregistré aussitôt. */
@Composable
private fun RationsDeConsultation(
    c: ConsultationEv,
    dansLeSuivi: Boolean,
    onEnregistrer: (SelectionRationsPrevision) -> Unit
) {
    var selection by remember(c.selectionPrevisionPoids) { mutableStateOf(c.selectionPrevision()) }
    fun changer(nouvelle: SelectionRationsPrevision) {
        selection = nouvelle
        onEnregistrer(nouvelle)
    }

    val rations = c.rations.filter { it.refRationParente == null }

    @Composable
    fun choix(titre: String, cochees: List<String>, onChange: (List<String>) -> Unit) {
        Text(translate(titre), style = MaterialTheme.typography.caption, fontWeight = FontWeight.Bold)
        rations.forEach { ration ->
            LigneACocher(
                texte = ration.name,
                coche = ration.uuid in cochees,
                onCoche = { onChange(if (it) cochees + ration.uuid else cochees - ration.uuid) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    Card(
        elevation = 0.dp,
        backgroundColor = if (dansLeSuivi) VetNutriColors.Primary.copy(alpha = 0.06f) else Color.Transparent
    ) {
        Column(Modifier.padding(AppSizes.paddingSmall)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${c.date?.enTexte()} — ${c.weight?.let { poidsPrevu(it) + " kg" } ?: "?"}",
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                LigneACocher(selection.debutSuivi, { changer(selection.copy(debutSuivi = it)) }) {
                    NotePrevision(translate("prevision.rations.start"))
                }
            }
            if (rations.isEmpty()) NotePrevision(translate("prevision.rations.none"))
            else {
                choix("prevision.rations.past", selection.actuelles) { changer(selection.copy(actuelles = it)) }
                choix("prevision.rations.future", selection.proposees) { changer(selection.copy(proposees = it)) }
            }
        }
    }
}
