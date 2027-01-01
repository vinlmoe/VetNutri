package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.AttenteLigne
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.ChampMotDePasse
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ChoixUnique
import fr.vetbrain.vetnutri_mp.Components.CodeQrView
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.MessagesEcran
import fr.vetbrain.vetnutri_mp.Components.TexteErreur
import fr.vetbrain.vetnutri_mp.Components.TitrePartie
import fr.vetbrain.vetnutri_mp.Components.rememberOuvrirAdresse
import fr.vetbrain.vetnutri_mp.Compte.EspaceResume
import fr.vetbrain.vetnutri_mp.Compte.EtatSecurite
import fr.vetbrain.vetnutri_mp.Compte.ImpactSuppression
import fr.vetbrain.vetnutri_mp.Compte.PagesLegales
import fr.vetbrain.vetnutri_mp.Compte.ProfilCompte
import fr.vetbrain.vetnutri_mp.Compte.StatutDemande
import fr.vetbrain.vetnutri_mp.Compte.TypeCompte
import fr.vetbrain.vetnutri_mp.Compte.TypeOrganisation
import fr.vetbrain.vetnutri_mp.LocalModeEnLigne
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.ViewModel.EcranMonCompte
import fr.vetbrain.vetnutri_mp.ViewModel.MonCompteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import fr.vetbrain.vetnutri_mp.exportJsonToFile

/**
 * Ouvre l'écran « Administration du site » ; fourni par la navigation autour de Paramètres, null
 * ailleurs (le bouton n'est alors pas montré).
 */
val LocalOuvrirAdministrationSite = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Liens vers les conditions générales d'utilisation et la politique de confidentialité publiées
 * par le site [site] (adresse du serveur ; à défaut, [PagesLegales.SITE_PAR_DEFAUT]), dans la
 * langue de l'interface (anglais pour une autre langue que le français). [avecLiensDuSite] : aussi
 * le guide d'utilisation (PDF et wiki), le téléchargement des applications et les cours de VetBrain (version web).
 */
@Composable
fun LiensLegaux(
        site: String?,
        modifier: Modifier = Modifier,
        avecIntro: Boolean = false,
        avecLiensDuSite: Boolean = LocalModeEnLigne.current
) {
    val langue = LocalizationManager.currentLocale
    val ouvrir = rememberOuvrirAdresse()
    Column(modifier) {
        if (avecIntro) Text(translate("legal.serviceEnLigne"), style = MaterialTheme.typography.caption)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            if (avecLiensDuSite) {
                BoutonTexte(translate("legal.guide")) { ouvrir(PagesLegales.guide(site, langue)) }
                BoutonTexte(translate("legal.guideEnLigne")) { ouvrir(PagesLegales.GUIDE_EN_LIGNE) }
                BoutonTexte(translate("legal.telecharger")) { ouvrir(PagesLegales.telechargement(site)) }
                BoutonTexte(translate("legal.cours")) { ouvrir(PagesLegales.COURS_VETBRAIN) }
            }
            BoutonTexte(translate("legal.cgu")) { ouvrir(PagesLegales.conditions(site, langue)) }
            BoutonTexte(translate("legal.confidentialite")) { ouvrir(PagesLegales.confidentialite(site, langue)) }
        }
    }
}

/** Ouvre la page du site [site] où demander un lien pour choisir un nouveau mot de passe. */
@Composable
fun LienMotDePasseOublie(site: String?) {
    val ouvrir = rememberOuvrirAdresse()
    BoutonTexte(translate("compte.motDePasseOublie")) { ouvrir(PagesLegales.motDePasseOublie(site)) }
}

/**
 * Paramètres > « Mon compte » : conditions d'utilisation acceptées (et acceptation d'une nouvelle
 * version), export de toutes les données du compte, suppression du compte. Même section pour la
 * version web et les applications installées associées à un compte ; sans compte, la fonction
 * est expliquée. [onCompteSupprime] : fin de session de la page (web) ou dissociation de
 * l'appareil (application), appelé une fois le compte supprimé ; la section reste alors affichée,
 * avec [messageApresSuppression].
 */
@Composable
fun SectionMonCompte(
        synchronisation: SynchronisationService?,
        site: String?,
        onCompteSupprime: suspend () -> Unit,
        modifier: Modifier = Modifier,
        messageApresSuppression: String? = null
) {
    // Gardé ici : le ViewModel de la section est recréé quand la session se ferme.
    var supprime by remember { mutableStateOf(false) }
    Card(modifier = modifier.fillMaxWidth(), elevation = AppSizes.cardElevationNormal) {
        Column(
                modifier = Modifier.padding(AppSizes.paddingMedium),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            Text(translate("compte.titre"), style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Bold)
            if (supprime && messageApresSuppression != null) {
                Text(messageApresSuppression, color = VetNutriColors.Primary, style = MaterialTheme.typography.body2)
            }
            if (synchronisation == null) {
                Text(translate("compte.sansCompte"), style = MaterialTheme.typography.caption)
                LiensLegaux(site)
            } else {
                ContenuMonCompte(synchronisation, site) {
                    supprime = true
                    onCompteSupprime()
                }
            }
        }
    }
}

/** Parties de la section pour un compte connecté : conditions, profil, organisations, sécurité, données. */
@Composable
private fun ContenuMonCompte(
        synchronisation: SynchronisationService, site: String?, onCompteSupprime: suspend () -> Unit
) {
    val etatSync by synchronisation.etat.collectAsState()
    val viewModel = rememberViewModel(synchronisation, etatSync.sessionOuverte, etatSync.compte?.id) {
        MonCompteViewModel({ synchronisation.compte() }, ::exportJsonToFile)
    }
    val ecran by viewModel.ecran.collectAsState()
    LaunchedEffect(viewModel) { viewModel.charger() }
    LaunchedEffect(ecran.supprime) {
        if (ecran.supprime) onCompteSupprime()
    }

    AttenteLigne(ecran.chargement)
    MessagesEcran(ecran.message, ecran.erreur)
    if (ecran.disponible == false) {
        Text(translate("compte.sansCompte"), style = MaterialTheme.typography.caption)
        LiensLegaux(site)
        return
    }
    if (ecran.supprime) return
    Text(translate("compte.intro"), style = MaterialTheme.typography.body2)

    TitrePartie("compte.conditions.titre")
    ConditionsAcceptees(ecran, viewModel)
    LiensLegaux(site)

    ecran.profil?.let { profil ->
        DonneesPersonnelles(profil, ecran, viewModel)
        if (ecran.formulaireAdresse) DialogueAdresse(profil.email, ecran, viewModel)
        if (ecran.formulaireProfil) DialogueProfil(profil, ecran, viewModel)
    }

    DemandesOrganisation(ecran, viewModel)
    if (ecran.formulaireOrganisation) DialogueDemandeOrganisation(ecran, viewModel)

    var ecriture by remember { mutableStateOf(false) }
    TitrePartie("message.titre")
    Text(translate("message.compte.aide"), style = MaterialTheme.typography.body2)
    BoutonContour(translate("message.ecrire")) { ecriture = true }
    if (ecriture) DialogueMessagesSite(synchronisation) { ecriture = false }

    SectionMembresEspaces(synchronisation)

    ecran.securite?.let { SecuriteDuCompte(it, ecran, viewModel) }
    if (ecran.activationTotp) DialogueActivationTotp(ecran, viewModel)

    Text(translate("compte.export.aide"), style = MaterialTheme.typography.caption)
    Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        BoutonContour(translate("compte.exporter"), !ecran.chargement) { viewModel.exporter() }
        BoutonContour(translate("compte.supprimer"), !ecran.chargement, destructif = true) {
            viewModel.demanderSuppression()
        }
    }
    ecran.impact?.let { DialogueSuppression(it, ecran, viewModel) }
}

/** Version acceptée des conditions d'utilisation, ou acceptation de la nouvelle version. */
@Composable
private fun ConditionsAcceptees(ecran: EcranMonCompte, viewModel: MonCompteViewModel) {
    val conditions = ecran.conditions ?: return
    if (conditions.upToDate) {
        val date = conditions.acceptedAt?.let { " " + dateHeureIsoLisible(it) }.orEmpty()
        Text(
                translate("compte.conditions.acceptees", conditions.acceptedVersion.orEmpty()) + date,
                style = MaterialTheme.typography.body2
        )
    } else if (!ecran.texteAJour) {
        TexteErreur(translate("compte.conditions.texteAncien", conditions.currentVersion, ecran.versionTexte))
    } else {
        Text(
                translate("compte.conditions.aAccepter", ecran.versionTexte),
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.body2
        )
        LigneACocher(
                translate("compte.conditions.case", ecran.versionTexte), ecran.caseConditions,
                viewModel::cocherConditions
        )
        BoutonPrincipal(translate("commun.accepter"), enabled = ecran.caseConditions && !ecran.chargement) {
            viewModel.accepterConditions()
        }
    }
}

/** Nom, adresse, type de compte, numéro d'ordre et école ; demandes en attente et boutons de modification. */
@Composable
private fun DonneesPersonnelles(profil: ProfilCompte, ecran: EcranMonCompte, viewModel: MonCompteViewModel) {
    TitrePartie("profil.titre")
    val numero = profil.ordinalNumber?.takeIf { it.isNotBlank() }
    Text(
            listOfNotNull(
                    profil.displayName?.takeIf { it.isNotBlank() },
                    profil.email.takeIf { it.isNotBlank() },
                    translate("web.inscription.profession.${profil.profession}"),
                    numero?.let { translate("profil.numeroOrdre.valeur", it) },
                    profil.school?.takeIf { it.isNotBlank() }?.let { translate("profil.ecole.valeur", it) }
            ).joinToString(" · "),
            style = MaterialTheme.typography.body2
    )
    profil.professionRequest?.let {
        Text(
                translate("profil.typeEnAttente", translate("web.inscription.profession.${it.profession}")),
                style = MaterialTheme.typography.caption, color = VetNutriColors.Primary
        )
    }
    profil.emailChange?.let {
        Text(
                translate("compte.adresse.enAttente", it.email, dateHeureIsoLisible(it.expiresAt)),
                style = MaterialTheme.typography.caption, color = VetNutriColors.Primary
        )
        BoutonTexte(translate("compte.adresse.annuler"), !ecran.chargement) { viewModel.annulerChangementAdresse() }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        BoutonContour(translate("profil.modifier"), !ecran.chargement, onClick = viewModel::ouvrirFormulaireProfil)
        if (profil.emailModifiable) {
            BoutonContour(
                    translate("compte.adresse.changer"), !ecran.chargement, onClick = viewModel::ouvrirFormulaireAdresse
            )
        }
    }
}

/** Demandes de création d'une clinique ou d'un établissement d'enseignement déposées par le compte. */
@Composable
private fun DemandesOrganisation(ecran: EcranMonCompte, viewModel: MonCompteViewModel) {
    TitrePartie("organisation.titre")
    Text(translate("organisation.aide"), style = MaterialTheme.typography.body2)
    ecran.demandes.forEach { demande ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                        "${demande.name} · ${translate("organisation.type.${demande.type}")}",
                        style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium
                )
                Text(
                        listOfNotNull(
                                translate("organisation.statut.${demande.status}"),
                                dateHeureIsoLisible(demande.createdAt),
                                demande.reason?.takeIf { it.isNotBlank() }?.let { translate("organisation.motif", it) }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.caption,
                        color = if (demande.status == StatutDemande.REFUSEE) VetNutriColors.Error else Color.Unspecified
                )
            }
            if (demande.enAttente) {
                BoutonTexte(translate("organisation.retirer"), !ecran.chargement) {
                    viewModel.retirerDemandeOrganisation(demande.id)
                }
            }
        }
    }
    BoutonContour(
            translate("organisation.demander"), !ecran.chargement, onClick = viewModel::ouvrirFormulaireOrganisation
    )
}

/** Double authentification, et accès à l'administration du site pour un administrateur. */
@Composable
private fun SecuriteDuCompte(securite: EtatSecurite, ecran: EcranMonCompte, viewModel: MonCompteViewModel) {
    TitrePartie("compte.securite.titre")
    Text(
            translate(if (securite.totpActif) "compte.securite.totpActif" else "compte.securite.totpInactif"),
            style = MaterialTheme.typography.body2
    )
    if (!securite.totpActif) {
        BoutonContour(
                translate("compte.securite.activer"), !ecran.chargement, onClick = viewModel::ouvrirActivationTotp
        )
    }
    if (!securite.administrateur) return
    val ouvrirAdministration = LocalOuvrirAdministrationSite.current
    if (!securite.sessionValidee) {
        TexteErreur(translate("compte.securite.sessionNonValidee"))
    } else if (ouvrirAdministration != null) {
        BoutonPrincipal(translate("admin.titre"), onClick = ouvrirAdministration)
    }
}

/** Ce que la suppression du compte efface ou bloque ; mot de passe (et code) si elle est possible. */
@Composable
private fun DialogueSuppression(impact: ImpactSuppression, ecran: EcranMonCompte, viewModel: MonCompteViewModel) {
    var motDePasse by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    DialogueFormulaire(
            translate("compte.suppression.titre"), confirmer = translate("compte.suppression.confirmer"),
            actif = impact.canDelete && motDePasse.isNotEmpty() && !ecran.chargement,
            onFermer = viewModel::annulerSuppression,
            onConfirmer = { viewModel.confirmerSuppression(motDePasse, code) },
            erreur = ecran.erreur, destructif = true
    ) {
        Text(translate("compte.suppression.intro"), fontWeight = FontWeight.Bold)
        TexteCorps(translate("compte.suppression.efface", nomsEspaces(impact.workspacesDeleted)))
        TexteCorps(translate("compte.suppression.quitte", nomsEspaces(impact.workspacesLeft)))
        if (impact.examSubmissionsDeleted > 0) {
            TexteCorps(translate("compte.suppression.copies", impact.examSubmissionsDeleted.toString()))
        }
        if (impact.groupsDeleted.isNotEmpty()) {
            val groupes = impact.groupsDeleted.joinToString(", ") { it.name }
            TexteCorps(translate("compte.suppression.groupesSupprimes", groupes))
        }
        impact.groupsLeft.forEach { g ->
            TexteCorps(translate("compte.suppression.groupeQuitte", g.name, g.sharesRemoved.toString()))
        }
        impact.groupBlockers.forEach { g ->
            TexteErreur(translate("compte.suppression.obstacleGroupe", g.name, g.otherMembers.toString()))
        }
        impact.blockers.forEach { o ->
            TexteErreur(
                    if (o.mustClose) translate("compte.suppression.aFermer", o.name)
                    else translate(
                            "compte.suppression.obstacle", o.name, o.otherMembers.toString(), o.students.toString()
                    )
            )
        }
        if (impact.lastAdmin) TexteErreur(translate("compte.suppression.dernierAdmin"))
        if (impact.canDelete) {
            ChampMotDePasse(motDePasse) { motDePasse = it }
            if (ecran.totpDemande) ChampLigne("compte.suppression.totp", code) { code = it }
        }
    }
}

@Composable
private fun TexteCorps(texte: String) = Text(texte, style = MaterialTheme.typography.body2)

/** Nouvelle adresse de connexion : mot de passe (et code) redemandés, lien envoyé à la nouvelle adresse. */
@Composable
private fun DialogueAdresse(actuelle: String, ecran: EcranMonCompte, viewModel: MonCompteViewModel) {
    var courriel by remember { mutableStateOf("") }
    var motDePasse by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    DialogueFormulaire(
            translate("compte.adresse.changer"), confirmer = translate("compte.adresse.envoyer"),
            actif = !ecran.chargement && courriel.isNotBlank() && motDePasse.isNotEmpty() &&
                    (!ecran.totpDemande || code.isNotBlank()),
            onFermer = viewModel::fermerFormulaireAdresse,
            onConfirmer = { viewModel.changerAdresse(courriel, motDePasse, code) },
            erreur = ecran.erreur
    ) {
        TexteCorps(translate("compte.adresse.aide", actuelle))
        ChampLigne("compte.adresse.nouvelle", courriel, 254, clavier = KeyboardType.Email) { courriel = it }
        ChampMotDePasse(motDePasse) { motDePasse = it }
        if (ecran.totpDemande) ChampLigne("compte.suppression.totp", code, 64) { code = it }
    }
}

/** Modification des données personnelles ; le changement de type de compte part en demande. */
@Composable
private fun DialogueProfil(profil: ProfilCompte, ecran: EcranMonCompte, viewModel: MonCompteViewModel) {
    var nom by remember { mutableStateOf(profil.displayName.orEmpty()) }
    var numero by remember { mutableStateOf(profil.ordinalNumber.orEmpty()) }
    var ecole by remember { mutableStateOf(profil.professionRequest?.school ?: profil.school.orEmpty()) }
    var type by remember { mutableStateOf(profil.professionRequest?.profession ?: profil.profession) }
    DialogueFormulaire(
            translate("profil.modifier"), confirmer = translate("general.save"),
            actif = nom.isNotBlank() && !ecran.chargement,
            onFermer = viewModel::fermerFormulaireProfil,
            onConfirmer = { viewModel.enregistrerProfil(nom, numero, ecole, type) },
            erreur = ecran.erreur
    ) {
        ChampLigne("web.inscription.nom", nom, 200) { nom = it }
        ChampLigne("web.inscription.numeroOrdre", numero, 50) { numero = it }
        Text(translate("profil.type"), style = MaterialTheme.typography.caption)
        ChoixUnique(TypeCompte.TOUS, type, "web.inscription.profession") { type = it }
        if (type != profil.profession) {
            Text(
                    translate("profil.type.aide"),
                    style = MaterialTheme.typography.caption, color = VetNutriColors.Primary
            )
        }
        val cleEcole = if (type == TypeCompte.ENSEIGNANT) "profil.ecole.obligatoire" else "profil.ecole"
        ChampLigne(cleEcole, ecole, 200) { ecole = it }
        if (!profil.emailModifiable) {
            Text(translate("profil.courriel.aide"), style = MaterialTheme.typography.caption)
        }
    }
}

/** Demande de création d'une organisation : type, nom, message pour l'administrateur. */
@Composable
private fun DialogueDemandeOrganisation(ecran: EcranMonCompte, viewModel: MonCompteViewModel) {
    var type by remember { mutableStateOf(TypeOrganisation.CLINIQUE) }
    var nom by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    DialogueFormulaire(
            translate("organisation.demander"), confirmer = translate("organisation.envoyer"),
            actif = nom.isNotBlank() && !ecran.chargement,
            onFermer = viewModel::fermerFormulaireOrganisation,
            onConfirmer = { viewModel.demanderOrganisation(type, nom, message) },
            erreur = ecran.erreur
    ) {
        TexteCorps(translate("organisation.formulaire.aide"))
        ChoixUnique(TypeOrganisation.TOUS, type, "organisation.type") { type = it }
        ChampLigne("organisation.nom", nom, 200) { nom = it }
        ChampTexte(
                value = message, onValueChange = { message = it.take(2000) }, minLines = 3,
                label = { Text(translate("organisation.message")) }, modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Activation de la double authentification : mot de passe, puis secret à saisir dans une
 * application d'authentification et code de vérification, puis codes de secours (une seule fois).
 */
@Composable
private fun DialogueActivationTotp(ecran: EcranMonCompte, viewModel: MonCompteViewModel) {
    var motDePasse by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val preparation = ecran.preparationTotp
    val termine = ecran.codesSecours.isNotEmpty()
    AppAlertDialog(
            // Pas de fermeture par un clic à côté : les codes de secours ne sont montrés qu'une fois.
            onDismissRequest = {},
            title = { Text(translate("compte.securite.activer")) },
            text = {
                Column(
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
                ) {
                    when {
                        termine -> {
                            Text(translate("compte.securite.codesSecours"), fontWeight = FontWeight.Bold)
                            SelectionContainer {
                                Text(ecran.codesSecours.joinToString("\n"), fontFamily = FontFamily.Monospace)
                            }
                        }
                        preparation != null -> {
                            if (preparation.uri.isNotBlank()) {
                                Text(translate("compte.securite.qr"), style = MaterialTheme.typography.body2)
                                CodeQrView(
                                        texte = preparation.uri,
                                        description = translate("compte.securite.qr.description"),
                                        modifier = Modifier.align(Alignment.CenterHorizontally).size(220.dp)
                                )
                            }
                            Text(translate("compte.securite.secret"), style = MaterialTheme.typography.body2)
                            SelectionContainer {
                                Text(
                                        preparation.secret.chunked(4).joinToString(" "),
                                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold
                                )
                            }
                            ChampLigne("compte.securite.code", code, 12, clavier = KeyboardType.Number) { code = it }
                        }
                        else -> {
                            Text(translate("compte.securite.aide"), style = MaterialTheme.typography.body2)
                            ChampMotDePasse(motDePasse) { motDePasse = it }
                        }
                    }
                    ecran.erreur?.let { TexteErreur(it) }
                }
            },
            confirmButton = {
                val libre = !ecran.chargement
                when {
                    termine ->
                        BoutonPrincipal(
                                translate("compte.securite.codesNotes"), onClick = viewModel::fermerActivationTotp
                        )
                    preparation != null ->
                        BoutonPrincipal(translate("compte.securite.confirmer"), enabled = code.isNotBlank() && libre) {
                            viewModel.confirmerTotp(code)
                        }
                    else ->
                        BoutonPrincipal(
                                translate("commun.continuer"),
                                enabled = motDePasse.isNotEmpty() && libre
                        ) {
                            viewModel.preparerTotp(motDePasse)
                        }
                }
            },
            dismissButton = {
                if (!termine) BoutonTexte(translate("general.cancel"), onClick = viewModel::fermerActivationTotp)
            }
    )
}

/** Noms des espaces (à défaut, leur type), ou « aucun ». */
private fun nomsEspaces(espaces: List<EspaceResume>): String =
        espaces.joinToString(", ") { it.name.ifBlank { it.type } }.ifEmpty { translate("compte.aucun") }
