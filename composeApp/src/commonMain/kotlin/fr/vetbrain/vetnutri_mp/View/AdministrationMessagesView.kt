package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Administration.exporterPourIa
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.TexteErreur
import fr.vetbrain.vetnutri_mp.Components.rememberOuvrirAdresse
import fr.vetbrain.vetnutri_mp.Compte.AuteurMessage
import fr.vetbrain.vetnutri_mp.Compte.EtatMessage
import fr.vetbrain.vetnutri_mp.Compte.MessageSite
import fr.vetbrain.vetnutri_mp.Export.exporterTexte
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.aujourdhui
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import fr.vetbrain.vetnutri_mp.Utils.rememberCopierTexte
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.Utils.signalerEchecEnregistrement
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranAdministration
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import kotlinx.coroutines.launch

/** Au-delà, le texte à relire n'est montré qu'en partie, non modifiable : un champ si long bloquerait l'écran. */
private const val TEXTE_MODIFIABLE_MAX = 40_000

/** Au-delà, le presse-papiers d'un téléphone refuse le texte : seul l'enregistrement est proposé. */
private const val TEXTE_COPIABLE_MAX = 200_000

/**
 * Onglet « Messages » de l'administration : idées et bugs signalés par les utilisateurs, à lire ou
 * traités. Répondre ouvre le logiciel de courriel ; « Exporter pour une IA » prépare un texte sans
 * auteur, relu avant d'être copié ou enregistré ([exporterPourIa]).
 */
@Composable
internal fun OngletMessages(viewModel: AdministrationSiteViewModel, ecran: EcranAdministration, recherche: String) {
    if (ecran.messagesIndisponibles) {
        TexteDiscret(translate("admin.messages.indisponible"), MaterialTheme.typography.body2)
        return
    }
    var aEffacer by remember { mutableStateOf<MessageSite?>(null) }
    var texteIa by remember { mutableStateOf<String?>(null) }

    TexteDiscret(translate("admin.messages.aide"))
    FiltreStatut(EtatMessage.TOUS, ecran.etatMessages, "message.etat") { viewModel.choisirEtatMessages(it) }
    val tous = ecran.messages.orEmpty()
    if (tous.isEmpty() && !ecran.chargement) {
        TexteDiscret(translate("admin.messages.aucun"), MaterialTheme.typography.body2)
    }
    val messages = lignesTrouvees(tous, recherche) {
        listOf(
                it.message, libelle("message.nature", it.kind), it.author?.displayName, it.author?.email,
                it.appVersion, it.platform, dateHeureIsoLisible(it.createdAt)
        )
    }
    CompteRecherche(messages.size, tous.size)
    if (ecran.totalMessages > tous.size) {
        TexteErreur(translate("admin.messages.limite", tous.size.toString(), ecran.totalMessages.toString()))
    }
    if (messages.isNotEmpty()) {
        BoutonContour(translate("admin.messages.ia.exporter", messages.size.toString())) {
            texteIa = exporterPourIa(messages, aujourdhui().toString())
        }
    }
    messages.forEach { m ->
        CarteMessageUtilisateur(m, !ecran.chargement, { viewModel.basculerMessage(m) }) { aEffacer = m }
    }

    aEffacer?.let { m ->
        ConfirmDialog(
                title = translate("admin.messages.effacer.titre"),
                message = translate("admin.messages.effacer.confirmer"),
                onConfirm = { aEffacer = null; viewModel.effacerMessageUtilisateur(m) },
                onDismiss = { aEffacer = null },
                confirmText = translate("message.effacer"), isDestructive = true
        )
    }
    texteIa?.let { DialogueExportIa(it) { texteIa = null } }
}

/** Un message, son auteur et l'appareil d'où il vient ; [libre] : aucune action n'est en cours. */
@Composable
private fun CarteMessageUtilisateur(
        message: MessageSite, libre: Boolean, onBasculer: () -> Unit, onEffacer: () -> Unit
) = CarteTitree("${libelle("message.nature", message.kind)} · ${dateHeureIsoLisible(message.createdAt)}") {
    TexteDiscret(message.author?.description().orEmpty(), MaterialTheme.typography.body2)
    Text(message.message, style = MaterialTheme.typography.body2)
    TexteDiscret(
            listOfNotNull(
                    message.appVersion?.let { translate("admin.messages.version", it) }, message.platform,
                    message.handledAt?.let { translate("admin.messages.traiteLe", dateHeureIsoLisible(it)) }
            ).joinToString(" · ")
    )
    val ouvrir = rememberOuvrirAdresse()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        val traite = message.status == EtatMessage.TRAITE
        BoutonPrincipal(
                translate(if (traite) "admin.messages.rouvrir" else "admin.messages.traiter"),
                enabled = libre, onClick = onBasculer
        )
        message.author?.email.ouNullSiVide()?.let { adresse ->
            BoutonContour(translate("admin.messages.repondre")) {
                val objet = translate("admin.messages.repondre.objet").encodeURLParameter()
                ouvrir("mailto:${adresse.encodeURLPathPart()}?subject=$objet")
            }
        }
        BoutonTexte(translate("message.effacer"), libre, destructif = true, onClick = onEffacer)
    }
}

/** « Nom · adresse · type de compte », sans ce qui n'est pas renseigné. */
private fun AuteurMessage.description(): String = listOfNotNull(
        displayName.ouNullSiVide(), email.ouNullSiVide(),
        profession.ouNullSiVide()?.let { libelle("web.inscription.profession", it) }
).joinToString(" · ")

/** Relecture (et retouche) du texte destiné à une IA, puis copie ou enregistrement. */
@Composable
private fun DialogueExportIa(texteInitial: String, onFermer: () -> Unit) {
    var texte by remember(texteInitial) { mutableStateOf(texteInitial) }
    var copie by remember(texteInitial) { mutableStateOf(false) }
    val copier = rememberCopierTexte()
    val portee = rememberCoroutineScope()
    val petit = MaterialTheme.typography.caption
    AppAlertDialog(
            onDismissRequest = onFermer,
            title = { Text(translate("admin.messages.ia.titre")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                    Text(translate("admin.messages.ia.relire"), style = MaterialTheme.typography.body2)
                    if (texteInitial.length <= TEXTE_MODIFIABLE_MAX) {
                        ChampTexte(
                                value = texte, onValueChange = { texte = it; copie = false }, textStyle = petit,
                                modifier = Modifier.weight(1f, fill = false).fillMaxWidth().heightIn(max = 320.dp)
                        )
                    } else {
                        TexteErreur(translate("admin.messages.ia.long"))
                        Text(
                                texte.take(TEXTE_MODIFIABLE_MAX / 4) + "…", style = petit,
                                modifier = Modifier.weight(1f, fill = false).heightIn(max = 280.dp)
                                        .verticalScroll(rememberScrollState())
                        )
                    }
                    if (copie) Text(
                            translate("admin.messages.ia.copie"), color = VetNutriColors.Primary,
                            style = MaterialTheme.typography.body2
                    )
                }
            },
            confirmButton = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                    BoutonTexte(translate("admin.messages.ia.enregistrer")) {
                        portee.launch {
                            try {
                                exporterTexte(texte, "vetnutri_messages_${aujourdhui()}.txt")
                            } catch (e: Exception) {
                                e.rethrowIfCancellation()
                                signalerEchecEnregistrement(e)
                            }
                        }
                    }
                    BoutonPrincipal(translate("general.copy"), enabled = texte.length <= TEXTE_COPIABLE_MAX) {
                        copier(texte)
                        copie = true
                    }
                }
            },
            dismissButton = { BoutonTexte(translate("general.close"), onClick = onFermer) }
    )
}
