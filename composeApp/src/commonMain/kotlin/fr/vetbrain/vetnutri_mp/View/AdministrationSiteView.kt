package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Tab
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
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
import fr.vetbrain.vetnutri_mp.Administration.AlerteServeur
import fr.vetbrain.vetnutri_mp.Administration.FilePilotage
import fr.vetbrain.vetnutri_mp.Administration.InvitationAdmin
import fr.vetbrain.vetnutri_mp.Administration.StatutCompte
import fr.vetbrain.vetnutri_mp.Administration.StatutProposition
import fr.vetbrain.vetnutri_mp.Components.AdaptiveTabRow
import fr.vetbrain.vetnutri_mp.Components.AttenteBarre
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CarteMessage
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Compte.EtatMessage
import fr.vetbrain.vetnutri_mp.Compte.StatutDemande
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.View.SettingsSections.libelleRole
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranAdministration

/** Onglets de l'administration, dans l'ordre affiché ; libellé `admin.onglet.<cle>`. */
private enum class OngletAdmin(val cle: String) {
    PILOTAGE("pilotage"), COMPTES("comptes"), ORGANISATIONS("organisations"), CATALOGUE("catalogue"),
    MESSAGES("messages"), RECHERCHE("recherche"), JOURNAL("journal"), CLES("cles"), SERVEUR("serveur")
}

/**
 * « Administration du site », réservée aux administrateurs dont la session est validée par la double
 * authentification ; sinon l'écran explique ce qui manque. Onglets : Pilotage ([OngletPilotage]),
 * Comptes ([OngletComptes]), Organisations, Base partagée ([OngletCatalogue]), Messages
 * ([OngletMessages]), Recherche ([ProgrammesAdmin], [OngletRecherche]), Journal, Clés d'invitation et Serveur ([OngletServeur]).
 */
@Composable
fun AdministrationSiteView(viewModel: AdministrationSiteViewModel, onNavigateBack: () -> Unit) {
    val ecran by viewModel.ecran.collectAsState()
    var onglet by remember { mutableStateOf(OngletAdmin.PILOTAGE) }
    LaunchedEffect(viewModel) { viewModel.charger() }
    LaunchedEffect(onglet) {
        when (onglet) {
            // Retour au pilotage : les décisions prises dans les autres onglets ont changé les files.
            OngletAdmin.PILOTAGE -> if (ecran.statistiques != null) viewModel.chargerStatistiques()
            OngletAdmin.CATALOGUE ->
                if (ecran.fichesPartagees == null) viewModel.chercherFiches(ecran.tableFiches, ecran.texteFiches)
            OngletAdmin.MESSAGES -> if (ecran.messages == null) viewModel.chargerMessages()
            OngletAdmin.RECHERCHE -> viewModel.chargerRecherche()
            OngletAdmin.JOURNAL -> if (ecran.journal.isEmpty()) viewModel.chargerJournal()
            OngletAdmin.CLES -> if (ecran.invitations.isEmpty()) viewModel.chargerInvitations()
            OngletAdmin.ORGANISATIONS -> if (ecran.organisations == null) viewModel.chargerOrganisations()
            // Ouvert depuis le pilotage, l'état du serveur est déjà lu, mais pas les annonces.
            OngletAdmin.SERVEUR -> if (ecran.annonces == null) viewModel.chargerServeur()
            OngletAdmin.COMPTES -> Unit
        }
    }
    // Onglet Organisations : les demandes de création, ou les organisations existantes
    var demandesAffichees by remember { mutableStateOf(false) }
    // Recherche de l'onglet affiché (texte gardé d'un onglet à l'autre).
    var recherche by remember { mutableStateOf("") }

    // Proposition ouverte : sa revue occupe tout l'écran, le retour ramène à la liste.
    ecran.comparaison?.let {
        RevuePropositionView(it, ecran, viewModel)
        return
    }
    ecran.ficheOuverte?.let {
        FichePartageeView(it, ecran, viewModel)
        return
    }

    Column(Modifier.fillMaxSize()) {
        TopBarSimple(title = translate("admin.titre"), onNavigateBack = onNavigateBack) {
            AttenteBarre(ecran.chargement)
            IconButton(onClick = {
                viewModel.charger()
                when (onglet) {
                    OngletAdmin.MESSAGES -> viewModel.chargerMessages()
                    OngletAdmin.RECHERCHE -> viewModel.chargerRecherche()
                    OngletAdmin.JOURNAL -> viewModel.chargerJournal()
                    OngletAdmin.CLES -> viewModel.chargerInvitations()
                    OngletAdmin.ORGANISATIONS -> viewModel.chargerOrganisations()
                    else -> Unit
                }
            }) {
                Icon(
                        Icons.Default.Refresh, contentDescription = translate("commun.actualiser"),
                        tint = VetNutriColors.Primary
                )
            }
        }
        if (ecran.disponible == false || ecran.accesRefuse) {
            Text(
                    translate(if (ecran.accesRefuse) "admin.accesRefuse" else "admin.indisponible"),
                    modifier = Modifier.padding(AppSizes.paddingMedium), color = couleurDiscrete()
            )
            return@Column
        }
        // « Organisations » tient sur une ligne ; plus étroit, les onglets défilent
        AdaptiveTabRow(onglet.ordinal, OngletAdmin.entries.size, minTabWidth = 140.dp) {
            OngletAdmin.entries.forEach { o ->
                Tab(
                        selected = onglet == o, onClick = { onglet = o },
                        text = { Text(translate("admin.onglet.${o.cle}")) }
                )
            }
        }
        Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSizes.paddingMedium),
                verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CarteMessage(ecran.message, ecran.erreur, viewModel::effacerMessage)
            if (onglet != OngletAdmin.PILOTAGE && onglet != OngletAdmin.SERVEUR) {
                ChampRechercheAdmin(recherche) { recherche = it }
            }
            when (onglet) {
                OngletAdmin.PILOTAGE -> {
                    CarteAlertes(ecran.serveur?.alerts.orEmpty()) { alerte ->
                        if (alerte.code == AlerteServeur.ORGANISATIONS_SANS_RESPONSABLE) {
                            demandesAffichees = false
                            onglet = OngletAdmin.ORGANISATIONS
                        } else onglet = OngletAdmin.SERVEUR
                    }
                    OngletPilotage(viewModel, ecran) { file ->
                        if (file == FilePilotage.ORGANISATIONS) demandesAffichees = true
                        onglet = ouvrirFile(file, ecran, viewModel)
                    }
                }
                OngletAdmin.COMPTES -> OngletComptes(viewModel, ecran, recherche)
                OngletAdmin.ORGANISATIONS -> {
                    // Serveur antérieur, sans la liste des organisations : les demandes seulement
                    if (ecran.organisations != null) {
                        SectionsOrganisations(demandesAffichees, demandesEnAttente(ecran)) { demandesAffichees = it }
                    }
                    if (demandesAffichees || ecran.organisations == null) {
                        DemandesOrganisations(viewModel, ecran, recherche)
                    } else OrganisationsExistantes(viewModel, ecran, recherche)
                }
                OngletAdmin.CATALOGUE -> OngletCatalogue(viewModel, ecran, recherche)
                OngletAdmin.MESSAGES -> OngletMessages(viewModel, ecran, recherche)
                OngletAdmin.RECHERCHE -> {
                    ProgrammesAdmin(recherche)
                    OngletRecherche(viewModel, ecran, recherche)
                }
                OngletAdmin.JOURNAL -> OngletJournal(viewModel, ecran, recherche)
                OngletAdmin.CLES -> OngletCles(viewModel, ecran, recherche)
                OngletAdmin.SERVEUR -> OngletServeur(viewModel, ecran)
            }
        }
    }
    ecran.ficheCompte?.let { DialogueFicheCompte(it, viewModel, ecran) }
}

/** Onglet où se traite une [file] du pilotage, réglé sur l'état qui attend. */
private fun ouvrirFile(
        file: FilePilotage, ecran: EcranAdministration, viewModel: AdministrationSiteViewModel
): OngletAdmin = when (file) {
    FilePilotage.INSCRIPTIONS -> {
        if (ecran.statutComptes != StatutCompte.EN_ATTENTE) viewModel.choisirStatutComptes(StatutCompte.EN_ATTENTE)
        OngletAdmin.COMPTES
    }
    FilePilotage.TYPES_DE_COMPTE -> OngletAdmin.COMPTES
    FilePilotage.ORGANISATIONS -> {
        if (ecran.statutDemandes != StatutDemande.EN_ATTENTE) viewModel.choisirStatutDemandes(StatutDemande.EN_ATTENTE)
        OngletAdmin.ORGANISATIONS
    }
    FilePilotage.PROPOSITIONS, FilePilotage.COMPLEMENTS -> {
        val statut = if (file == FilePilotage.PROPOSITIONS) StatutProposition.EN_ATTENTE
        else StatutProposition.COMPLEMENT_DEMANDE
        if (ecran.statutPropositions != statut) viewModel.choisirStatutPropositions(statut)
        OngletAdmin.CATALOGUE
    }
    FilePilotage.PUBLICATION -> OngletAdmin.CATALOGUE
    FilePilotage.MESSAGES -> {
        if (ecran.etatMessages != EtatMessage.NOUVEAU) viewModel.choisirEtatMessages(EtatMessage.NOUVEAU)
        OngletAdmin.MESSAGES
    }
}

/** Demandes à décider : la liste affichée si c'est la leur (à jour après une décision), sinon le relevé. */
private fun demandesEnAttente(ecran: EcranAdministration): Int =
        if (ecran.statutDemandes == StatutDemande.EN_ATTENTE) ecran.demandes.size
        else ecran.statistiques?.pending?.workspaceRequests?.count ?: 0

/** Organisations existantes ou demandes de création ([enAttente] : demandes à décider). */
@Composable
private fun SectionsOrganisations(demandes: Boolean, enAttente: Int, onChoisir: (Boolean) -> Unit) =
        ChoixEnBoutons(listOf(false, true), demandes, { section ->
            if (section) translate("admin.organisations.section.demandes", enAttente.toString())
            else translate("admin.organisations.section.existantes")
        }, onChoisir)

/** Actions des administrateurs et du système, de la plus récente à la plus ancienne. */
@Composable
private fun OngletJournal(viewModel: AdministrationSiteViewModel, ecran: EcranAdministration, recherche: String) {
    CarteTitree(translate("admin.onglet.journal"), translate("admin.journal.aide")) {
        if (ecran.journal.isEmpty() && !ecran.chargement) {
            TexteDiscret(translate("admin.journal.aucun"), MaterialTheme.typography.body2)
        }
        val entrees = lignesTrouvees(ecran.journal, recherche) {
            listOf(
                    it.action, libelle("admin.journal.action", it.action), it.adminId, it.targetType, it.targetId,
                    it.adminName, it.targetName, it.workspaceName,
                    it.details?.toString(), dateHeureIsoLisible(it.createdAt)
            )
        }
        CompteRecherche(entrees.size, ecran.journal.size)
        entrees.forEach { LigneJournal(it) }
        if (ecran.journalASuivre) {
            BoutonContour(translate("admin.journal.suite"), !ecran.chargement) { viewModel.journalSuivant() }
        }
    }
}

/** Clés d'invitation de toutes les organisations, à révoquer en cas d'abus. */
@Composable
private fun OngletCles(viewModel: AdministrationSiteViewModel, ecran: EcranAdministration, recherche: String) {
    var aRevoquer by remember { mutableStateOf<InvitationAdmin?>(null) }
    CarteTitree(translate("admin.onglet.cles"), translate("admin.cles.aide")) {
        if (ecran.invitations.isEmpty() && !ecran.chargement) {
            TexteDiscret(translate("admin.cles.aucune"), MaterialTheme.typography.body2)
        }
        val cles = lignesTrouvees(ecran.invitations, recherche) {
            listOf(it.workspace?.name, it.workspace?.type, it.workspaceId, it.role, libelleRole(it.role), it.id)
        }
        CompteRecherche(cles.size, ecran.invitations.size)
        cles.forEach { cle ->
            // Serveur antérieur : la révocation reste au responsable de l'espace
            LigneCle(cle, revocable = cle.valid && ecran.serveur != null, libre = !ecran.chargement) { aRevoquer = cle }
        }
    }
    aRevoquer?.let { cle ->
        Confirmation("membres.cle.revoquer", translate("membres.cle.revoquer.confirmer"), { aRevoquer = null }) {
            viewModel.revoquerInvitation(cle)
        }
    }
}

@Composable
private fun LigneCle(cle: InvitationAdmin, revocable: Boolean, libre: Boolean, onRevoquer: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                    "${cle.workspace?.name?.takeIf { it.isNotBlank() } ?: cle.workspaceId} · ${libelleRole(cle.role)}",
                    style = MaterialTheme.typography.body2
            )
            Text(
                    listOfNotNull(
                            translate(if (cle.valid) "admin.cles.valide" else "admin.cles.invalide"),
                            translate("admin.cles.utilisations", cle.uses.toString(), cle.maxUses.toString()),
                            translate("admin.cles.expire", dateHeureIsoLisible(cle.expiresAt)),
                            cle.revokedAt?.let { translate("admin.cles.revoquee", dateHeureIsoLisible(it)) }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.caption,
                    color = if (cle.valid) couleurDiscrete() else VetNutriColors.Error
            )
        }
        if (revocable) BoutonTexte(translate("membres.cle.revoquer"), libre, destructif = true, onClick = onRevoquer)
    }
}
