package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import fr.vetbrain.vetnutri_mp.Administration.DetailOrganisation
import fr.vetbrain.vetnutri_mp.Administration.MembreAdmin
import fr.vetbrain.vetnutri_mp.Administration.OrganisationAdmin
import fr.vetbrain.vetnutri_mp.Administration.StatutCompte
import fr.vetbrain.vetnutri_mp.Components.AttenteLigne
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonListe
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CarteMessage
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.TexteErreur
import fr.vetbrain.vetnutri_mp.Components.TitrePartie
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Compte.DemandeOrganisation
import fr.vetbrain.vetnutri_mp.Compte.RoleEspace
import fr.vetbrain.vetnutri_mp.Compte.StatutDemande
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.View.SettingsSections.libelleRole
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranAdministration

/** Demandes de création d'une clinique ou d'un établissement d'enseignement : accepter ou refuser. */
@Composable
internal fun DemandesOrganisations(
        viewModel: AdministrationSiteViewModel, ecran: EcranAdministration, recherche: String
) {
    var aRefuser by remember { mutableStateOf<DemandeOrganisation?>(null) }
    var aAccepter by remember { mutableStateOf<DemandeOrganisation?>(null) }

    TexteDiscret(translate("admin.organisations.aide"))
    FiltreStatut(StatutDemande.FILTRES, ecran.statutDemandes, "organisation.statut") {
        viewModel.choisirStatutDemandes(it)
    }
    if (ecran.demandes.isEmpty() && !ecran.chargement) {
        Text(translate("admin.organisations.aucune"), color = couleurDiscrete())
    }
    val demandes = lignesTrouvees(ecran.demandes, recherche) {
        listOf(
                it.name, it.message, libelle("organisation.type", it.type),
                it.requester?.displayName, it.requester?.email, it.requester?.profession, it.id
        )
    }
    CompteRecherche(demandes.size, ecran.demandes.size)
    demandes.forEach { demande ->
        CarteDemande(demande, !ecran.chargement, { aAccepter = demande }, { aRefuser = demande })
    }

    aAccepter?.let { demande ->
        ConfirmDialog(
                title = translate("admin.organisations.accepter"),
                message = translate(
                        "admin.organisations.confirmer", demande.name, libelle("organisation.type", demande.type),
                        demande.requester?.email ?: demande.userId
                ),
                onConfirm = {
                    viewModel.accepterOrganisation(demande)
                    aAccepter = null
                },
                onDismiss = { aAccepter = null },
                confirmText = translate("admin.organisations.accepter")
        )
    }
    aRefuser?.let { demande ->
        DialogueRefus(translate("admin.organisations.refus.titre", demande.name), { aRefuser = null }) {
            viewModel.refuserOrganisation(demande, it)
        }
    }
}

@Composable
private fun CarteDemande(demande: DemandeOrganisation, libre: Boolean, onAccepter: () -> Unit, onRefuser: () -> Unit) {
    CarteTitree("${demande.name} · ${libelle("organisation.type", demande.type)}") {
        val demandeur = demande.requester
        Text(
                listOf(demandeur?.displayName, demandeur?.email, demandeur?.profession)
                        .filterNot { it.isNullOrBlank() }.joinToString(" · ").ifEmpty { demande.userId },
                style = MaterialTheme.typography.body2
        )
        demande.message?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.body2) }
        TexteDiscret(listOfNotNull(
                translate("admin.organisations.deposee", dateHeureIsoLisible(demande.createdAt)),
                demande.decidedAt?.let { translate("admin.organisations.decidee", dateHeureIsoLisible(it)) },
                demande.reason?.takeIf { it.isNotBlank() }?.let { translate("organisation.motif", it) }
        ).joinToString(" · "))
        if (demande.enAttente) {
            Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                BoutonPrincipal(translate("admin.organisations.accepter"), enabled = libre, onClick = onAccepter)
                BoutonContour(translate("admin.comptes.refuser"), libre, destructif = true, onClick = onRefuser)
            }
        }
    }
}

/** Cabinets et écoles existants ; ceux que plus aucun compte actif ne gère en tête. */
@Composable
internal fun OrganisationsExistantes(
        viewModel: AdministrationSiteViewModel, ecran: EcranAdministration, recherche: String
) {
    val toutes = ecran.organisations ?: return
    TexteDiscret(translate("admin.organisations.existantes.aide"))
    if (toutes.isEmpty()) Text(translate("admin.organisations.existantes.aucune"), color = couleurDiscrete())
    val triees = remember(toutes) { toutes.sortedByDescending { it.sansResponsable } }
    val trouvees = lignesTrouvees(triees, recherche) { listOf(it.name, libelle("organisation.type", it.type), it.id) }
    CompteRecherche(trouvees.size, toutes.size)
    trouvees.forEach { CarteOrganisation(it, !ecran.chargement) { viewModel.ouvrirOrganisation(it) } }
    ecran.organisation?.let { DialogueOrganisation(it, viewModel, ecran) }
}

@Composable
private fun CarteOrganisation(organisation: OrganisationAdmin, libre: Boolean, onOuvrir: () -> Unit) {
    CarteTitree("${organisation.name} · ${libelle("organisation.type", organisation.type)}") {
        if (organisation.sansResponsable) TexteErreur(translate("admin.organisations.sansResponsable"))
        organisation.closingAt?.let { TexteErreur(translate("membres.fermeture.avis", dateHeureIsoLisible(it))) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            fun nombre(cle: String, n: Int) = n.takeIf { it > 0 }?.let { translate(cle, it.toString()) }
            TexteDiscret(
                    listOfNotNull(
                            translate("admin.organisations.nombreMembres", organisation.members.toString()),
                            nombre("admin.organisations.nombreEtudiants", organisation.students),
                            nombre("admin.organisations.nombreCles", organisation.activeKeys),
                            translate("admin.organisations.creee", dateHeureIsoLisible(organisation.createdAt)),
                            translate("admin.comptes.derniereConnexion", dateOuJamais(organisation.lastLoginAt))
                    ).joinToString(" · "),
                    modifier = Modifier.weight(1f)
            )
            BoutonContour(translate("admin.organisations.membres"), libre, onClick = onOuvrir)
        }
    }
}

/** Intervention de l'administrateur dans une organisation, à confirmer. */
private sealed class Intervention {
    data class Ajout(val courriel: String, val role: String) : Intervention()
    data class Role(val membre: MembreAdmin, val role: String) : Intervention()
    data class Retrait(val membre: MembreAdmin) : Intervention()
}

/** Membres d'une organisation : ajouter un compte par son adresse, changer un rôle, retirer. */
@Composable
private fun DialogueOrganisation(
        detail: DetailOrganisation, viewModel: AdministrationSiteViewModel, ecran: EcranAdministration
) {
    val organisation = detail.workspace
    var courriel by remember(organisation.id) { mutableStateOf("") }
    var role by remember(organisation.id) {
        mutableStateOf(if (organisation.sansResponsable) RoleEspace.RESPONSABLE else RoleEspace.VETERINAIRE)
    }
    var aConfirmer by remember { mutableStateOf<Intervention?>(null) }
    DialogueAdaptatif(
            titre = organisation.name,
            onDismiss = viewModel::fermerOrganisation,
            boutons = { BoutonTexte(translate("general.close"), onClick = viewModel::fermerOrganisation) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            AttenteLigne(ecran.chargement)
            CarteMessage(ecran.message, ecran.erreur, viewModel::effacerMessage)
            TexteDiscret(translate("admin.organisations.intervention.aide"))
            if (organisation.sansResponsable) TexteErreur(translate("admin.organisations.sansResponsable"))
            detail.members.forEach { membre ->
                LigneMembreAdmin(
                        membre, organisation.type, !ecran.chargement,
                        onRole = { aConfirmer = Intervention.Role(membre, it) },
                        onRetirer = { aConfirmer = Intervention.Retrait(membre) }
                )
                Divider()
            }
            TitrePartie("admin.organisations.membre.ajouter.titre")
            ChampLigne("admin.organisations.membre.courriel", courriel, 254) { courriel = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                val libelleRole = translate("admin.domaines.role", roleLisible(role, organisation.type))
                ChoixRole(role, organisation.type, libelleRole, true) { role = it }
                BoutonPrincipal(
                        translate("general.add"),
                        enabled = !ecran.chargement && courriel.contains('@')
                ) { aConfirmer = Intervention.Ajout(courriel.trim(), role) }
            }
        }
    }
    aConfirmer?.let { intervention ->
        val (titre, message) = when (intervention) {
            is Intervention.Ajout -> "general.add" to translate(
                    "admin.organisations.membre.ajouter.confirmer",
                    intervention.courriel, organisation.name, roleLisible(intervention.role, organisation.type)
            )
            is Intervention.Role -> "membres.role" to translate(
                    "admin.organisations.membre.role.confirmer",
                    intervention.membre.displayName, roleLisible(intervention.role, organisation.type),
                    organisation.name
            )
            is Intervention.Retrait -> "commun.retirer" to
                    translate("membres.retirer.confirmer", intervention.membre.displayName, organisation.name)
        }
        ConfirmDialog(
                title = translate(titre), message = message,
                onConfirm = {
                    when (intervention) {
                        is Intervention.Ajout -> {
                            viewModel.ajouterMembre(intervention.courriel, intervention.role)
                            courriel = ""
                        }
                        is Intervention.Role -> viewModel.changerRoleMembre(intervention.membre, intervention.role)
                        is Intervention.Retrait -> viewModel.retirerMembre(intervention.membre)
                    }
                    aConfirmer = null
                },
                onDismiss = { aConfirmer = null },
                isDestructive = intervention is Intervention.Retrait
        )
    }
}

/** Bouton [libelle] qui déroule les rôles d'un espace ; [onRole] n'est appelé que si le rôle change. */
@Composable
private fun ChoixRole(courant: String, typeEspace: String, libelle: String, libre: Boolean, onRole: (String) -> Unit) =
        BoutonListe(
                libelle, RoleEspace.MEMBRES, { roleLisible(it, typeEspace) }, { if (it != courant) onRole(it) },
                enabled = libre, courante = courant
        )

@Composable
private fun LigneMembreAdmin(
        membre: MembreAdmin, typeEspace: String, libre: Boolean, onRole: (String) -> Unit, onRetirer: () -> Unit
) {
    Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Column(Modifier.weight(1f)) {
            Text(membre.displayName, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Bold)
            TexteDiscret(listOfNotNull(
                    membre.email, roleLisible(membre.role, typeEspace),
                    translate("admin.comptes.derniereConnexion", dateOuJamais(membre.lastLoginAt))
            ).joinToString(" · "))
            if (membre.status != StatutCompte.ACTIF) {
                Text(
                        libelle("admin.comptes.etat", membre.status),
                        style = MaterialTheme.typography.caption, color = VetNutriColors.Error
                )
            }
        }
        ChoixRole(membre.role, typeEspace, translate("membres.role"), libre, onRole)
        BoutonTexte(translate("commun.retirer"), libre, destructif = true, onClick = onRetirer)
    }
}
