package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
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
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.AttenteLigne
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Components.MessagesEcran
import fr.vetbrain.vetnutri_mp.Components.TitrePartie
import fr.vetbrain.vetnutri_mp.Compte.MessageSite
import fr.vetbrain.vetnutri_mp.Compte.NatureMessage
import fr.vetbrain.vetnutri_mp.Compte.plateformeDuMessage
import fr.vetbrain.vetnutri_mp.Enumer.TextConstant
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.ViewModel.EcranMessagesSite
import fr.vetbrain.vetnutri_mp.ViewModel.MessagesSiteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel

/**
 * « Une idée, un bug ? » : écrire aux administrateurs du site, relire ses messages et leur état, les
 * effacer. Dit avant l'envoi qui lira le message et ce qui part avec lui (version, plateforme).
 */
@Composable
fun DialogueMessagesSite(synchronisation: SynchronisationService, onFermer: () -> Unit) {
    val viewModel = rememberViewModel(synchronisation) {
        MessagesSiteViewModel({ synchronisation.compte() }, TextConstant.VERSION.value, plateformeDuMessage())
    }
    val ecran by viewModel.ecran.collectAsState()
    LaunchedEffect(viewModel) { viewModel.charger() }
    var aEffacer by remember { mutableStateOf<MessageSite?>(null) }

    AppAlertDialog(
            // Un appui à côté de la fenêtre ne fait pas perdre un texte en cours
            onDismissRequest = { if (ecran.texte.isBlank()) onFermer() },
            title = { Text(translate("message.titre")) },
            text = {
                Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
                ) {
                    AttenteLigne(ecran.chargement)
                    if (ecran.indisponible) {
                        Text(translate("message.indisponible"), style = MaterialTheme.typography.body2)
                        return@Column
                    }
                    FormulaireMessage(ecran, viewModel)
                    if (ecran.messages.isNotEmpty()) {
                        Divider()
                        TitrePartie("message.miens")
                    }
                    ecran.messages.forEach { m -> LigneMessage(m, !ecran.chargement) { aEffacer = m } }
                }
            },
            confirmButton = {
                BoutonPrincipal(translate("commun.envoyer"), enabled = ecran.envoiPossible) { viewModel.envoyer() }
            },
            dismissButton = { BoutonTexte(translate("general.close"), onClick = onFermer) }
    )
    aEffacer?.let { m ->
        ConfirmDialog(
                title = translate("admin.messages.effacer.titre"), message = translate("message.effacer.confirmer"),
                onConfirm = { aEffacer = null; viewModel.effacer(m) }, onDismiss = { aEffacer = null },
                confirmText = translate("message.effacer"), isDestructive = true
        )
    }
}

/** Nature et texte du message, conseil pour l'écrire, ce qui part avec lui et résultat de l'envoi. */
@Composable
private fun FormulaireMessage(ecran: EcranMessagesSite, viewModel: MessagesSiteViewModel) {
    val petit = MaterialTheme.typography.caption
    Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
        NatureMessage.TOUTES.forEach { nature ->
            LigneRadio(translate("message.nature.$nature"), ecran.nature == nature, { viewModel.choisirNature(nature) })
        }
    }
    ChampTexte(
            value = ecran.texte, onValueChange = viewModel::ecrire, enabled = !ecran.chargement,
            label = { Text(translate("message.texte")) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 240.dp)
    )
    Text(translate(if (ecran.nature == NatureMessage.BUG) "message.aide.bug" else "message.aide.idee"), style = petit)
    Text(translate("message.joint", viewModel.version, viewModel.plateforme), style = petit)
    Text(translate("message.confidentialite"), style = petit)
    MessagesEcran(ecran.message, ecran.erreur)
}

/** Message déjà envoyé : nature, date, suivi et texte. */
@Composable
private fun LigneMessage(message: MessageSite, libre: Boolean, onEffacer: () -> Unit) =
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                        listOf(
                                libelle("message.nature", message.kind), dateHeureIsoLisible(message.createdAt),
                                libelle("message.suivi", message.status)
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.caption
                )
                Text(message.message, style = MaterialTheme.typography.body2)
            }
            BoutonTexte(translate("message.effacer"), libre, onClick = onEffacer)
        }
