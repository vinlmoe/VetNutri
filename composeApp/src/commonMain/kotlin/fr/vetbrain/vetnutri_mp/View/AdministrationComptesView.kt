package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import fr.vetbrain.vetnutri_mp.Administration.CompteAdmin
import fr.vetbrain.vetnutri_mp.Administration.EspaceCite
import fr.vetbrain.vetnutri_mp.Administration.FicheCompte
import fr.vetbrain.vetnutri_mp.Administration.StatutCompte
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonListe
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CarteMessage
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.RangeeDefilante
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.TitrePartie
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Compte.RoleEspace
import fr.vetbrain.vetnutri_mp.Compte.TypeOrganisation
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranAdministration

/** Action sur un compte qui demande une confirmation ; [cle] : suffixe de ses textes (`admin.comptes.…`). */
private enum class ActionCompte(val cle: String) {
    NOMMER("nommer"), RETIRER("retirer"), DESACTIVER("desactiver"), REINITIALISER_TOTP("reinitialiserTotp"),
    VALIDER_SANS_COURRIEL("validerSansCourriel")
}

/** Comptes du site : changements de type à décider, domaines validés, puis les comptes par statut. */
@Composable
internal fun OngletComptes(viewModel: AdministrationSiteViewModel, ecran: EcranAdministration, recherche: String) {
    var aRefuser by remember { mutableStateOf<CompteAdmin?>(null) }
    var aConfirmer by remember { mutableStateOf<Pair<CompteAdmin, ActionCompte>?>(null) }

    lignesTrouvees(ecran.demandesType, recherche) {
        listOf(
                it.displayName, it.email, it.profession, it.professionRequest?.profession,
                it.professionRequest?.school, it.school
        )
    }.forEach { CarteChangementDeType(it, viewModel, !ecran.chargement) }
    CarteDomainesValides(viewModel, ecran)
    FiltreStatut(StatutCompte.FILTRES, ecran.statutComptes, "admin.comptes.statut") {
        viewModel.choisirStatutComptes(it)
    }
    if (ecran.comptes.isEmpty() && !ecran.chargement) Text(translate("admin.comptes.aucun"), color = couleurDiscrete())
    val comptes = lignesTrouvees(ecran.comptes, recherche) {
        listOf(it.displayName, it.email, it.profession, it.ordinalNumber, it.school, it.id)
    }
    CompteRecherche(comptes.size, ecran.comptes.size)
    comptes.forEach { compte ->
        CarteTitree(compte.nomAffiche) {
            // Tous les comptes mêlés : le statut de chacun
            DetailsCompte(compte, avecStatut = ecran.statutComptes == StatutCompte.SANS_FILTRE)
            ActionsCompte(
                    compte, viewModel, ecran,
                    onRefuser = { aRefuser = compte }, onConfirmer = { aConfirmer = compte to it }
            )
        }
    }
    if (ecran.comptesASuivre) {
        BoutonContour(translate("admin.comptes.suite"), !ecran.chargement) { viewModel.comptesSuivants() }
    }

    aRefuser?.let { compte ->
        DialogueRefus(translate("admin.comptes.refus.titre", compte.email), { aRefuser = null }) {
            viewModel.refuser(compte, it)
        }
    }
    aConfirmer?.let { (compte, action) ->
        ConfirmDialog(
                title = translate("admin.comptes.${action.cle}"),
                message = translate("admin.comptes.confirmer.${action.cle}", compte.email),
                onConfirm = {
                    when (action) {
                        ActionCompte.NOMMER -> viewModel.changerRole(compte, true)
                        ActionCompte.RETIRER -> viewModel.changerRole(compte, false)
                        ActionCompte.DESACTIVER -> viewModel.desactiver(compte)
                        ActionCompte.REINITIALISER_TOTP -> viewModel.reinitialiserTotp(compte)
                        ActionCompte.VALIDER_SANS_COURRIEL -> viewModel.valider(compte, sansCourriel = true)
                    }
                    aConfirmer = null
                },
                onDismiss = { aConfirmer = null },
                confirmText = translate("admin.comptes.${action.cle}"),
                isDestructive = action != ActionCompte.NOMMER
        )
    }
}

/** Changement de type demandé par le titulaire du compte : accepter ou refuser. */
@Composable
private fun CarteChangementDeType(compte: CompteAdmin, viewModel: AdministrationSiteViewModel, libre: Boolean) {
    val demande = compte.professionRequest ?: return
    val ecole = (demande.school ?: compte.school)?.takeIf { it.isNotBlank() }
    CarteTitree(translate("admin.type.titre", compte.nomAffiche)) {
        Text(
                translate(
                        "admin.type.changement",
                        libelle("web.inscription.profession", compte.profession.orEmpty()),
                        libelle("web.inscription.profession", demande.profession)
                ),
                style = MaterialTheme.typography.body2
        )
        TexteDiscret(listOfNotNull(
                compte.email,
                ecole?.let { translate("profil.ecole.valeur", it) },
                demande.requestedAt?.let { translate("admin.organisations.deposee", dateHeureIsoLisible(it)) }
        ).joinToString(" · "))
        Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            BoutonPrincipal(translate("admin.type.accepter"), enabled = libre) {
                viewModel.deciderTypeCompte(compte, true)
            }
            BoutonContour(translate("admin.comptes.refuser"), libre, destructif = true) {
                viewModel.deciderTypeCompte(compte, false)
            }
        }
    }
}

/** Identité du compte, dates, origine et pré-tri de l'inscription. */
@Composable
private fun DetailsCompte(compte: CompteAdmin, avecStatut: Boolean) {
    val caption = MaterialTheme.typography.caption
    Text(
            listOfNotNull(
                    compte.email,
                    compte.profession?.takeIf { it.isNotBlank() }?.let { libelle("web.inscription.profession", it) },
                    compte.ordinalNumber?.takeIf { it.isNotBlank() },
                    compte.school?.takeIf { it.isNotBlank() }?.let { translate("profil.ecole.valeur", it) }
            ).joinToString(" · "),
            style = MaterialTheme.typography.body2
    )
    if (avecStatut) Text(libelle("admin.comptes.etat", compte.status), style = caption, fontWeight = FontWeight.Bold)
    TexteDiscret(listOfNotNull(
            translate("admin.comptes.administrateur").takeIf { compte.administrateur },
            translate("admin.comptes.totp").takeIf { compte.totpEnabled },
            translate("admin.comptes.invite").takeIf { compte.invitedOnly },
            translate("admin.comptes.inscrit", dateHeureIsoLisible(compte.createdAt)),
            translate("admin.comptes.derniereConnexion", dateOuJamais(compte.lastLoginAt))
    ).joinToString(" · "))
    // Origine du compte : invité par un cas, ou entré par un domaine validé
    if (compte.caseInvite) {
        Text(translate("admin.comptes.inviteParUnCas"), style = caption, color = VetNutriColors.Primary)
    }
    compte.autoDomain?.let { TexteDiscret(translate("admin.comptes.parDomaine", it)) }
    // Pré-tri de l'inscription : montré tant que le compte attend une décision.
    val attend = compte.status == StatutCompte.EN_ATTENTE || compte.status == StatutCompte.ADRESSE_A_CONFIRMER
    compte.screening?.takeIf { attend }?.let { preTri ->
        val signaux = preTri.flags.joinToString(" · ") { libelle("admin.pretri.signal", it) }
        Text(
                translate("admin.pretri.niveau.${preTri.level}") + if (signaux.isEmpty()) "" else " — $signaux",
                style = caption,
                color = when {
                    preTri.suspect -> VetNutriColors.Error
                    preTri.aVerifier -> MaterialTheme.colors.onSurface
                    else -> couleurDiscrete()
                }
        )
    }
}

/** Boutons d'un compte selon son statut ; les plus lourds passent par [onConfirmer]. */
@Composable
private fun ActionsCompte(
        compte: CompteAdmin,
        viewModel: AdministrationSiteViewModel,
        ecran: EcranAdministration,
        onRefuser: () -> Unit,
        onConfirmer: (ActionCompte) -> Unit
) = RangeeDefilante {
    val libre = !ecran.chargement
    val confirmation: @Composable (ActionCompte) -> Unit = { action ->
        BoutonContour(translate("admin.comptes.${action.cle}"), libre, action == ActionCompte.DESACTIVER) {
            onConfirmer(action)
        }
    }
    // Même version du serveur que l'état : la fiche existe
    if (ecran.serveur != null) {
        BoutonContour(translate("admin.fiche.ouvrir"), libre) { viewModel.ouvrirCompte(compte.id) }
    }
    when (compte.status) {
        StatutCompte.EN_ATTENTE -> {
            BoutonPrincipal(translate("admin.comptes.valider"), enabled = libre) { viewModel.valider(compte) }
            BoutonContour(translate("admin.comptes.refuser"), libre, destructif = true, onClick = onRefuser)
        }
        // Courriel de confirmation jamais reçu : validation à la demande, après confirmation.
        StatutCompte.ADRESSE_A_CONFIRMER -> confirmation(ActionCompte.VALIDER_SANS_COURRIEL)
        StatutCompte.DESACTIVE ->
            BoutonContour(translate("admin.comptes.reactiver"), libre) { viewModel.valider(compte) }
        StatutCompte.ACTIF -> {
            if (compte.invitedOnly) {
                BoutonContour(translate("admin.comptes.leverRestriction"), libre) { viewModel.valider(compte) }
            }
            if (compte.administrateur) confirmation(ActionCompte.RETIRER)
            else {
                confirmation(ActionCompte.NOMMER)
                if (compte.totpEnabled) confirmation(ActionCompte.REINITIALISER_TOTP)
            }
            confirmation(ActionCompte.DESACTIVER)
        }
    }
}

/**
 * Domaines d'adresse validés automatiquement (école, organisme) : une inscription confirmée d'un
 * de ces domaines est active sans attendre. Repliée par défaut ; masquée si le serveur ne l'a pas.
 */
@Composable
private fun CarteDomainesValides(viewModel: AdministrationSiteViewModel, ecran: EcranAdministration) {
    LaunchedEffect(viewModel) { if (ecran.domainesValides == null) viewModel.chargerDomainesValides() }
    val domaines = ecran.domainesValides ?: return
    var ouvert by remember { mutableStateOf(false) }
    var aRetirer by remember { mutableStateOf<String?>(null) }
    CarteTitree(translate("admin.domaines.titre", domaines.size.toString()), translate("admin.domaines.aide")) {
        BoutonTexte(translate(if (ouvert) "commun.masquer" else "admin.domaines.gerer")) { ouvert = !ouvert }
        if (!ouvert) return@CarteTitree
        if (domaines.isEmpty()) TexteDiscret(translate("admin.domaines.aucun"), MaterialTheme.typography.body2)
        domaines.forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.domain, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium)
                    val details = listOfNotNull(
                            d.workspace?.let { w ->
                                val ecole = w.type == TypeOrganisation.ENSEIGNEMENT
                                translate(
                                        if (ecole) "admin.domaines.vers.ecole" else "admin.domaines.vers",
                                        w.name, roleDuDomaine(d.memberRole, w.type)
                                )
                            },
                            d.note, d.createdAt?.let { translate("admin.domaines.depuis", dateHeureIsoLisible(it)) }
                    )
                    if (details.isNotEmpty()) TexteDiscret(details.joinToString(" · "))
                }
                BoutonTexte(translate("commun.retirer"), !ecran.chargement, destructif = true) {
                    aRetirer = d.domain
                }
            }
        }
        NouveauDomaine(viewModel, ecran)
    }
    aRetirer?.let { d ->
        ConfirmDialog(
                title = translate("commun.retirer"),
                message = translate("admin.domaines.retirer.confirmer", d),
                confirmText = translate("commun.retirer"),
                onConfirm = { viewModel.retirerDomaineValide(d); aRetirer = null },
                onDismiss = { aRetirer = null }
        )
    }
}

/** Rôle donné par un domaine validé ; null : aucun (dans une école, seuls les étudiants y entrent). */
private fun roleDuDomaine(role: String?, typeEspace: String): String =
        if (role == null) translate("admin.domaines.role.aucun") else roleLisible(role, typeEspace)

/** Domaine à valider, avec l'organisation où entrent ses comptes et leur rôle (facultatifs). */
@Composable
private fun NouveauDomaine(viewModel: AdministrationSiteViewModel, ecran: EcranAdministration) {
    var domaine by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var espaceId by remember { mutableStateOf<String?>(null) }
    var role by remember { mutableStateOf<String?>(RoleEspace.VETERINAIRE) }
    val espace = ecran.organisationsDomaines.firstOrNull { it.id == espaceId }
    val ecole = espace?.type == TypeOrganisation.ENSEIGNEMENT
    val ligne = Arrangement.spacedBy(AppSizes.paddingSmall)

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = ligne) {
        ChampLigne("admin.domaines.domaine", domaine, 253, Modifier.weight(1f)) { domaine = it }
        ChampLigne("admin.domaines.note", note, 200, Modifier.weight(1f)) { note = it }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = ligne) {
        val aucune = translate("admin.domaines.organisation.aucune")
        val nom = { organisation: EspaceCite? ->
            if (organisation == null) aucune
            else translate(
                    "admin.domaines.organisation.valeur", organisation.name,
                    translate("organisation.type.${organisation.type}")
            )
        }
        BoutonListe(nom(espace), listOf(null) + ecran.organisationsDomaines, nom, { choisie ->
            espaceId = choisie?.id
            if (choisie != null && choisie.type != TypeOrganisation.ENSEIGNEMENT && role == null) {
                role = RoleEspace.VETERINAIRE
            }
        })
        if (espace != null) {
            val roles = listOf(RoleEspace.VETERINAIRE, RoleEspace.ASSISTANT, RoleEspace.LECTURE, null)
                    .filter { it != null || ecole }
            BoutonListe(
                    translate("admin.domaines.role", roleDuDomaine(role, espace.type)), roles,
                    { roleDuDomaine(it, espace.type) }, { role = it }
            )
        }
    }
    if (espace != null) {
        TexteDiscret(
                translate(if (ecole) "admin.domaines.organisation.aide.ecole" else "admin.domaines.organisation.aide")
        )
    }
    BoutonPrincipal(translate("admin.domaines.ajouter"), enabled = domaine.isNotBlank() && !ecran.chargement) {
        viewModel.ajouterDomaineValide(domaine, note, espaceId, role.takeIf { espaceId != null })
        // Formulaire remis à zéro : le domaine suivant ne reprend pas l'organisation du précédent
        domaine = ""; note = ""; espaceId = null; role = RoleEspace.VETERINAIRE
    }
}

/** Organisations, écoles, sessions ouvertes et historique d'un compte, pour répondre à son titulaire. */
@Composable
internal fun DialogueFicheCompte(
        fiche: FicheCompte, viewModel: AdministrationSiteViewModel, ecran: EcranAdministration
) {
    val compte = fiche.account
    val body2 = MaterialTheme.typography.body2
    var fermeture by remember(compte.id) { mutableStateOf(false) }
    DialogueAdaptatif(
            titre = compte.nomAffiche,
            onDismiss = viewModel::fermerFicheCompte,
            boutons = { BoutonTexte(translate("general.close"), onClick = viewModel::fermerFicheCompte) }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            CarteMessage(ecran.message, ecran.erreur, viewModel::effacerMessage)
            Text("${compte.email} · ${libelle("admin.comptes.etat", compte.status)}", style = body2)

            TitrePartie("admin.fiche.organisations")
            if (fiche.workspaces.isEmpty() && fiche.schools.isEmpty()) Vide("admin.fiche.aucuneOrganisation")
            fiche.workspaces.forEach {
                val role = roleLisible(it.role.orEmpty(), it.type)
                Text("${it.name} · ${libelle("organisation.type", it.type)} · $role", style = body2)
            }
            fiche.schools.forEach {
                Text("${it.name} · ${roleLisible(RoleEspace.ETUDIANT, TypeOrganisation.ENSEIGNEMENT)}", style = body2)
            }

            TitrePartie("admin.fiche.sessions")
            if (fiche.sessions.isEmpty()) Vide("admin.fiche.aucuneSession")
            fiche.sessions.forEach {
                val origine = if (it.persistent) "admin.fiche.session.application" else "admin.fiche.session.navigateur"
                Text(
                        listOf(
                                translate(origine),
                                translate("admin.fiche.session.ouverte", dateHeureIsoLisible(it.createdAt)),
                                translate("admin.fiche.session.vue", dateHeureIsoLisible(it.lastSeenAt))
                        ).joinToString(" · "),
                        style = body2
                )
            }
            if (fiche.sessions.isNotEmpty()) {
                BoutonContour(translate("admin.fiche.fermerSessions"), !ecran.chargement, destructif = true) {
                    fermeture = true
                }
            }

            TitrePartie("admin.fiche.historique")
            if (fiche.log.isEmpty()) Vide("admin.journal.aucun")
            fiche.log.forEach { LigneJournal(it) }
        }
    }
    if (fermeture) {
        Confirmation(
                "admin.fiche.fermerSessions", translate("admin.fiche.fermerSessions.confirmer", compte.email),
                { fermeture = false }
        ) { viewModel.fermerSessions(compte) }
    }
}

@Composable
private fun Vide(cle: String) = TexteDiscret(translate(cle), MaterialTheme.typography.body2)
