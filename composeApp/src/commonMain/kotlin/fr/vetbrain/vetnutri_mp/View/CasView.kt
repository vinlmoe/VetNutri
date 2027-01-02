package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Tab
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Cas.BoiteDepot
import fr.vetbrain.vetnutri_mp.Cas.CasEnvoye
import fr.vetbrain.vetnutri_mp.Cas.EtatCas
import fr.vetbrain.vetnutri_mp.Cas.FiltreReception
import fr.vetbrain.vetnutri_mp.Cas.LienRecuParLAdresse
import fr.vetbrain.vetnutri_mp.Cas.UrgenceCas
import fr.vetbrain.vetnutri_mp.Cas.aDuNouveau
import fr.vetbrain.vetnutri_mp.Cas.filtres
import fr.vetbrain.vetnutri_mp.Cas.nomOuInconnu
import fr.vetbrain.vetnutri_mp.Cas.nouveautes
import fr.vetbrain.vetnutri_mp.Cas.recherches
import fr.vetbrain.vetnutri_mp.Components.AdaptiveTabRow
import fr.vetbrain.vetnutri_mp.Components.BoutonDeChoix
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.TopBar
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.rememberCopierTexte
import fr.vetbrain.vetnutri_mp.ViewModel.AccesPublicsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CasViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranCas

/** Au-delà de ce nombre de cas, une liste a un champ de recherche. */
private const val CAS_SANS_RECHERCHE = 5
internal const val ONGLET_MES_TD = 4
private const val ONGLET_ACCES_PUBLICS = 5

/**
 * Cas envoyés pour avis ou correction : cas reçus (ouverts par un lien, ou déposés dans une boîte
 * du compte), cas envoyés et boîtes de dépôt. Un cas s'ouvre dans la fiche animal habituelle
 * ([onOuvrir], avec son contenu), où se lisent et s'écrivent ses commentaires. [onDupliquer] :
 * importe le cas dans la base du compte (fiche ordinaire, modifiable).
 */
@Composable
fun CasView(
    viewModel: CasViewModel,
    onNavigateBack: () -> Unit,
    onSettings: () -> Unit,
    onOuvrir: (CasEnvoye) -> Unit,
    onDupliquer: (CasEnvoye) -> Unit,
    /** Duplicatas déjà dans la base : identifiant du cas → fiche ([fr.vetbrain.vetnutri_mp.Cas.duplicatasDesCas]). */
    duplicatas: Map<String, String> = emptyMap(),
    onOuvrirDuplicata: (animalId: String) -> Unit = {},
    /** Accès publics (TP, TD) : onglet montré à un compte qui peut en ouvrir. */
    accesPublicsViewModel: AccesPublicsViewModel? = null,
    /** Travaux dirigés copiés dans l'espace ouvert ; null : onglet absent. */
    mesTd: ActionsMesTd? = null
) {
    val ecran by viewModel.ecran.collectAsState()
    LaunchedEffect(viewModel) { viewModel.charger() }
    LaunchedEffect(accesPublicsViewModel) { accesPublicsViewModel?.charger() }
    Column(Modifier.fillMaxSize()) {
        TopBar(title = translate("cas.titre"), onBackClick = onNavigateBack, onSettingsClick = onSettings)
        if (ecran.chargement) LinearProgressIndicator(Modifier.fillMaxWidth(), color = VetNutriColors.Primary)
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSizes.paddingMedium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                Modifier.widthIn(max = 900.dp).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
            ) {
                ecran.erreur?.let { Text(it, color = VetNutriColors.Error) }
                ecran.message?.let { Text(it, color = VetNutriColors.Primary) }
                if (!ecran.disponible) Text(translate("cas.sansCompte"))
                else ListesDeCas(
                    ecran, viewModel, onOuvrir, onDupliquer, duplicatas, onOuvrirDuplicata, accesPublicsViewModel,
                    mesTd
                )
            }
        }
    }
}

@Composable
private fun ListesDeCas(
    ecran: EcranCas,
    viewModel: CasViewModel,
    onOuvrir: (CasEnvoye) -> Unit,
    onDupliquer: (CasEnvoye) -> Unit,
    duplicatas: Map<String, String>,
    onOuvrirDuplicata: (String) -> Unit,
    accesPublicsViewModel: AccesPublicsViewModel?,
    mesTd: ActionsMesTd?
) {
    val accesVisibles = accesPublicsViewModel?.ecran?.collectAsState()?.value?.visible == true
    // Onglet des accès publics disparu (autre compte) : retour au premier
    val onglet = if (ecran.onglet >= ONGLET_ACCES_PUBLICS && !accesVisibles) 0 else ecran.onglet
    var aSupprimer by remember { mutableStateOf<CasEnvoye?>(null) }
    val onglets = listOfNotNull(
        translate("cas.onglet.reception") to ecran.recus.nouveautes(),
        translate("cas.onglet.suivi") to ecran.envoyes.nouveautes(),
        translate("cas.onglet.boites") to 0,
        translate("cas.onglet.annuaire") to 0,
        translate("td.onglet") to 0,
        (translate("tp.onglet") to 0).takeIf { accesVisibles }
    )
    AdaptiveTabRow(selectedTabIndex = onglet, tabCount = onglets.size, minTabWidth = 150.dp) {
        onglets.forEachIndexed { i, (titre, nouveaux) ->
            Tab(selected = onglet == i, onClick = { viewModel.choisirOnglet(i) }, text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(titre)
                    if (nouveaux > 0) Pastille(nouveaux.toString(), VetNutriColors.Primary)
                }
            })
        }
    }
    when (onglet) {
        0 -> BoiteDeReception(ecran, viewModel, onOuvrir, onDupliquer, duplicatas, onOuvrirDuplicata) {
            aSupprimer = it
        }
        1 -> SuiviDesEnvois(ecran, viewModel, onOuvrir) { aSupprimer = it }
        2 -> BoitesDeDepot(ecran, viewModel)
        3 -> OngletAnnuaire(ecran, viewModel)
        ONGLET_MES_TD -> mesTd?.let { OngletMesTd(it) }
        else -> accesPublicsViewModel?.let { OngletAccesPublics(it) }
    }

    aSupprimer?.let { cas ->
        val action = translate(if (cas.mine) "general.delete" else "cas.retirerDeMaListe")
        ConfirmDialog(
            title = action,
            message = translate(
                when {
                    cas.mine -> "cas.supprimer.confirmer"
                    // Adressé ou déposé : le destinataire n'a pas de lien pour le rouvrir
                    cas.addressed || cas.dropbox != null -> "cas.retirerDeMaListe.confirmer.sansLien"
                    else -> "cas.retirerDeMaListe.confirmer"
                },
                cas.title
            ),
            onConfirm = {
                viewModel.supprimer(cas)
                aSupprimer = null
            },
            onDismiss = { aSupprimer = null },
            confirmText = action
        )
    }
}

@Composable
private fun Pastille(texte: String, couleur: Color) {
    Text(
        texte, color = Color.White, style = MaterialTheme.typography.caption, fontWeight = FontWeight.Medium,
        maxLines = 1,
        modifier = Modifier.background(couleur, RoundedCornerShape(10.dp)).padding(horizontal = 7.dp, vertical = 1.dp)
    )
}

/** Action d'une carte ; [cle] : son libellé. */
@Composable
private fun ActionCas(cle: String, enabled: Boolean = true, couleur: Color = Color.Unspecified, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) { Text(translate(cle), color = couleur) }
}

/** Cas reçus : lien à ouvrir, puis les cas par état (à traiter, en cours, avis rendus), le plus récent d'abord. */
@Composable
private fun BoiteDeReception(
    ecran: EcranCas,
    viewModel: CasViewModel,
    onOuvrir: (CasEnvoye) -> Unit,
    onDupliquer: (CasEnvoye) -> Unit,
    duplicatas: Map<String, String>,
    onOuvrirDuplicata: (String) -> Unit,
    onRetirer: (CasEnvoye) -> Unit
) {
    // Lien arrivé par l'adresse de la page (retiré de l'adresse à l'ouverture) : proposé une fois
    var lien by remember { mutableStateOf(LienRecuParLAdresse.prendre().orEmpty()) }
    var aRendre by remember { mutableStateOf<CasEnvoye?>(null) }
    Text(translate("cas.aide"), style = MaterialTheme.typography.body2)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        ChampTexte(
            value = lien, onValueChange = { lien = it.take(500) }, singleLine = true,
            label = { Text(translate("cas.lien.coller")) }, modifier = Modifier.weight(1f)
        )
        BoutonPrincipal(
            translate("commun.ouvrir"),
            onClick = {
                viewModel.ouvrirLien(lien, onOuvrir)
                lien = ""
            },
            enabled = lien.isNotBlank() && !ecran.chargement
        )
    }
    if (ecran.recus.isEmpty()) {
        TexteDiscret(translate("cas.recus.aucun"), MaterialTheme.typography.body2)
        return
    }
    val nombres = remember(ecran.recus) { FiltreReception.entries.associateWith { ecran.recus.filtres(it).size } }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        nombres.forEach { (filtre, nombre) ->
            BoutonDeChoix("${translate(filtre.cle)} ($nombre)", ecran.filtre == filtre) {
                viewModel.choisirFiltre(filtre)
            }
        }
    }
    if (ecran.recus.size > CAS_SANS_RECHERCHE) ChampRecherche(
        ecran.recherche, viewModel::chercher, translate("cas.rechercher")
    )
    val montres = remember(ecran.recus, ecran.filtre, ecran.recherche) {
        ecran.recus.filtres(ecran.filtre, ecran.recherche)
    }
    if (montres.isEmpty()) TexteDiscret(translate("cas.filtre.vide"), MaterialTheme.typography.body2)
    aRendre?.let { cas ->
        ConfirmDialog(
            title = translate("cas.etat.rendre"),
            message = translate("cas.etat.rendre.confirmer", cas.title, nomOuInconnu(cas.sender?.displayName)),
            confirmText = translate("cas.etat.rendre.oui"),
            onConfirm = {
                viewModel.changerEtat(cas, EtatCas.AVIS_RENDU)
                aRendre = null
            },
            onDismiss = { aRendre = null }
        )
    }
    montres.forEach { cas ->
        key(cas.id) {
            val ouvrir: () -> Unit = { viewModel.ouvrir(cas, onOuvrir) }
            CarteCas(cas, ecran, onOuvrir = ouvrir.takeIf { cas.open }) {
                val duplicata = duplicatas[cas.id]
                if (cas.open) {
                    ActionCas("cas.ouvrirFiche", !ecran.chargement, onClick = ouvrir)
                    if (!cas.coauthor) EtapeSuivante(cas, !ecran.chargement, viewModel) { aRendre = cas }
                }
                // Le duplicata reste à soi, même d'un cas clos par son auteur : il s'ouvre encore
                if (duplicata != null) {
                    ActionCas("cas.ouvrirDuplicata") { onOuvrirDuplicata(duplicata) }
                    BoutonDeplacerDuplicata(cas, duplicata)
                } else if (cas.open && !cas.readOnly && !cas.coauthor) {
                    ActionCas("cas.dupliquer", !ecran.chargement) { viewModel.lireContenu(cas, onDupliquer) }
                }
                ActionCas("cas.retirerDeMaListe") { onRetirer(cas) }
            }
        }
    }
}

/**
 * Étape suivante d'un cas reçu, lue par son auteur. Un retour de référé n'attend pas d'avis : il se classe ;
 * un co-auteur suit le cas sans avis à rendre (non appelé).
 */
@Composable
private fun EtapeSuivante(cas: CasEnvoye, libre: Boolean, viewModel: CasViewModel, onRendre: () -> Unit) {
    when {
        cas.status == EtatCas.AVIS_RENDU ->
            ActionCas("cas.etat.reprendre", libre) { viewModel.changerEtat(cas, EtatCas.EN_COURS) }
        cas.replyTo != null -> ActionCas("cas.classer", libre) { viewModel.changerEtat(cas, EtatCas.AVIS_RENDU) }
        else -> {
            if (cas.status != EtatCas.EN_COURS) {
                ActionCas("cas.etat.commencer", libre) { viewModel.changerEtat(cas, EtatCas.EN_COURS) }
            }
            ActionCas("cas.etat.rendre", libre, onClick = onRendre)
        }
    }
}

/** Cas envoyés : pour chacun, qui l'a reçu, lu, et où en est son avis. */
@Composable
private fun SuiviDesEnvois(
    ecran: EcranCas,
    viewModel: CasViewModel,
    onOuvrir: (CasEnvoye) -> Unit,
    onSupprimer: (CasEnvoye) -> Unit
) {
    if (ecran.envoyes.isEmpty()) {
        TexteDiscret(translate("cas.envoyes.aucun"), MaterialTheme.typography.body2)
        return
    }
    var aClore by remember { mutableStateOf<CasEnvoye?>(null) }
    aClore?.let { cas ->
        ConfirmDialog(
            title = translate("cas.retirerLien"),
            message = translate("cas.retirerLien.confirmer", cas.title),
            confirmText = translate("cas.retirerLien"),
            onConfirm = {
                viewModel.retirerLien(cas)
                aClore = null
            },
            onDismiss = { aClore = null }
        )
    }
    if (ecran.envoyes.size > CAS_SANS_RECHERCHE) ChampRecherche(
        ecran.recherche, viewModel::chercher, translate("cas.rechercher")
    )
    val montres = remember(ecran.envoyes, ecran.recherche) { ecran.envoyes.recherches(ecran.recherche) }
    if (montres.isEmpty()) TexteDiscret(translate("cas.filtre.vide"), MaterialTheme.typography.body2)
    // Retours de référé reçus en réponse à ces cas
    val retours = remember(ecran.recus) { ecran.recus.filter { it.open }.groupBy { it.replyTo?.id } }
    montres.forEach { cas ->
        key(cas.id) {
            CarteCas(cas, ecran, onOuvrir = { viewModel.ouvrir(cas, onOuvrir) }) {
                ActionCas("cas.ouvrirFiche", !ecran.chargement) { viewModel.ouvrir(cas, onOuvrir) }
                retours[cas.id]?.forEach { retour ->
                    TextButton(onClick = { viewModel.ouvrir(retour, onOuvrir) }, enabled = !ecran.chargement) {
                        Text(
                            translate("cas.retourRecu", nomOuInconnu(retour.sender?.displayName)),
                            color = VetNutriColors.Primary
                        )
                    }
                }
                if (cas.open) ActionCas("cas.retirerLien") { aClore = cas }
                ActionCas("general.delete", couleur = VetNutriColors.Error) { onSupprimer(cas) }
            }
        }
    }
}

/** Une ligne par destinataire : reçu, lu, en cours, avis rendu. */
@Composable
private fun SuiviDestinataires(cas: CasEnvoye) {
    val destinataires = cas.recipients ?: return
    // Adresses saisies : envoyées, sans dire si elles avaient un compte
    cas.invitations.orEmpty().forEach {
        LigneSuivi(it.email, translate("cas.suivi.courriel", dateHeureIsoLisible(it.sentAt)), Color.Gray)
    }
    if (destinataires.isEmpty() && cas.invitations.isNullOrEmpty()) {
        TexteDiscret(translate("cas.suivi.personne"), MaterialTheme.typography.body2)
    }
    destinataires.forEach { d ->
        val (cle, date) = when {
            d.status == EtatCas.AVIS_RENDU -> "cas.suivi.rendu" to d.statusAt
            d.status == EtatCas.EN_COURS -> "cas.suivi.enCours" to d.statusAt
            d.seenAt != null -> "cas.suivi.lu" to d.seenAt
            else -> "cas.suivi.recu" to d.receivedAt
        }
        val avance = d.status == EtatCas.AVIS_RENDU || d.status == EtatCas.EN_COURS
        LigneSuivi(
            nomOuInconnu(d.displayName), translate(cle, dateHeureIsoLisible(date)),
            if (avance) VetNutriColors.Primary else Color.Gray, d.coauthor
        )
    }
}

@Composable
private fun LigneSuivi(nom: String, etat: String, couleur: Color, coauteur: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Text(nom, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium)
        if (coauteur) TexteDiscret(translate("cas.suivi.coauteur"))
        Text(etat, style = MaterialTheme.typography.body2, color = couleur)
    }
}

/** Copie [lien] et le dit : un lien de cas n'est montré qu'une fois. */
@Composable
internal fun BoutonCopierLien(lien: String) {
    val copier = rememberCopierTexte()
    var copie by remember(lien) { mutableStateOf(false) }
    OutlinedButton(
        onClick = {
            copier(lien)
            copie = true
        }
    ) { Text(translate(if (copie) "cas.lien.copie" else "cas.lien.copier")) }
}

/** Boîtes de dépôt du compte : liens permanents à donner (à ses étudiants) pour recevoir leurs cas. */
@Composable
private fun BoitesDeDepot(ecran: EcranCas, viewModel: CasViewModel) {
    var nom by remember { mutableStateOf("") }
    var aSupprimer by remember { mutableStateOf<BoiteDepot?>(null) }
    Text(translate("cas.depot.titre"), style = MaterialTheme.typography.h6)
    Text(translate("cas.depot.aide"), style = MaterialTheme.typography.body2)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        ChampTexte(
            value = nom, onValueChange = { nom = it.take(200) }, singleLine = true,
            label = { Text(translate("cas.depot.nom")) }, modifier = Modifier.weight(1f)
        )
        OutlinedButton(
            onClick = {
                viewModel.creerBoite(nom)
                nom = ""
            },
            enabled = nom.isNotBlank() && !ecran.chargement
        ) { Text(translate("cas.depot.creer")) }
    }
    ecran.boites.forEach { boite ->
        val lien = viewModel.lienDeLaBoite(boite)
        Card(modifier = Modifier.fillMaxWidth(), elevation = 1.dp) {
            Column(Modifier.padding(AppSizes.paddingMedium), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(boite.title, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Medium)
                val deposes = translate("cas.depot.deposes", boite.cases.toString())
                TexteDiscret("$deposes · ${dateHeureIsoLisible(boite.createdAt)}")
                SelectionContainer { Text(lien, style = MaterialTheme.typography.body2) }
                Row {
                    BoutonCopierLien(lien)
                    ActionCas("general.delete", couleur = VetNutriColors.Error) { aSupprimer = boite }
                }
            }
        }
    }
    aSupprimer?.let { boite ->
        ConfirmDialog(
            title = translate("cas.depot.supprimer"),
            message = translate("cas.depot.supprimer.confirmer", boite.title),
            onConfirm = {
                viewModel.supprimerBoite(boite)
                aSupprimer = null
            },
            onDismiss = { aSupprimer = null },
            confirmText = translate("general.delete")
        )
    }
}

/** Fiche figée, ou vivante et sa dernière mise à jour. */
internal fun natureDuCas(cas: CasEnvoye): String = when {
    !cas.live -> translate("cas.fige.court")
    cas.updatedAt != null -> translate("cas.vivant.majLe", dateHeureIsoLisible(cas.updatedAt))
    else -> translate("cas.vivant.court")
}

/** « De … » : l'auteur d'un cas reçu. */
internal fun auteurDuCas(cas: CasEnvoye): String = translate("cas.de", nomOuInconnu(cas.sender?.displayName))

/** Ce qui décrit un cas en une ligne : auteur ou lecteurs, date, nature, commentaires, état du lien. */
private fun resumeDuCas(cas: CasEnvoye): String = listOfNotNull(
    // Le suivi par destinataire dit déjà qui a lu : le compte global ne sert qu'aux envois par lien
    if (!cas.mine) auteurDuCas(cas)
    else cas.readers?.takeIf { cas.recipients.isNullOrEmpty() && cas.invitations.isNullOrEmpty() }
        ?.let { translate("cas.lecteurs", it.toString()) },
    dateHeureIsoLisible(cas.createdAt),
    cas.dropbox?.let { translate("cas.depot.dans", it) },
    cas.replyTo?.let { translate("cas.retour.sur", it.title) },
    translate(if (cas.viaEmail) "cas.adresse.courriel" else "cas.adresse")
        .takeIf { cas.addressed && cas.replyTo == null },
    natureDuCas(cas),
    translate("cas.commentaires", cas.comments.toString(), cas.openComments.toString())
        .takeIf { cas.open || cas.mine },
    when {
        cas.revoked && !cas.mine -> translate("cas.etat.closParAuteur")
        cas.revoked -> translate("cas.etat.retire")
        !cas.open -> translate("cas.etat.expire")
        else -> cas.expiresAt?.let { translate("cas.etat.jusquau", dateHeureIsoLisible(it)) }
    }
).joinToString(" · ")

/** Pastilles d'un cas : urgence, nature, nouveautés, état du suivi. Cas clos : ni urgence ni compteurs. */
@Composable
private fun PastillesDuCas(cas: CasEnvoye) {
    if (!cas.open && !cas.mine) Pastille(translate("cas.pastille.clos"), Color.Gray)
    if (cas.open) when (cas.urgency) {
        UrgenceCas.URGENT -> Pastille(translate(UrgenceCas.cle(UrgenceCas.URGENT)), VetNutriColors.Error)
        UrgenceCas.SOUS_48H -> Pastille(translate(UrgenceCas.cle(UrgenceCas.SOUS_48H)), VetNutriColors.Primary)
    }
    if (cas.replyTo != null) Pastille(translate("cas.retourDeRefere"), VetNutriColors.Primary)
    if (cas.coauthor) Pastille(translate("cas.pastille.coauteur"), VetNutriColors.Primary)
    if (cas.readOnly) Pastille(translate("cas.pastille.lectureSeule"), Color.Gray)
    if (cas.open) {
        if (cas.unread) Pastille(translate("cas.nouveau"), VetNutriColors.Primary)
        if (cas.newComments > 0) {
            Pastille(translate("cas.nouveauxCommentaires", cas.newComments.toString()), VetNutriColors.Primary)
        }
        if (cas.contentChanged) Pastille(translate("cas.misAJour"), VetNutriColors.Primary)
    }
    when (cas.status) {
        EtatCas.EN_COURS -> if (!cas.coauthor) Pastille(translate("cas.filtre.enCours"), Color.Gray)
        EtatCas.AVIS_RENDU ->
            Pastille(translate(if (cas.replyTo != null) "cas.classe" else "cas.etat.rendu"), Color.Gray)
    }
}

/** Carte d'un cas ; [onOuvrir] null : cas clos par son auteur, qui reste dans la liste sans rien à ouvrir. */
@Composable
private fun CarteCas(cas: CasEnvoye, ecran: EcranCas, onOuvrir: (() -> Unit)?, actions: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth()
            .clickable(enabled = onOuvrir != null && ecran.ouverture == null) { onOuvrir?.invoke() },
        elevation = 1.dp
    ) {
        Column(Modifier.padding(AppSizes.paddingMedium), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                cas.title, style = MaterialTheme.typography.subtitle1,
                fontWeight = if (cas.aDuNouveau) FontWeight.Bold else FontWeight.Medium
            )
            // Pastilles sous le titre, à la ligne si besoin : le titre garde toute la largeur
            FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 4.dp) { PastillesDuCas(cas) }
            TexteDiscret(resumeDuCas(cas))
            cas.message?.takeIf { it.isNotBlank() }
                ?.let { Text(it, style = MaterialTheme.typography.body2, maxLines = 2) }
            if (cas.mine) SuiviDestinataires(cas)
            if (ecran.ouverture == cas.id) {
                Text(
                    translate("cas.ouverture"), style = MaterialTheme.typography.caption,
                    color = VetNutriColors.Primary
                )
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = VetNutriColors.Primary)
            }
            // Actions à la ligne sur un écran étroit
            FlowRow { actions() }
        }
    }
}

/**
 * Déplacement du duplicata d'un cas reçu vers un autre espace du compte (version web : fourni par
 * `AppNavHost` quand le compte a un autre espace où écrire ; null ailleurs, bouton masqué).
 */
val LocalDeplacerDuplicata = staticCompositionLocalOf<((cas: CasEnvoye, animalId: String) -> Unit)?> { null }

@Composable
private fun BoutonDeplacerDuplicata(cas: CasEnvoye, animalId: String) {
    val deplacer = LocalDeplacerDuplicata.current ?: return
    ActionCas("cas.deplacer") { deplacer(cas, animalId) }
}
