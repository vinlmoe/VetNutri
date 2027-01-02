package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.AccesPublics.ANCRE_ACCES_PUBLIC
import fr.vetbrain.vetnutri_mp.Examens.ANCRE_EXAMEN
import fr.vetbrain.vetnutri_mp.AppPrincipale
import fr.vetbrain.vetnutri_mp.Components.ActionsCompteEnLigne
import fr.vetbrain.vetnutri_mp.Components.ActualiteConnexion
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.ChampMotDePasse
import fr.vetbrain.vetnutri_mp.Components.ChoixUnique
import fr.vetbrain.vetnutri_mp.Components.ConnexionNavigateur
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.EtatFormulaireConnexion
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.OutilDocuments
import fr.vetbrain.vetnutri_mp.Components.UserErrorDialog
import fr.vetbrain.vetnutri_mp.Components.rememberOuvrirAdresse
import fr.vetbrain.vetnutri_mp.Compte.AnnonceSite
import fr.vetbrain.vetnutri_mp.Compte.ClientAnnonces
import fr.vetbrain.vetnutri_mp.Compte.FournisseursIdentite
import fr.vetbrain.vetnutri_mp.Compte.PagesLegales
import fr.vetbrain.vetnutri_mp.Compte.TypeCompte
import fr.vetbrain.vetnutri_mp.Compte.VERSION_CONDITIONS
import fr.vetbrain.vetnutri_mp.EnLigne.ConteneurWeb
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.OptionsApplication
import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.Sync.cleCompteEnAttente
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.View.SettingsSections.detailsEspace
import fr.vetbrain.vetnutri_mp.View.SettingsSections.nomEspace
import fr.vetbrain.vetnutri_mp.ViewModel.AnnoncesViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EtatSessionWeb
import fr.vetbrain.vetnutri_mp.ViewModel.SessionWebViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import org.jetbrains.compose.resources.painterResource
import vetnutrimp.composeapp.generated.resources.Res
import vetnutrimp.composeapp.generated.resources.logo_vetnutri

/**
 * Racine de la version web (pendant d'`App` des applications installées) : connexion, choix de
 * l'espace, puis l'application commune ([AppPrincipale]) sur les données de l'espace en ligne
 * (`ConteneurWeb.application`). Espace, actualisation et déconnexion : bouton de compte de la
 * liste des animaux et Paramètres > Compte (aucun bandeau).
 */
@Composable
fun AppWeb(conteneur: ConteneurWeb, outilDocuments: ((ConteneurWeb) -> OutilDocuments)? = null) {
    VetNutriTheme {
        val session = rememberViewModel {
            SessionWebViewModel(conteneur.api, conteneur.magasin, finDeSession = conteneur::oublierPreferences)
        }
        // Annonces du site dès la connexion (route publique) ; espace ouvert : bandeau d'AppPrincipale
        val annoncesViewModel = rememberViewModel {
            AnnoncesViewModel({ ClientAnnonces(conteneur.api) })
        }
        LaunchedEffect(annoncesViewModel) { annoncesViewModel.charger() }
        val ecranAnnonces by annoncesViewModel.ecran.collectAsState()
        val annonces = ecranAnnonces.annonces.joinToString(" ") { texteAnnonce(it) }.takeIf { it.isNotEmpty() }
        LaunchedEffect(session) {
            // Retour d'une connexion par Google ou Apple : ticket (ou erreur) lu une seule fois.
            session.demarrer(conteneur.ticketConnexionExterne, conteneur.erreurConnexionExterne)
            conteneur.ticketConnexionExterne = null
            conteneur.erreurConnexionExterne = null
        }
        val fournisseurs by session.fournisseurs.collectAsState()
        val etat by session.etat.collectAsState()
        // Lien d'invitation (cas adressé à une adresse sans compte) : inscription ouverte d'emblée
        val connexion = etat is EtatSessionWeb.Connexion
        LaunchedEffect(connexion) {
            if (connexion && conteneur.inscriptionDemandee) {
                conteneur.inscriptionDemandee = false
                session.ouvrirInscription(depuisInvitation = true)
            }
        }
        // Connexion acceptée : le navigateur peut proposer de retenir l'identifiant.
        val connecte = etat is EtatSessionWeb.ChoixEspace || etat is EtatSessionWeb.EspaceOuvert
        LaunchedEffect(connecte) { if (connecte) ConnexionNavigateur.formulaire?.connexionReussie() }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
            when (val e = etat) {
                EtatSessionWeb.Demarrage -> AttenteWeb(translate("commun.chargement"))
                is EtatSessionWeb.Connexion -> {
                    LaunchedEffect(Unit) { session.chargerFournisseurs() }
                    val info = listOfNotNull(annonces, e.info).joinToString(" ").takeIf { it.isNotEmpty() }
                    ConnexionWebView(
                            e.copy(info = info), conteneur.api.origine, fournisseurs, ecranAnnonces.actualites,
                            session::connecter, session::changerDeCompte
                    ) { session.ouvrirInscription() }
                }
                is EtatSessionWeb.ConnexionExterne -> ConnexionExterneWebView(e, conteneur.api.origine, session)
                is EtatSessionWeb.Inscription ->
                    InscriptionWebView(e, conteneur.api.origine, session::inscrire, session::retourConnexion)
                is EtatSessionWeb.ChoixEspace -> ChoixEspaceWebView(e, session::choisirEspace, session::deconnecter)
                is EtatSessionWeb.EspaceOuvert -> EspaceWebView(conteneur, e, session, outilDocuments)
            }
        }
        // Espace ouvert : l'application commune monte déjà le dialogue (un seul à la fois).
        if (etat !is EtatSessionWeb.EspaceOuvert) UserErrorDialog()
    }
}

@Composable
private fun AttenteWeb(texte: String) {
    Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(color = VetNutriColors.Primary)
        Spacer(Modifier.height(AppSizes.paddingMedium))
        Text(texte)
    }
}

@Composable
private fun CarteCentreeWeb(contenu: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(AppSizes.paddingMedium), contentAlignment = Alignment.Center) {
        Card(modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(), elevation = 4.dp) {
            Column(
                    modifier = Modifier.padding(AppSizes.paddingLarge).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) { contenu() }
        }
    }
}

/** En-tête des cartes de connexion et d'inscription : logo, nom de l'application, [presentation] et [titre]. */
@Composable
private fun EnTeteWeb(titre: String, presentation: @Composable () -> Unit = {}) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Image(
                painter = painterResource(Res.drawable.logo_vetnutri),
                contentDescription = "VetNutri",
                modifier = Modifier.size(96.dp)
        )
    }
    Text("VetNutri", style = MaterialTheme.typography.h5, color = VetNutriColors.Primary)
    presentation()
    Text(titre, style = MaterialTheme.typography.subtitle1)
}

/** Connexion par mot de passe (et code) ou par un fournisseur d'identité, et accès à l'inscription. */
@Composable
private fun ConnexionWebView(
        etat: EtatSessionWeb.Connexion,
        site: String,
        fournisseurs: List<String>,
        annonces: List<AnnonceSite>,
        onConnecter: (String, String, String) -> Unit,
        onAutreCompte: () -> Unit,
        onInscription: () -> Unit
) {
    val actualites = annonces.map {
        ActualiteConnexion(dateHeureIsoLisible(it.startsAt).substringBefore(' '), texteAnnonce(it))
    }
    var email by remember { mutableStateOf("") }
    var motDePasse by remember { mutableStateOf("") }
    var code by remember(etat.totpDemande) { mutableStateOf("") }
    // Dans un navigateur : formulaire en vrais champs de la page, que le gestionnaire de mots de
    // passe sait retenir et remplir (les champs dessinés dans le canevas lui sont invisibles).
    val formulaire = ConnexionNavigateur.formulaire
    if (formulaire != null) {
        val vue = etatDuFormulaire(etat, site, fournisseurs, actualites)
        SideEffect { formulaire.afficher(vue, onConnecter, onAutreCompte, onInscription) }
        DisposableEffect(formulaire) { onDispose { formulaire.masquer() } }
        return
    }
    CarteCentreeWeb {
        EnTeteWeb(translate("web.connexion.titre")) {
            Text(translate("web.connexion.gratuit"), style = MaterialTheme.typography.body2)
            if (actualites.isNotEmpty()) {
                Text(translate("web.connexion.actualites"), style = MaterialTheme.typography.subtitle1)
                actualites.forEach { Text("${it.date} · ${it.texte}", style = MaterialTheme.typography.body2) }
                Divider()
            }
        }
        Text(translate("web.connexion.intro"), style = MaterialTheme.typography.caption)
        etat.info?.let { Text(it, color = VetNutriColors.Primary, style = MaterialTheme.typography.body2) }
        ChampLigne("sync.connexion.email", email, clavier = KeyboardType.Email, actif = !etat.totpDemande) {
            email = it
        }
        ChampMotDePasse(motDePasse, "commun.motDePasse", actif = !etat.totpDemande) { motDePasse = it }
        LienMotDePasseOublie(site)
        if (etat.totpDemande) {
            Text(translate("web.connexion.totpIntro"), style = MaterialTheme.typography.body2)
            ChampLigne("web.connexion.totp", code) { code = it }
        }
        etat.erreur?.let { Text(it, color = MaterialTheme.colors.error) }
        BoutonConnexion(etat.enCours) { onConnecter(email, motDePasse, code) }
        if (etat.totpDemande)
            BoutonTexte(translate("web.connexion.autreCompte"), !etat.enCours, onClick = onAutreCompte)
        val ouvrir = rememberOuvrirAdresse()
        BoutonsConnexionExterne(fournisseurs, !etat.enCours) { ouvrir(FournisseursIdentite.adresseDebut(site, it)) }
        BoutonTexte(translate("web.inscription.lien"), !etat.enCours, onClick = onInscription)
        LiensLegaux(site)
        Text(translate("web.connexion.auteur"), style = MaterialTheme.typography.caption)
    }
}

/** Textes et liens du formulaire de la page, dans la langue de l'application. */
private fun etatDuFormulaire(
        etat: EtatSessionWeb.Connexion,
        site: String,
        fournisseurs: List<String>,
        actualites: List<ActualiteConnexion>
): EtatFormulaireConnexion {
    // « Continuer avec Google / Apple » : la page part chez le fournisseur et revient avec un ticket.
    fun adresse(f: String) = if (f in fournisseurs) FournisseursIdentite.adresseDebut(site, f) else ""
    val langue = LocalizationManager.currentLocale
    return EtatFormulaireConnexion(
            langue = langue,
            titre = translate("web.connexion.titre"),
            intro = translate("web.connexion.intro"),
            info = etat.info,
            libelleEmail = translate("sync.connexion.email"),
            libelleMotDePasse = translate("commun.motDePasse"),
            libelleVoir = translate("web.connexion.voir"),
            introTotp = translate("web.connexion.totpIntro"),
            libelleTotp = translate("web.connexion.totp"),
            totpDemande = etat.totpDemande,
            erreur = etat.erreur,
            enCours = etat.enCours,
            libelleConnexion =
                    translate(if (etat.enCours) "web.connexion.enCours" else "commun.seConnecter"),
            libelleAutreCompte = translate("web.connexion.autreCompte"),
            sansCompte = translate("web.connexion.sansCompte"),
            libelleInscription = translate("web.inscription.lien"),
            libelleConditions = translate("legal.cgu"),
            adresseConditions = PagesLegales.conditions(site, langue),
            libelleConfidentialite = translate("legal.confidentialite"),
            adresseConfidentialite = PagesLegales.confidentialite(site, langue),
            titreRessources = translate("web.connexion.ressources"),
            libelleGuide = translate("legal.guide"),
            adresseGuide = PagesLegales.guide(site, langue),
            libelleGuideEnLigne = translate("legal.guideEnLigne"),
            adresseGuideEnLigne = PagesLegales.GUIDE_EN_LIGNE,
            libelleTelecharger = translate("legal.telecharger"),
            adresseTelecharger = PagesLegales.telechargement(site),
            libelleOu = translate("externe.ou"),
            libelleGoogle = translate("externe.continuerAvec", "Google"),
            adresseGoogle = adresse(FournisseursIdentite.GOOGLE),
            libelleApple = translate("externe.continuerAvec", "Apple"),
            adresseApple = adresse(FournisseursIdentite.APPLE),
            libelleAccesPublic = translate("tp.visite.lien"),
            adresseAccesPublic = ANCRE_ACCES_PUBLIC.removeSuffix("="),
            libelleExamen = translate("epreuve.titre"),
            adresseExamen = ANCRE_EXAMEN,
            auteur = translate("web.connexion.auteur"),
            gratuit = translate("web.connexion.gratuit"),
            libelleMotDePasseOublie = translate("compte.motDePasseOublie"),
            adresseMotDePasseOublie = PagesLegales.motDePasseOublie(site),
            libelleCours = translate("legal.cours"),
            adresseCours = PagesLegales.COURS_VETBRAIN,
            titreActualites = translate("web.connexion.actualites"),
            actualites = actualites
    )
}

@Composable
private fun BoutonConnexion(enCours: Boolean, onClick: () -> Unit) =
        Button(onClick = onClick, enabled = !enCours, modifier = Modifier.fillMaxWidth()) {
            Text(translate(if (enCours) "web.connexion.enCours" else "commun.seConnecter"))
        }

/** Retour d'une connexion par Google ou Apple : attente, code de double authentification ou inscription. */
@Composable
private fun ConnexionExterneWebView(etat: EtatSessionWeb.ConnexionExterne, site: String, session: SessionWebViewModel) {
    var code by remember(etat.totpDemande) { mutableStateOf("") }
    CarteCentreeWeb {
        val inscription = etat.inscription
        EnTeteWeb(translate(if (inscription != null) "externe.inscription.titre" else "web.connexion.titre"))
        when {
            inscription != null -> FormulaireInscriptionExterne(
                    inscription.fournisseur, inscription.email, inscription.nomPropose, site, etat.enCours
            ) { session.terminerConnexionExterne(inscription = it) }
            etat.totpDemande -> {
                Text(translate("web.connexion.totpIntro"), style = MaterialTheme.typography.body2)
                ChampLigne("web.connexion.totp", code) { code = it }
                BoutonConnexion(etat.enCours) { session.terminerConnexionExterne(codeTotp = code) }
            }
            else -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = VetNutriColors.Primary)
            }
        }
        etat.erreur?.let { Text(it, color = MaterialTheme.colors.error) }
        BoutonTexte(translate("general.cancel"), !etat.enCours, onClick = session::annulerConnexionExterne)
    }
}

/** Création d'un compte : case des conditions d'utilisation obligatoire, jamais cochée d'avance. */
@Composable
private fun InscriptionWebView(
        etat: EtatSessionWeb.Inscription,
        site: String,
        onInscrire: (String, String, String, String, String, String, Boolean, String) -> Unit,
        onRetour: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var motDePasse by remember { mutableStateOf("") }
    var nom by remember { mutableStateOf("") }
    var profession by remember { mutableStateOf(TypeCompte.TOUS.first()) }
    var numeroOrdre by remember { mutableStateOf("") }
    var cle by remember { mutableStateOf("") }
    var ecole by remember { mutableStateOf("") }
    var accepte by remember { mutableStateOf(false) }
    CarteCentreeWeb {
        EnTeteWeb(translate("web.inscription.titre"))
        Text(translate("web.inscription.intro"), style = MaterialTheme.typography.caption)
        ChampLigne("sync.connexion.email", email, clavier = KeyboardType.Email) { email = it }
        ChampMotDePasse(motDePasse, "commun.motDePasse") { motDePasse = it }
        ChampLigne("web.inscription.nom", nom) { nom = it }
        Text(translate("web.inscription.profession"), style = MaterialTheme.typography.caption)
        Column { ChoixUnique(TypeCompte.TOUS, profession, "web.inscription.profession") { profession = it } }
        // Un enseignant déclare son établissement dès l'inscription
        if (profession == TypeCompte.ENSEIGNANT) {
            ChampLigne("profil.ecole.obligatoire", ecole, 200) { ecole = it }
        }
        ChampLigne("web.inscription.numeroOrdre", numeroOrdre) { numeroOrdre = it }
        ChampLigne("web.inscription.cle", cle) { cle = it }
        LigneACocher(translate("web.inscription.case", VERSION_CONDITIONS), accepte, { accepte = it })
        LiensLegaux(site)
        etat.erreur?.let { Text(it, color = MaterialTheme.colors.error) }
        Button(
                onClick = { onInscrire(email, motDePasse, nom, profession, numeroOrdre, cle, accepte, ecole) },
                enabled = !etat.enCours && accepte,
                modifier = Modifier.fillMaxWidth()
        ) { Text(translate(if (etat.enCours) "web.inscription.enCours" else "web.inscription.envoyer")) }
        BoutonTexte(translate("web.inscription.retour"), !etat.enCours, onClick = onRetour)
    }
}

/** Espaces du compte connecté ; sans espace, ce que le compte attend encore. */
@Composable
private fun ChoixEspaceWebView(
        etat: EtatSessionWeb.ChoixEspace,
        onChoisir: (EspaceApi) -> Unit,
        onDeconnecter: () -> Unit
) {
    CarteCentreeWeb {
        // Compte qui attend encore (adresse à confirmer, validation) : le dire, plutôt que « aucun espace ».
        val sansEspace = etat.profil.workspaces.isEmpty()
        val cleAttente = cleCompteEnAttente(etat.profil.status ?: etat.profil.user.status)
        val enAttente = sansEspace && cleAttente == "compte.attente.validation"
        Text(
                translate(if (enAttente) "web.espaces.attente.titre" else "web.espace.choisir"),
                style = MaterialTheme.typography.h6
        )
        Text(etat.profil.user.displayName ?: etat.profil.user.email, style = MaterialTheme.typography.caption)
        if (sansEspace) Text(translate(cleAttente ?: "web.espace.aucun"))
        etat.profil.workspaces.forEach { espace ->
            Card(
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !etat.enCours) { onChoisir(espace) },
                    elevation = 1.dp
            ) {
                Column(Modifier.padding(AppSizes.paddingMedium)) {
                    Text(nomEspace(espace), style = MaterialTheme.typography.subtitle1)
                    Text(detailsEspace(espace), style = MaterialTheme.typography.caption)
                    espace.closingAt?.let {
                        Text(
                                translate("membres.fermeture.avis", dateHeureIsoLisible(it)),
                                style = MaterialTheme.typography.caption, color = MaterialTheme.colors.error
                        )
                    }
                }
            }
        }
        if (etat.enCours) {
            Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = VetNutriColors.Primary)
                Text(translate("web.espace.lecture"))
            }
        }
        etat.erreur?.let { Text(it, color = MaterialTheme.colors.error) }
        BoutonTexte(translate("sync.connexion.deconnecter"), onClick = onDeconnecter)
    }
}

/** L'application commune sur l'espace ouvert, avec les actions du compte et le rappel des conditions. */
@Composable
private fun EspaceWebView(
        conteneur: ConteneurWeb,
        etat: EtatSessionWeb.EspaceOuvert,
        session: SessionWebViewModel,
        outilDocuments: ((ConteneurWeb) -> OutilDocuments)?
) {
    // Un conteneur par espace ouvert : changer d'espace repart d'une application neuve.
    key(etat.espace.id) {
        val scope = rememberCoroutineScope()
        val application = remember { conteneur.application(etat.profil, etat.espace, scope) }
        val changerEspace: (() -> Unit)? =
                if (etat.profil.workspaces.size > 1) session::changerEspace else null
        val compte: @Composable () -> Unit = {
            CompteWebSection(
                    etat = etat,
                    site = conteneur.api.origine,
                    onActualiser = { session.actualiser() },
                    onChangerEspace = changerEspace,
                    onDeconnecter = session::deconnecter,
                    onCompteSupprime = session::compteSupprime
            )
        }
        // Espace, actualisation et déconnexion : bouton de compte de la page principale
        // (discret), et section « Compte » de Paramètres.
        val arriveeCas by session.arriveeCas.collectAsState()
        val actions = ActionsCompteEnLigne(
                compte = etat.profil.user.displayName ?: etat.profil.user.email,
                espace = "${nomEspace(etat.espace)} · ${detailsEspace(etat.espace)}",
                onActualiser = { session.actualiser() },
                onChangerEspace = changerEspace,
                onDeconnecter = session::deconnecter,
                onOuvrirCasDansEspace = session::ouvrirCasDansEspace,
                arriveeCas = arriveeCas,
                onArriveePrise = { session.arriveePrise() },
                retirerFicheDeDepart = { session.retirerFicheDeDepart(it) }
        )
        val options = remember(actions.compte, actions.espace, etat.profil.workspaces.size, arriveeCas) {
            OptionsApplication(
                    enLigne = true, compteEnLigne = compte, actionsCompte = actions, site = conteneur.api.origine
            )
        }
        val outil = remember { outilDocuments?.invoke(conteneur) }
        CompositionLocalProvider(LocalOutilDocuments provides outil) {
            Box(Modifier.fillMaxSize()) { AppPrincipale(application, options) }
        }
        // Conditions d'utilisation pas encore acceptées dans leur version publiée.
        val rappel by session.rappelConditions.collectAsState()
        if (rappel) {
            RappelConditionsWeb(conteneur.api.origine, session::accepterConditions, session::reporterConditions)
        }
    }
}

/** Demande d'accepter la version publiée des conditions, à la première ouverture ; « Plus tard » la reporte. */
@Composable
private fun RappelConditionsWeb(site: String, onAccepter: () -> Unit, onPlusTard: () -> Unit) {
    var accepte by remember { mutableStateOf(false) }
    DialogueFormulaire(
            titre = translate("web.conditions.titre"), confirmer = translate("commun.accepter"),
            actif = accepte, onFermer = onPlusTard, onConfirmer = onAccepter,
            annuler = translate("commun.plusTard")
    ) {
        Text(translate("web.conditions.texte", VERSION_CONDITIONS))
        LiensLegaux(site)
        LigneACocher(translate("compte.conditions.case", VERSION_CONDITIONS), accepte, { accepte = it })
    }
}

/** Section « Compte » de Paramètres (version web) : compte, espace et rôle, changement d'espace, déconnexion. */
@Composable
private fun CompteWebSection(
        etat: EtatSessionWeb.EspaceOuvert,
        site: String,
        onActualiser: () -> Unit,
        onChangerEspace: (() -> Unit)?,
        onDeconnecter: () -> Unit,
        onCompteSupprime: () -> Unit
) {
    Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Text(translate("web.compte.titre"), style = MaterialTheme.typography.h6)
        Text(etat.profil.user.displayName?.let { "$it · ${etat.profil.user.email}" } ?: etat.profil.user.email)
        val espace = "${nomEspace(etat.espace)} (${detailsEspace(etat.espace)})"
        Text("${translate("web.compte.espace")}${deuxPoints()} $espace")
        Text(translate("web.compte.intro"), style = MaterialTheme.typography.caption)
        Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            BoutonContour(translate("commun.actualiser"), onClick = onActualiser)
            onChangerEspace?.let { BoutonContour(translate("web.espace.changer"), onClick = it) }
            Button(onClick = onDeconnecter) { Text(translate("sync.connexion.deconnecter")) }
        }
        val synchronisation = LocalSynchronisation.current
        SectionMonCompte(synchronisation, site, onCompteSupprime = { onCompteSupprime() })
        SectionRechercheAnonymisee(synchronisation)
    }
}

