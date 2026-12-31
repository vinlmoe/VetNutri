package fr.vetbrain.vetnutri_mp.View.SettingsSections

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AttenteBarre
import fr.vetbrain.vetnutri_mp.Components.AttenteLigne
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ChampsConnexion
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Components.LigneValeur
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.MessagesEcran
import fr.vetbrain.vetnutri_mp.Components.TexteErreur
import fr.vetbrain.vetnutri_mp.Compte.PagesLegales
import fr.vetbrain.vetnutri_mp.Compte.RoleEspace
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.Sync.EtatSynchronisation
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Sync.cleCompteEnAttente
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.dateHeureLisible
import fr.vetbrain.vetnutri_mp.View.ConnexionExterneApplication
import fr.vetbrain.vetnutri_mp.View.DialogueConflits
import fr.vetbrain.vetnutri_mp.View.LienMotDePasseOublie
import fr.vetbrain.vetnutri_mp.View.PropositionMiseAJour
import fr.vetbrain.vetnutri_mp.View.SectionMonCompte
import fr.vetbrain.vetnutri_mp.View.SectionRechercheAnonymisee
import fr.vetbrain.vetnutri_mp.View.libelle
import fr.vetbrain.vetnutri_mp.ViewModel.EcranSync
import fr.vetbrain.vetnutri_mp.ViewModel.EnvoiDemande
import fr.vetbrain.vetnutri_mp.ViewModel.SyncViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel

/**
 * Paramètres > Compte et synchronisation : serveur, connexion, espace synchronisé, état, conflits,
 * envois refusés et propositions pour la base partagée. Une colonne sous
 * [AppSizes.breakpointWideScreen], deux au-dessus (réglages à gauche, listes à droite).
 */
@Composable
fun CompteSynchronisationSettings(service: SynchronisationService, modifier: Modifier = Modifier) {
    val viewModel = rememberViewModel(service) { SyncViewModel(service) }
    val etat by viewModel.etat.collectAsState()
    val ecran by viewModel.ecran.collectAsState()

    LaunchedEffect(etat.sessionOuverte) {
        if (etat.sessionOuverte) {
            viewModel.rechargerEspaces()
            viewModel.chargerPropositions()
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val large = maxWidth >= AppSizes.breakpointWideScreen
        if (large) {
            Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
                Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
                ) { Reglages(etat, ecran, viewModel) }
                Column(
                        Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
                ) { Listes(etat, ecran, viewModel) }
            }
        } else {
            Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                Reglages(etat, ecran, viewModel)
                Listes(etat, ecran, viewModel)
            }
        }
    }

    ecran.changementDemande?.let { espace ->
        val cle = if (viewModel.basesParEspace) "sync.changement.messageBase" else "sync.changement.message"
        ConfirmDialog(
                title = translate("sync.changement.titre"),
                message = translate(cle, etat.espace?.name.orEmpty(), espace.name),
                onConfirm = viewModel::confirmerChangement,
                onDismiss = viewModel::annulerChangement,
                confirmText = translate("sync.changement.confirmer"),
                isDestructive = !viewModel.basesParEspace
        )
    }
    ecran.envoiDemande?.let { demande ->
        DialoguePremierEnvoi(demande, onEnvoyer = viewModel::confirmerEnvoi, onRester = viewModel::annulerEnvoi)
    }
}

@Composable
private fun Reglages(etat: EtatSynchronisation, ecran: EcranSync, viewModel: SyncViewModel) {
    MessagesEcran(ecran.message, ecran.erreur)
    AttenteLigne(ecran.actionEnCours)
    Text(translate("sync.intro"), style = MaterialTheme.typography.caption)
    CarteServeur(etat, ecran, viewModel)
    CarteConnexion(etat, ecran, viewModel)
    CarteChoixEspace(etat, ecran, viewModel)
    CarteEtat(etat, ecran, viewModel)
}

/** Adresse du serveur ; verrouillée tant que l'appareil est associé à un espace. */
@Composable
private fun CarteServeur(etat: EtatSynchronisation, ecran: EcranSync, viewModel: SyncViewModel) =
        CarteTitree(translate("sync.serveur.titre")) {
            var adresse by remember(etat.adresseServeur) {
                mutableStateOf(etat.adresseServeur ?: PagesLegales.SITE_PAR_DEFAUT)
            }
            ChampTexte(
                    value = adresse,
                    onValueChange = { adresse = it },
                    label = { Text(translate("sync.serveur.adresse")) },
                    placeholder = { Text("https://") },
                    singleLine = true,
                    enabled = !etat.associe,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth()
            )
            if (etat.associe) {
                Text(translate("sync.serveur.verrouille"), style = MaterialTheme.typography.caption)
            } else {
                BoutonPrincipal(
                        translate("sync.serveur.enregistrer"),
                        enabled = adresse.isNotBlank() && !ecran.actionEnCours
                ) {
                    viewModel.enregistrerServeur(adresse)
                }
            }
        }

/** Compte connecté, ou connexion par le navigateur du système ou par mot de passe. */
@Composable
private fun CarteConnexion(etat: EtatSynchronisation, ecran: EcranSync, viewModel: SyncViewModel) =
        CarteTitree(translate("sync.connexion.titre")) {
            if (etat.reconnexionRequise) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                            Icons.Default.Warning, contentDescription = null,
                            tint = VetNutriColors.Error, modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    TexteErreur(translate("sync.connexion.reconnexion"))
                }
            }
            if (etat.sessionOuverte) {
                val compte = etat.compte?.nom ?: etat.compte?.email.orEmpty()
                Text(
                        translate("sync.connexion.connecteA", compte, etat.adresseServeur.orEmpty()),
                        style = MaterialTheme.typography.body2
                )
                BoutonContour(
                        translate("sync.connexion.deconnecter"), !ecran.actionEnCours, onClick = viewModel::deconnecter
                )
            } else {
                FormulaireConnexion(etat, ecran, viewModel)
            }
        }

@Composable
private fun FormulaireConnexion(etat: EtatSynchronisation, ecran: EcranSync, viewModel: SyncViewModel) {
    var email by remember(etat.compte?.email) { mutableStateOf(etat.compte?.email.orEmpty()) }
    var motDePasse by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    ConnexionExterneApplication(viewModel, etat.adresseServeur, enabled = !ecran.actionEnCours)
    ChampsConnexion(
            email, { email = it },
            motDePasse, { motDePasse = it },
            code, if (ecran.codeRequis) { { code = it } } else null
    )
    BoutonPrincipal(translate("commun.seConnecter"), enabled = !ecran.actionEnCours) {
        viewModel.connecter(email, motDePasse, code)
    }
    LienMotDePasseOublie(etat.adresseServeur)
}

/** Espace synchronisé avec l'appareil ; premier envoi des données locales s'il reste à faire. */
@Composable
private fun CarteChoixEspace(etat: EtatSynchronisation, ecran: EcranSync, viewModel: SyncViewModel) =
        CarteTitree(translate("sync.espace.titre")) {
            val espaces = etat.espacesDisponibles
            val explication = when {
                !etat.sessionOuverte && etat.espace == null -> translate("sync.espace.connexionRequise")
                !etat.sessionOuverte -> translate("sync.espace.associeA", etat.espace?.let(::nomEspace).orEmpty())
                espaces.isEmpty() -> translate(cleCompteEnAttente(etat.statutCompte) ?: "sync.espace.aucun")
                else -> null
            }
            explication?.let { Text(it, style = MaterialTheme.typography.body2) }
            val libre = !etat.enCours && !ecran.actionEnCours
            if (etat.sessionOuverte) {
                espaces.forEach { espace ->
                    LigneRadio(
                            etat.espace?.id == espace.id, { viewModel.demanderEspace(espace.id) },
                            Modifier.fillMaxWidth(), enabled = libre
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(nomEspace(espace), style = MaterialTheme.typography.body1)
                            val details = detailsEspace(espace)
                            if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.caption)
                        }
                    }
                }
                BoutonTexte(
                        translate("sync.espace.recharger"), !ecran.actionEnCours, onClick = viewModel::rechargerEspaces
                )
            }
            if (etat.associe && !etat.envoiInitialFait) {
                TexteErreur(translate("sync.espace.envoiAFaire"))
                BoutonPrincipal(
                        translate("sync.espace.envoyer"), enabled = etat.sessionOuverte && libre,
                        onClick = viewModel::reprendreEnvoi
                )
            }
        }

/** État de la synchronisation, compteurs, dernier bilan, lancement et dissociation. */
@Composable
private fun CarteEtat(etat: EtatSynchronisation, ecran: EcranSync, viewModel: SyncViewModel) =
        CarteTitree(translate("sync.etat.titre")) {
            val enService = etat.actif && etat.sessionOuverte && etat.versionRequise == null
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                        if (enService) Icons.Default.CloudDone else Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = if (enService) VetNutriColors.Primary else Color.Gray
                )
                Spacer(Modifier.width(8.dp))
                Text(
                        when {
                            !etat.associe -> translate("sync.etat.local")
                            !etat.envoiInitialFait -> translate("sync.etat.envoiAFaire")
                            !etat.sessionOuverte -> translate("sync.etat.horsLigne")
                            etat.versionRequise != null -> translate("sync.miseAJour.titre")
                            else -> translate("sync.etat.actif", etat.espace?.let(::nomEspace).orEmpty())
                        },
                        style = MaterialTheme.typography.body1
                )
            }
            if (etat.enCours) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AttenteBarre(true)
                    Spacer(Modifier.width(8.dp))
                    Text(
                            translate("sync.etape." + (etat.etape?.name ?: "DEBUT")),
                            style = MaterialTheme.typography.body2
                    )
                }
            }
            CompteursSync(etat)
            if (etat.versionRequise != null) PropositionMiseAJour(etat)
            else etat.derniereErreur?.let { TexteErreur(it) }
            if (etat.enCours) {
                BoutonContour(translate("general.cancel"), onClick = viewModel::annulerPassage)
            } else {
                BoutonPrincipal(translate("sync.etat.synchroniser"), enabled = etat.actif && etat.sessionOuverte) {
                    viewModel.synchroniser()
                }
            }
            if (etat.donneesAnciensEspaces > 0) {
                Divider()
                Text(translate("sync.anciens.titre"), style = MaterialTheme.typography.subtitle2)
                Text(
                        translate("sync.anciens.texte", etat.donneesAnciensEspaces.toString()),
                        style = MaterialTheme.typography.caption
                )
                AvecConfirmation(
                        translate("sync.anciens.titre"), translate("sync.anciens.confirmer"), "sync.anciens.retirer",
                        onConfirmer = viewModel::supprimerDonneesAnciensEspaces
                ) { demander ->
                    BoutonContour(
                            translate("sync.anciens.retirer"), !etat.enCours && !ecran.actionEnCours, onClick = demander
                    )
                }
            }
            if (etat.associe) {
                Divider()
                AvecConfirmation(
                        translate("sync.dissocier"), translate("sync.dissocier.message", etat.espace?.name.orEmpty()),
                        "sync.dissocier.confirmer", onConfirmer = viewModel::dissocier
                ) { demander ->
                    BoutonTexte(translate("sync.dissocier"), !etat.enCours, destructif = true, onClick = demander)
                }
            }
        }

/** Nombres de l'état : envois en attente et refusés, conflits, lignes reçues, dernier bilan. */
@Composable
private fun CompteursSync(etat: EtatSynchronisation) {
    LigneValeur(
            translate("sync.etat.derniere"),
            etat.derniereSynchronisation?.let(::dateHeureLisible) ?: translate("sync.etat.jamais")
    )
    LigneValeur(translate("sync.etat.enAttente"), etat.modificationsEnAttente.toString())
    LigneValeur(
            translate("sync.etat.refusees"), etat.modificationsRefusees.toString(),
            if (etat.modificationsRefusees > 0) VetNutriColors.Error else Color.Unspecified
    )
    LigneValeur(translate("sync.etat.conflits"), etat.conflitsNonVus.toString())
    if (etat.lignesRecuesEnAttente > 0) {
        LigneValeur(translate("sync.etat.recuesEnAttente"), etat.lignesRecuesEnAttente.toString(), VetNutriColors.Error)
    }
    if (etat.roleLecture) TexteErreur(translate("sync.etat.roleLecture"))
    etat.versionCatalogue?.let { LigneValeur(translate("sync.etat.versionCatalogue"), it.toString()) }
    etat.dernierBilan?.let { b ->
        Text(
                translate(
                        "sync.etat.bilan", b.envoyees.toString(), b.recues.toString(), b.conflits.toString(),
                        b.refusees.toString()
                ),
                style = MaterialTheme.typography.caption
        )
        if (b.conversions > 0) {
            Text(
                    translate("sync.etat.conversions", b.conversions.toString()),
                    style = MaterialTheme.typography.caption
            )
        }
    }
}

/** [bouton] d'une action destructive, qui n'est lancée qu'après confirmation. */
@Composable
private fun AvecConfirmation(
        titre: String,
        message: String,
        cleConfirmer: String,
        onConfirmer: () -> Unit,
        bouton: @Composable (demander: () -> Unit) -> Unit
) {
    var ouvert by remember { mutableStateOf(false) }
    bouton { ouvert = true }
    if (ouvert) {
        ConfirmDialog(
                title = titre, message = message,
                onConfirm = { ouvert = false; onConfirmer() }, onDismiss = { ouvert = false },
                confirmText = translate(cleConfirmer), isDestructive = true
        )
    }
}

@Composable
private fun Listes(etat: EtatSynchronisation, ecran: EcranSync, viewModel: SyncViewModel) {
    val synchronisation = LocalSynchronisation.current
    // Compte supprimé : l'appareil est dissocié, ses données restent sur l'appareil
    SectionMonCompte(
            synchronisation = synchronisation,
            site = etat.adresseServeur,
            onCompteSupprime = { synchronisation?.dissocier() },
            messageApresSuppression = translate("compte.suppression.application")
    )
    SectionRechercheAnonymisee(synchronisation)
    ListeConflits(etat, ecran, viewModel, synchronisation)
    ListeRefus(etat, ecran, viewModel)
    ListePropositions(etat, ecran, viewModel)
}

/** Historique des conflits, et choix à faire pour ceux qui attendent une décision. */
@Composable
private fun ListeConflits(
        etat: EtatSynchronisation, ecran: EcranSync, viewModel: SyncViewModel, synchronisation: SynchronisationService?
) = CarteTitree(translate("sync.conflits.titre")) {
    if (ecran.conflits.isEmpty()) Text(translate("sync.conflits.aucun"), style = MaterialTheme.typography.body2)
    else Text(translate("sync.conflits.historique"), style = MaterialTheme.typography.caption)
    ecran.conflits.take(MAX_LIGNES).forEach { c ->
        val conflit = c.conflit
        LigneListe(c.libelle, if (conflit.vu) FontWeight.Normal else FontWeight.Bold) {
            Text(
                    listOfNotNull(
                            translate("sync.conflit." + conflit.type), dateHeureLisible(conflit.createdAt),
                            conflit.auteur,
                            if (conflit.copie == null) translate("sync.conflits.gardee." + conflit.gardee) else null
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.caption
            )
            val ecartee = when {
                conflit.suppressionEcartee -> translate("sync.conflits.suppressionEcartee")
                conflit.copie == null && conflit.ligneEcartee != null ->
                    translate("sync.conflits.versionEcartee", apercu(conflit.ligneEcartee))
                else -> null
            }
            ecartee?.let { Text(it, style = MaterialTheme.typography.caption, color = Color.Gray) }
        }
    }
    LignesNonMontrees(ecran.conflits.size)
    var choisir by remember { mutableStateOf(false) }
    if (etat.conflitsADecider > 0) {
        BoutonPrincipal(translate("sync.conflits.choisir")) { choisir = true }
    }
    if (etat.conflitsNonVus > etat.conflitsADecider) {
        BoutonTexte(translate("sync.conflits.marquerVus"), onClick = viewModel::marquerConflitsVus)
    }
    if (choisir && synchronisation != null) {
        DialogueConflits(synchronisation) { choisir = false; viewModel.relireListes() }
    }
}

/** Modifications refusées par le serveur, avec leur raison ; elles peuvent être renvoyées. */
@Composable
private fun ListeRefus(etat: EtatSynchronisation, ecran: EcranSync, viewModel: SyncViewModel) =
        CarteTitree(translate("sync.refus.titre")) {
            if (ecran.refus.isEmpty()) Text(translate("sync.refus.aucun"), style = MaterialTheme.typography.body2)
            ecran.refus.take(MAX_LIGNES).forEach { r ->
                LigneListe("${libelleTable(r.modification.table)} — ${r.libelle}") {
                    Text(
                            "${r.modification.blockedMessage.orEmpty()} (${r.modification.blockedCode})",
                            style = MaterialTheme.typography.caption, color = VetNutriColors.Error
                    )
                }
            }
            LignesNonMontrees(ecran.refus.size)
            if (ecran.refus.isNotEmpty()) {
                BoutonTexte(
                        translate("sync.refus.reessayer"), etat.sessionOuverte && !etat.enCours,
                        onClick = viewModel::reessayerRefus
                )
            }
        }

/** Propositions du compte pour la base partagée, et la réponse de l'administrateur. */
@Composable
private fun ListePropositions(etat: EtatSynchronisation, ecran: EcranSync, viewModel: SyncViewModel) =
        CarteTitree(translate("sync.propositions.titre")) {
            val propositions = ecran.propositions.orEmpty()
            when {
                !etat.sessionOuverte ->
                    Text(translate("sync.propositions.connexion"), style = MaterialTheme.typography.body2)
                ecran.erreurPropositions != null -> TexteErreur(ecran.erreurPropositions)
                propositions.isEmpty() ->
                    Text(translate("sync.propositions.aucune"), style = MaterialTheme.typography.body2)
            }
            propositions.forEach { p ->
                LigneListe(p.label ?: libelleTable(p.targetTable)) {
                    val statut = if (!p.published) translate("sync.proposition.status." + p.status)
                    else translate("sync.proposition.publiee", p.catalogVersion?.toString().orEmpty())
                    val date = dateHeureIsoLisible(p.updatedAt ?: p.createdAt)
                    Text(
                            "${translate("sync.proposition.kind." + p.kind)} · $statut · $date",
                            style = MaterialTheme.typography.caption
                    )
                    p.response?.takeIf { it.isNotBlank() }?.let {
                        Text(
                                translate("sync.proposition.reponse", it),
                                style = MaterialTheme.typography.caption, color = Color.Gray
                        )
                    }
                }
            }
            if (etat.sessionOuverte) {
                BoutonTexte(
                        translate("commun.actualiser"), !ecran.actionEnCours,
                        onClick = viewModel::chargerPropositions
                )
            }
        }

/** Ligne d'une liste : titre, puis [details] en dessous. */
@Composable
private fun LigneListe(titre: String, graisse: FontWeight? = null, details: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(titre, style = MaterialTheme.typography.body2, fontWeight = graisse)
        details()
    }
    Divider()
}

/** « et n autres » quand la liste dépasse [MAX_LIGNES]. */
@Composable
private fun LignesNonMontrees(total: Int) {
    if (total > MAX_LIGNES) {
        Text(translate("sync.liste.plus", (total - MAX_LIGNES).toString()), style = MaterialTheme.typography.caption)
    }
}

/** Premier envoi : « Envoyer les données de cet appareil vers <espace> ? », ou rester local. */
@Composable
private fun DialoguePremierEnvoi(demande: EnvoiDemande, onEnvoyer: () -> Unit, onRester: () -> Unit) {
    DialogueFormulaire(
            titre = translate("sync.envoi.titre", demande.espace.name),
            confirmer = translate("commun.envoyer"), actif = true, onFermer = onRester, onConfirmer = onEnvoyer,
            annuler = translate("sync.envoi.resterLocal")
    ) {
        if (demande.changementEspace) TexteErreur(translate("sync.envoi.changement"))
        Text(translate("sync.envoi.contenu"), style = MaterialTheme.typography.body2)
        demande.apercu.lignesParTable.forEach { (table, n) ->
            LigneValeur("• " + libelleTable(table), n.toString())
        }
        Text(translate("sync.envoi.conversion"), style = MaterialTheme.typography.caption)
        Text(translate("sync.envoi.lectureSeule"), style = MaterialTheme.typography.caption)
        Text(translate("sync.envoi.rester"), style = MaterialTheme.typography.caption)
    }
}

private const val MAX_LIGNES = 50

/** Nom lisible d'une table synchronisée (« Aliments », « Animaux »…). */
fun libelleTable(table: String): String = libelle("sync.table", table)

private fun libelleTypeEspace(espace: EspaceApi): String = libelle("sync.espace.type", espace.type)

/** Nom d'un espace ; celui que le serveur donne d'office à un espace personnel (en français) suit la langue. */
internal fun nomEspace(espace: EspaceApi): String =
        if (espace.type == "personal" && espace.name == "Espace personnel") libelleTypeEspace(espace) else espace.name

/** Type (si le nom ne le dit pas déjà) et rôle du compte dans l'espace. */
internal fun detailsEspace(espace: EspaceApi): String = listOfNotNull(
        libelleTypeEspace(espace).takeIf { it != nomEspace(espace) },
        espace.role?.let { translate(RoleEspace.cleLibelle(it, espace.type)) }
).joinToString(" · ")

/** Rôle du compte dans un espace, dans la langue de l'application. */
internal fun libelleRole(role: String): String = libelle("sync.role", role)

private val PONCTUATION_JSON = Regex("[{}\"]")

/** Début lisible d'une version écartée (JSON de la ligne). */
private fun apercu(json: String): String = json.replace(PONCTUATION_JSON, "").replace(",", ", ").let {
    if (it.length > 160) it.take(160) + "…" else it
}
