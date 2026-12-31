package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import fr.vetbrain.vetnutri_mp.Cas.ArriveeCas
import fr.vetbrain.vetnutri_mp.Cas.DeplacementFiche
import fr.vetbrain.vetnutri_mp.Compte.PagesLegales
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.View.ConnexionExterneApplication
import fr.vetbrain.vetnutri_mp.View.DialogueMessagesSite
import fr.vetbrain.vetnutri_mp.View.LienMotDePasseOublie
import fr.vetbrain.vetnutri_mp.View.PropositionMiseAJour
import fr.vetbrain.vetnutri_mp.ViewModel.SyncViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel

/**
 * Compte de la version web, pour [BoutonCompte] : la session y est tenue par la page
 * (`SessionWebViewModel`), pas par [SynchronisationService].
 */
data class ActionsCompteEnLigne(
    val compte: String,
    /** Espace ouvert, avec son type et le rôle du compte. */
    val espace: String,
    val onActualiser: () -> Unit,
    /** null : le compte n'a qu'un espace. */
    val onChangerEspace: (() -> Unit)?,
    val onDeconnecter: () -> Unit,
    /**
     * Ouvre un autre espace puis le cas [casId] (espace des cas reçus choisi par le compte), ou y
     * déplace son duplicata ([deplacement]).
     */
    val onOuvrirCasDansEspace: ((espaceId: String, casId: String, deplacement: DeplacementFiche?) -> Unit)? = null,
    /** Cas à ouvrir (ou duplicata à importer) dès l'arrivée dans l'espace ; [onArriveePrise] l'oublie. */
    val arriveeCas: ArriveeCas? = null,
    val onArriveePrise: () -> Unit = {},
    /** Retire la fiche de départ d'un déplacement ; null si c'est fait, sinon la raison. */
    val retirerFicheDeDepart: (suspend (DeplacementFiche) -> String?)? = null
)

/**
 * Accès discret au compte dans la barre du haut de la page principale : une icône (pleine et en couleur quand une
 * session est ouverte) qui ouvre une petite fenêtre — connexion au serveur (vetnutri.fr par défaut) ou, connecté,
 * espace, synchronisation et déconnexion. Les réglages complets restent dans Paramètres ([onOuvrirParametres]).
 * Session ouverte : la fenêtre mène aussi au message pour les administrateurs du site (idée, bug).
 */
@Composable
fun BoutonCompte(
    synchronisation: SynchronisationService?,
    enLigne: ActionsCompteEnLigne?,
    onOuvrirParametres: () -> Unit
) {
    if (synchronisation == null && enLigne == null) return
    var ouvert by remember { mutableStateOf(false) }
    val etat = synchronisation?.etat?.collectAsState()?.value
    val connecte = enLigne != null || etat?.sessionOuverte == true
    val infobulle = when {
        enLigne != null -> translate("compte.rapide.connecte", enLigne.compte)
        connecte -> translate("compte.rapide.connecte", etat?.compte?.nom ?: etat?.compte?.email.orEmpty())
        else -> translate("commun.seConnecter")
    }
    IconButtonWithTooltip(
        imageVector = if (connecte) Icons.Filled.AccountCircle else Icons.Outlined.AccountCircle,
        contentDescription = infobulle,
        tooltip = infobulle,
        onClick = { ouvert = true },
        tint = if (connecte) VetNutriColors.Primary else MaterialTheme.colors.onSurface.copy(alpha = 0.55f)
    )
    var ecriture by remember { mutableStateOf(false) }
    if (ecriture && synchronisation != null) DialogueMessagesSite(synchronisation) { ecriture = false }
    if (!ouvert) return
    val fermer = { ouvert = false }
    val ecrire = {
        fermer()
        ecriture = true
    }
    val parametres = {
        fermer()
        onOuvrirParametres()
    }
    when {
        enLigne != null ->
            DialogueCompteEnLigne(enLigne, fermer, parametres, ecrire.takeIf { synchronisation != null })
        synchronisation != null -> DialogueCompteApplication(synchronisation, fermer, parametres, ecrire)
    }
}

@Composable
private fun DialogueCompteEnLigne(
    actions: ActionsCompteEnLigne, onFermer: () -> Unit, onParametres: () -> Unit, onEcrire: (() -> Unit)?
) {
    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text(actions.compte) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                Text(actions.espace, style = MaterialTheme.typography.body2)
                BoutonTexte(translate("commun.actualiser")) {
                    onFermer()
                    actions.onActualiser()
                }
                actions.onChangerEspace?.let { changer ->
                    BoutonTexte(translate("web.espace.changer")) {
                        onFermer()
                        changer()
                    }
                }
                onEcrire?.let { BoutonTexte(translate("message.titre"), onClick = it) }
                BoutonTexte(translate("compte.rapide.parametres"), onClick = onParametres)
            }
        },
        confirmButton = {
            BoutonTexte(translate("sync.connexion.deconnecter")) {
                onFermer()
                actions.onDeconnecter()
            }
        },
        dismissButton = { BoutonTexte(translate("general.close"), onClick = onFermer) }
    )
}

@Composable
private fun DialogueCompteApplication(
    service: SynchronisationService, onFermer: () -> Unit, onParametres: () -> Unit, onEcrire: () -> Unit
) {
    val viewModel = rememberViewModel(service) { SyncViewModel(service) }
    val etat by viewModel.etat.collectAsState()
    val ecran by viewModel.ecran.collectAsState()
    val uri = LocalUriHandler.current
    var email by remember(etat.compte?.email) { mutableStateOf(etat.compte?.email.orEmpty()) }
    var motDePasse by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val serveur = etat.adresseServeur ?: PagesLegales.SITE_PAR_DEFAUT
    val adresse = serveur.removePrefix("https://")
    val petit = MaterialTheme.typography.caption
    val courant = MaterialTheme.typography.body2
    AppAlertDialog(
        onDismissRequest = onFermer,
        title = { Text(translate(if (etat.sessionOuverte) "compte.rapide.titre" else "sync.connexion.titre")) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                AttenteLigne(ecran.actionEnCours || etat.enCours)
                if (etat.sessionOuverte) {
                    Text(etat.compte?.nom ?: etat.compte?.email.orEmpty(), fontWeight = FontWeight.Bold)
                    Text(adresse, style = petit)
                    val espace = etat.espace?.let { translate("compte.rapide.espace", it.name) }
                    Text(espace ?: translate("compte.rapide.sansEspace"), style = courant)
                    if (etat.actif) {
                        BoutonTexte(translate("compte.rapide.synchroniser"), !etat.enCours) { viewModel.synchroniser() }
                    }
                    PropositionMiseAJour(etat)
                    BoutonTexte(translate("message.titre"), onClick = onEcrire)
                } else {
                    Text(translate("compte.rapide.aide", adresse), style = petit)
                    if (etat.reconnexionRequise) TexteErreur(translate("sync.connexion.reconnexion"))
                    ConnexionExterneApplication(viewModel, serveur, enabled = !ecran.actionEnCours)
                    ChampsConnexion(
                        email, { email = it },
                        motDePasse, { motDePasse = it },
                        code, { saisi: String -> code = saisi }.takeIf { ecran.codeRequis }
                    )
                    LienMotDePasseOublie(serveur)
                    BoutonTexte(translate("compte.rapide.creer")) { uri.openUri(serveur) }
                }
                MessagesEcran(ecran.message, ecran.erreur)
                BoutonTexte(translate("compte.rapide.parametres"), onClick = onParametres)
            }
        },
        confirmButton = {
            if (etat.sessionOuverte) {
                BoutonTexte(translate("sync.connexion.deconnecter"), !ecran.actionEnCours) { viewModel.deconnecter() }
            } else {
                BoutonPrincipal(
                    translate("commun.seConnecter"),
                    enabled = email.isNotBlank() && motDePasse.isNotEmpty() && !ecran.actionEnCours
                ) { viewModel.connecter(email, motDePasse, code) }
            }
        },
        dismissButton = { BoutonTexte(translate("general.close"), onClick = onFermer) }
    )
}

/** Champs d'une connexion au serveur ; celui du code (double authentification) n'apparaît qu'avec [onCode]. */
@Composable
fun ChampsConnexion(
    email: String,
    onEmail: (String) -> Unit,
    motDePasse: String,
    onMotDePasse: (String) -> Unit,
    code: String,
    onCode: ((String) -> Unit)?
) {
    ChampLigne("sync.connexion.email", email, clavier = KeyboardType.Email, onChange = onEmail)
    ChampMotDePasse(motDePasse, "commun.motDePasse", onChange = onMotDePasse)
    if (onCode != null) {
        ChampLigne(
            "sync.connexion.code", code, clavier = KeyboardType.Ascii, majuscules = KeyboardCapitalization.Characters
        ) { onCode(SyncViewModel.normaliserCodeDoubleAuthentification(it)) }
    }
}
