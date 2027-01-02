package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.Card
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.AccesPublics.AccesVisite
import fr.vetbrain.vetnutri_mp.AccesPublics.CodeDeTdRecu
import fr.vetbrain.vetnutri_mp.AccesPublics.FicheVisitee
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.ViewModel.MesTdViewModel

/** Copie d'une fiche de TD présente dans la base : [ficheId] celle de l'enseignant, [animalId] la sienne. */
class CopieDeTd(val ficheId: String, val animalId: String, val nom: String)

/** Ce que l'onglet « Mes TD » demande à l'application. */
class ActionsMesTd(
    val viewModel: MesTdViewModel,
    val copies: List<CopieDeTd>,
    /** Espace ouvert, où vont les copies. */
    val espace: String?,
    val onCopier: (FicheVisitee) -> Unit,
    val onOuvrir: (animalId: String) -> Unit
)

/** Onglet « Mes TD » : ouvrir un TD par son code, en copier les fiches, retrouver ses copies. */
@Composable
internal fun OngletMesTd(actions: ActionsMesTd) {
    val viewModel = actions.viewModel
    val ecran by viewModel.ecran.collectAsState()
    // Code arrivé de la page sans compte (« Copier dans mon espace ») : ouvert une fois
    LaunchedEffect(viewModel) { CodeDeTdRecu.prendre()?.let { viewModel.ouvrir(it) } }

    Text(translate("td.aide"), style = MaterialTheme.typography.body2)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        ChampTexte(
            value = ecran.saisie, onValueChange = viewModel::saisir, singleLine = true,
            label = { Text(translate("td.code")) }, modifier = Modifier.weight(1f)
        )
        BoutonPrincipal(
            translate("commun.ouvrir"), onClick = { viewModel.ouvrir() },
            enabled = ecran.saisie.isNotBlank() && !ecran.enCours
        )
    }
    if (ecran.enCours || ecran.copie != null)
        LinearProgressIndicator(Modifier.fillMaxWidth(), color = VetNutriColors.Primary)
    ecran.erreur?.let { Text(it, color = VetNutriColors.Error) }
    ecran.td?.let { TdOuvert(it, actions, libre = !ecran.enCours && ecran.copie == null) }

    if (actions.copies.isEmpty()) return
    Text(translate("td.copies"), style = MaterialTheme.typography.h6)
    actions.copies.forEach { copie ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(copie.nom, Modifier.weight(1f), style = MaterialTheme.typography.body1)
            TextButton(onClick = { actions.onOuvrir(copie.animalId) }) { Text(translate("commun.ouvrir")) }
        }
    }
}

/** Le TD ouvert : sa consigne et ses fiches, à copier ou déjà copiées. */
@Composable
private fun TdOuvert(td: AccesVisite, actions: ActionsMesTd, libre: Boolean) {
    Card(Modifier.fillMaxWidth(), elevation = 1.dp) {
        Column(Modifier.padding(AppSizes.paddingMedium), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(td.title, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Medium)
            td.instructions?.let { SelectionContainer { Text(it, style = MaterialTheme.typography.body2) } }
            if (td.files.isEmpty()) TexteDiscret(translate("tp.visite.vide"))
            td.files.forEach { fiche ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(fiche.title, Modifier.weight(1f), style = MaterialTheme.typography.body1)
                    val copie = actions.copies.firstOrNull { it.ficheId == fiche.id }
                    if (copie != null) OutlinedButton(onClick = { actions.onOuvrir(copie.animalId) }) {
                        Text(translate("td.ouvrirCopie"))
                    } else BoutonPrincipal(
                        translate("td.copier"), enabled = libre,
                        onClick = { actions.viewModel.copier(fiche, actions.onCopier) }
                    )
                }
            }
            if (td.files.any { it.correction }) TexteDiscret(
                translate(if (td.corrections) "td.corriges.copies" else "td.corriges.attente")
            )
            actions.espace?.let { TexteDiscret(translate("td.espace", it)) }
            td.expiresAt?.let { TexteDiscret(translate("tp.visite.jusquau", dateHeureIsoLisible(it))) }
        }
    }
}
