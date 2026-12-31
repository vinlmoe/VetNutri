package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AttenteLigne
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonListe
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.MessagesEcran
import fr.vetbrain.vetnutri_mp.Components.RangeeDefilante
import fr.vetbrain.vetnutri_mp.Components.TexteErreur
import fr.vetbrain.vetnutri_mp.Components.TitrePartie
import fr.vetbrain.vetnutri_mp.Compte.CleInvitation
import fr.vetbrain.vetnutri_mp.Compte.EtatInvitation
import fr.vetbrain.vetnutri_mp.Compte.MembreEspace
import fr.vetbrain.vetnutri_mp.Compte.RoleEspace
import fr.vetbrain.vetnutri_mp.Compte.TypeOrganisation
import fr.vetbrain.vetnutri_mp.ExcelPlatform.openCsvFileForImport
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.Sync.EtatSynchronisation
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.ViewModel.EcranMembresEspace
import fr.vetbrain.vetnutri_mp.ViewModel.MembresEspaceViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SectionEspace
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import fr.vetbrain.vetnutri_mp.exportJsonToFile

private fun libelleRole(role: String, typeEspace: String): String = translate(RoleEspace.cleLibelle(role, typeEspace))

/** Type de l'espace et rôle qu'y tient le compte. */
private fun typeEtRole(espace: EspaceApi): String = listOfNotNull(
        translate("organisation.type.${espace.type}"),
        espace.role?.let { translate("membres.monRole", libelleRole(it, espace.type)) }
).joinToString(" · ")

/** ViewModel des espaces du compte ouvert, recréé quand le compte change ; [ecran] : un par écran. */
@Composable
private fun rememberMembresEspace(
        synchronisation: SynchronisationService, etat: EtatSynchronisation, ecran: String
): MembresEspaceViewModel {
    val viewModel = rememberViewModel(synchronisation, etat.sessionOuverte, etat.compte?.id, ecran) {
        MembresEspaceViewModel(
                { synchronisation.membres() }, { synchronisation.rechargerEspaces() }, enregistrer = ::exportJsonToFile
        )
    }
    LaunchedEffect(viewModel) { viewModel.charger() }
    return viewModel
}

/**
 * « Mon compte » : espaces partagés du compte (clinique, établissement d'enseignement) et, pour
 * chacun, sa gestion ([GestionEspace]) ; « Rejoindre une organisation » avec une clé reçue.
 */
@Composable
fun SectionMembresEspaces(synchronisation: SynchronisationService) {
    val etatSync by synchronisation.etat.collectAsState()
    val viewModel = rememberMembresEspace(synchronisation, etatSync, "section")
    val ecran by viewModel.ecran.collectAsState()

    val espaces = ecran.espaces ?: return
    if (espaces.isNotEmpty()) {
        TitrePartie("membres.titre")
        Text(translate("membres.aide"), style = MaterialTheme.typography.body2)
    }
    espaces.forEach { espace ->
        Card(elevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                    Modifier.fillMaxWidth().padding(AppSizes.paddingSmall),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(espace.name, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Bold)
                    Text(typeEtRole(espace), style = MaterialTheme.typography.caption)
                }
                BoutonContour(
                        translate(if (espace.role == RoleEspace.RESPONSABLE) "membres.gerer" else "commun.voir"),
                        !ecran.chargement
                ) { viewModel.ouvrir(espace) }
            }
        }
    }
    FormulaireRejoindre(ecran, viewModel)
    ecran.espace?.let { DialogueMembres(it, ecran, viewModel, etatSync.compte?.id, etatSync.espace?.id) }
}

/**
 * Section Organisation, en pleine page : les cliniques et écoles du compte ([types]), une à la fois
 * (choix en tête quand il y en a plusieurs), avec leur gestion ([GestionEspace]).
 */
@Composable
fun OrganisationsEnPage(
        synchronisation: SynchronisationService, types: Collection<String>, modifier: Modifier = Modifier
) {
    val etatSync by synchronisation.etat.collectAsState()
    val viewModel = rememberMembresEspace(synchronisation, etatSync, "page")
    val ecran by viewModel.ecran.collectAsState()
    val espaces = ecran.espaces?.filter { it.type in types }
    // La première organisation s'ouvre d'elle-même ; après un départ, la suivante
    LaunchedEffect(espaces?.map { it.id }, ecran.espace?.id) {
        if (ecran.espace == null) espaces?.firstOrNull()?.let { viewModel.ouvrir(it) }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        when {
            espaces == null -> AttenteLigne(ecran.chargement)
            espaces.isEmpty() -> {
                ecran.erreur?.let { TexteErreur(it) }
                Text(translate("organisation.section.aucune"), style = MaterialTheme.typography.body2)
            }
            else -> {
                if (espaces.size > 1) {
                    RangeeDefilante {
                        espaces.forEach { espace ->
                            val choisi = ecran.espace?.id == espace.id
                            val fond = if (choisi) VetNutriColors.Primary.copy(alpha = 0.12f) else Color.Transparent
                            val texte = if (choisi) VetNutriColors.Primary else MaterialTheme.colors.onSurface
                            OutlinedButton(
                                    onClick = { if (!choisi) viewModel.ouvrir(espace) },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                            backgroundColor = fond, contentColor = texte
                                    )
                            ) { Text(espace.name, fontWeight = if (choisi) FontWeight.Bold else FontWeight.Normal) }
                        }
                    }
                }
                ecran.espace?.let { espace ->
                    Text(espace.name, style = MaterialTheme.typography.h6)
                    Text(typeEtRole(espace), style = MaterialTheme.typography.caption)
                    GestionEspace(espace, ecran, viewModel, etatSync.compte?.id, etatSync.espace?.id)
                }
            }
        }
    }
}

@Composable
private fun DialogueMembres(
        espace: EspaceApi,
        ecran: EcranMembresEspace,
        viewModel: MembresEspaceViewModel,
        monId: String?,
        espaceUtiliseId: String?
) {
    DialogueAdaptatif(
            titre = translate("membres.dialogue.titre", espace.name),
            onDismiss = viewModel::fermer,
            boutons = { BoutonTexte(translate("general.close"), onClick = viewModel::fermer) }
    ) { GestionEspace(espace, ecran, viewModel, monId, espaceUtiliseId) }
}

/**
 * Gestion d'un espace partagé, en sections ([SectionEspace]) pour un responsable : vue d'ensemble,
 * membres et rôles, clés d'invitation, étudiants inscrits (école), nom et en-tête des documents,
 * journal. Un autre membre voit la liste des membres. Tous peuvent quitter l'espace (section des
 * membres). Dans la fenêtre de « Mon compte » et dans la section Organisation, en pleine page.
 */
@Composable
fun GestionEspace(
        espace: EspaceApi,
        ecran: EcranMembresEspace,
        viewModel: MembresEspaceViewModel,
        monId: String?,
        espaceUtiliseId: String?,
        modifier: Modifier = Modifier
) {
    Column(
            modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        AttenteLigne(ecran.chargement)
        val sections = ecran.sections
        if (sections.size > 1) {
            FiltreStatut(sections.map { it.cle }, ecran.section.cle, "membres.section") { cle ->
                sections.firstOrNull { it.cle == cle }?.let { viewModel.choisirSection(it) }
            }
        }
        // Dans le dialogue du mot de passe, l'erreur s'affiche là-bas
        MessagesEcran(ecran.message, ecran.erreur.takeIf { ecran.actionProtegee == null })
        AvisFermeture(espace, ecran, viewModel)
        when (ecran.section) {
            SectionEspace.APERCU -> SectionApercu(espace, ecran, viewModel)
            SectionEspace.MEMBRES -> SectionMembres(espace, ecran, viewModel, monId, espaceUtiliseId)
            SectionEspace.INVITATIONS -> SectionInvitations(espace, ecran, viewModel)
            SectionEspace.ETUDIANTS -> SectionEtudiants(espace, ecran, viewModel)
            SectionEspace.IDENTITE -> SectionIdentite(espace, ecran, viewModel)
            SectionEspace.SECURITE -> SectionSecurite(espace, ecran, viewModel, monId, espaceUtiliseId)
            SectionEspace.JOURNAL -> SectionJournal(espace, ecran, viewModel)
        }
    }
}

/** Nombres de l'espace, et conseil quand un seul responsable le gère. */
@Composable
private fun SectionApercu(espace: EspaceApi, ecran: EcranMembresEspace, viewModel: MembresEspaceViewModel) {
    val apercu = ecran.apercu ?: return
    val ecole = espace.type == TypeOrganisation.ENSEIGNEMENT
    if (apercu.responsableUnique) {
        Card(Modifier.fillMaxWidth(), elevation = 0.dp, border = BorderStroke(1.dp, VetNutriColors.Primary)) {
            Column(Modifier.padding(AppSizes.paddingSmall)) {
                Text(translate("membres.apercu.responsableUnique"), style = MaterialTheme.typography.body2)
                BoutonTexte(translate("membres.apercu.voirMembres")) { viewModel.choisirSection(SectionEspace.MEMBRES) }
            }
        }
    }
    FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Tuile(apercu.membres.toString(), translate("membres.apercu.membres"))
        if (ecole) {
            Tuile(apercu.students.toString(), translate("membres.apercu.etudiants"))
            Tuile(apercu.exams.toString(), translate("membres.apercu.examens"))
        }
        Tuile(apercu.animals.toString(), translate("membres.apercu.animaux"))
        Tuile(apercu.consultations.toString(), translate("membres.apercu.consultations"))
        Tuile(apercu.consultations30.toString(), translate("membres.apercu.consultations30"))
        Tuile(apercu.activeKeys.toString(), translate("membres.apercu.cles"))
    }
    val parRole = RoleEspace.MEMBRES.mapNotNull { role ->
        val nombre = apercu.membersByRole[role] ?: 0
        if (nombre > 0) "${libelleRole(role, espace.type)}${deuxPoints()} $nombre" else null
    }
    Text(parRole.joinToString(" · "), style = MaterialTheme.typography.body2)
    apercu.lastActivityAt?.let {
        Text(translate("membres.apercu.activite", dateHeureIsoLisible(it)), style = MaterialTheme.typography.caption)
    }
}

/** Nom de l'espace, logo et coordonnées des comptes rendus et ordonnances. */
@Composable
private fun SectionIdentite(espace: EspaceApi, ecran: EcranMembresEspace, viewModel: MembresEspaceViewModel) {
    var nom by remember(espace.id, espace.name) { mutableStateOf(espace.name) }
    Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        ChampLigne("membres.renommer.nom", nom, 200, modifier = Modifier.weight(1f)) { nom = it }
        BoutonContour(
                translate("membres.renommer"), !ecran.chargement && nom.isNotBlank() && nom.trim() != espace.name
        ) { viewModel.renommer(nom) }
    }
    IdentiteEspaceEditeur(espace.id)
}

/** Recherche dans une liste assez longue pour en avoir besoin. */
@Composable
internal fun ChampRechercheListe(total: Int, valeur: String, onChange: (String) -> Unit) {
    if (total < RECHERCHE_A_PARTIR_DE) return
    ChampLigne("admin.recherche", valeur, 200, onChange = onChange)
}

private const val RECHERCHE_A_PARTIR_DE = 8

/** Membres de l'espace, leur rôle, et le départ du compte lui-même. */
@Composable
private fun SectionMembres(
        espace: EspaceApi,
        ecran: EcranMembresEspace,
        viewModel: MembresEspaceViewModel,
        monId: String?,
        espaceUtiliseId: String?
) {
    var recherche by remember(espace.id) { mutableStateOf("") }
    var aQuitter by remember(espace.id) { mutableStateOf(false) }
    var aRetirer by remember(espace.id) { mutableStateOf<MembreEspace?>(null) }
    Text(
            translate(if (ecran.gestion) "membres.dialogue.aideResponsable" else "membres.dialogue.aideMembre"),
            style = MaterialTheme.typography.caption
    )
    ChampRechercheListe(ecran.membres.size, recherche) { recherche = it }
    val membres = lignesTrouvees(ecran.membres, recherche) {
        listOf(it.displayName, libelleRole(it.role, espace.type))
    }
    CompteRecherche(membres.size, ecran.membres.size)
    membres.forEach { membre ->
        LigneMembre(
                membre, espace, ecran, monId,
                onRole = { viewModel.changerRole(membre, it) }, onRetirer = { aRetirer = membre }
        )
        Divider()
    }
    BoutonTexte(translate("membres.quitter"), !ecran.chargement && monId != null, destructif = true) { aQuitter = true }

    if (aQuitter) {
        Confirmation("membres.quitter", translate("membres.quitter.confirmer", espace.name), { aQuitter = false }) {
            viewModel.quitter(monId, espaceUtiliseId)
        }
    }
    aRetirer?.let { membre ->
        Confirmation(
                "commun.retirer", translate("membres.retirer.confirmer", membre.displayName, espace.name),
                { aRetirer = null }
        ) { viewModel.retirer(membre) }
    }
}

/** Confirmation d'une action destructive ; [cleTitre] nomme aussi le bouton. */
@Composable
internal fun Confirmation(cleTitre: String, message: String, onFermer: () -> Unit, onConfirmer: () -> Unit) {
    ConfirmDialog(
            title = translate(cleTitre), message = message,
            onConfirm = { onConfirmer(); onFermer() }, onDismiss = onFermer,
            confirmText = translate(cleTitre), isDestructive = true
    )
}

/** Clés d'invitation : création, envoi par courriel (seul ou à une promotion), révocation. */
@Composable
private fun SectionInvitations(espace: EspaceApi, ecran: EcranMembresEspace, viewModel: MembresEspaceViewModel) {
    var aRevoquer by remember(espace.id) { mutableStateOf<CleInvitation?>(null) }
    Text(translate("membres.cle.aide"), style = MaterialTheme.typography.caption)
    ecran.cleCreee?.key?.let { brute ->
        Card(
                Modifier.fillMaxWidth(), elevation = 0.dp,
                backgroundColor = VetNutriColors.Primary.copy(alpha = 0.08f)
        ) {
            Column(Modifier.padding(AppSizes.paddingSmall)) {
                Text(translate("membres.cle.creee"), style = MaterialTheme.typography.caption)
                SelectionContainer { Text(brute, fontWeight = FontWeight.Bold) }
                BoutonTexte(translate("membres.cle.notee"), onClick = viewModel::oublierCleCreee)
            }
        }
    }
    FormulaireCle(espace, ecran, viewModel)
    if (ecran.promotionPossible) FormulairePromotion(espace, ecran, viewModel)
    if (ecran.cles.isNotEmpty()) TitrePartie("membres.cle.titre")
    ecran.cles.forEach { cle ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                    listOfNotNull(
                            if (cle.batch) translate("membres.promotion.cles", dateHeureIsoLisible(cle.createdAt))
                            else libelleRole(cle.role, espace.type),
                            translate("membres.cle.utilisations", cle.uses.toString(), cle.maxUses.toString()),
                            when {
                                cle.revoquee -> translate("membres.cle.etat.revoquee")
                                cle.epuisee -> translate("membres.cle.etat.epuisee")
                                else -> translate("membres.cle.expire", dateHeureIsoLisible(cle.expiresAt))
                            }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.caption, modifier = Modifier.weight(1f)
            )
            if (!cle.revoquee && !cle.epuisee) {
                BoutonTexte(translate("membres.cle.revoquer"), !ecran.chargement, destructif = true) { aRevoquer = cle }
            }
        }
    }
    aRevoquer?.let { cle ->
        Confirmation(
                "membres.cle.revoquer",
                translate(if (cle.batch) "membres.promotion.revoquer" else "membres.cle.revoquer.confirmer"),
                { aRevoquer = null }
        ) { viewModel.revoquerCle(cle) }
    }
}

/** Qui est entré, parti, a changé de rôle ; clés, nom et logo. */
@Composable
private fun SectionJournal(espace: EspaceApi, ecran: EcranMembresEspace, viewModel: MembresEspaceViewModel) {
    val entrees = ecran.journal ?: return
    Text(translate("membres.journal.aide"), style = MaterialTheme.typography.caption)
    if (entrees.isEmpty()) Text(translate("admin.journal.aucun"), style = MaterialTheme.typography.body2)
    entrees.forEach { entree ->
        val etudiants = entree.action.startsWith("student_")
        val cleNombre = if (etudiants) "membres.etudiants.nombre" else "membres.promotion.adresses"
        Column(Modifier.fillMaxWidth()) {
            Text(
                    listOfNotNull(
                            libelle("membres.journal.action", entree.action),
                            entree.targetName,
                            entree.role?.let { libelleRole(it, espace.type) },
                            entree.nombre?.let { translate(cleNombre, it.toString()) }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.body2
            )
            Text(
                    dateHeureIsoLisible(entree.createdAt) + " · " + when {
                        entree.bySite -> translate("membres.journal.parLeSite")
                        else -> entree.actorName?.let { translate("admin.journal.par", it) }
                                ?: translate("membres.journal.compteSupprime")
                    },
                    style = MaterialTheme.typography.caption
            )
        }
    }
    if (ecran.journalASuivre) {
        BoutonContour(translate("admin.journal.suite"), !ecran.chargement) { viewModel.journalSuivant() }
    }
}

/** « Rejoindre une organisation » : la clé reçue d'un responsable, pour un compte déjà créé. */
@Composable
private fun FormulaireRejoindre(ecran: EcranMembresEspace, viewModel: MembresEspaceViewModel) {
    var cle by remember { mutableStateOf("") }
    TitrePartie("membres.rejoindre")
    Text(translate("membres.rejoindre.aide"), style = MaterialTheme.typography.body2)
    if (ecran.espace == null) MessagesEcran(ecran.message, ecran.erreur)
    Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        ChampLigne("membres.rejoindre.cle", cle, 200, modifier = Modifier.weight(1f)) { cle = it }
        BoutonContour(translate("membres.rejoindre.bouton"), cle.isNotBlank() && !ecran.chargement) {
            viewModel.rejoindre(cle); cle = ""
        }
    }
}

/** Un membre : nom, rôle, type de compte, double authentification ; rôle et retrait pour un responsable. */
@Composable
private fun LigneMembre(
        membre: MembreEspace,
        espace: EspaceApi,
        ecran: EcranMembresEspace,
        monId: String?,
        onRole: (String) -> Unit,
        onRetirer: () -> Unit
) {
    val moi = membre.userId == monId
    Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                    membre.displayName + if (moi) " " + translate("membres.vous") else "",
                    style = MaterialTheme.typography.body2, fontWeight = FontWeight.Bold
            )
            val type = membre.profession.takeIf { it.isNotBlank() }?.let { translate("web.inscription.profession.$it") }
            Text(
                    listOfNotNull(
                            libelleRole(membre.role, espace.type),
                            type?.let { translate("membres.typeCompte", it) },
                            membre.totpEnabled
                                    ?.let { translate(if (it) "membres.totp.active" else "membres.totp.absente") }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.caption
            )
        }
        // Son propre rôle ne se change pas ici : un espace ne reste jamais sans responsable.
        if (ecran.gestion && !moi) {
            BoutonListe(
                    translate("membres.role"), RoleEspace.MEMBRES, { libelleRole(it, espace.type) }, onRole,
                    enabled = !ecran.chargement, courante = membre.role
            )
            BoutonTexte(translate("commun.retirer"), !ecran.chargement, destructif = true, onClick = onRetirer)
        }
    }
}

/** Invitation d'une promotion : liste collée ou lue dans un CSV, vérifiée avant l'envoi, puis bilan. */
@Composable
private fun FormulairePromotion(espace: EspaceApi, ecran: EcranMembresEspace, viewModel: MembresEspaceViewModel) {
    val promotion = ecran.promotion
    var ouvert by remember(espace.id) { mutableStateOf(false) }
    var jours by remember(espace.id) { mutableStateOf("60") }
    var aConfirmer by remember(espace.id) { mutableStateOf(false) }
    var groupeId by remember(espace.id) { mutableStateOf<String?>(null) }
    if (!ouvert) {
        BoutonContour(translate("membres.promotion.titre")) { ouvert = true }
        return
    }
    val libre = !ecran.chargement
    val nombre = promotion.liste.valides.size
    CarteTitree(translate("membres.promotion.titre")) {
        Text(translate("membres.promotion.aide"), style = MaterialTheme.typography.caption)
        ChampTexte(
                value = promotion.texte, onValueChange = viewModel::saisirPromotion, enabled = libre,
                label = { Text(translate("membres.promotion.liste")) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 110.dp, max = 220.dp)
        )
        FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
                itemVerticalAlignment = Alignment.CenterVertically
        ) {
            BoutonContour(translate("membres.promotion.fichier"), libre) {
                viewModel.lirePromotion { openCsvFileForImport() }
            }
            ChampNombre("membres.cle.jours", jours, 3) { jours = it }
            ChoixGroupe(ecran, groupeId) { groupeId = it }
            BoutonPrincipal(translate("membres.promotion.envoyer", nombre.toString()), enabled = libre && nombre > 0) {
                aConfirmer = true
            }
        }
        promotion.liste.invalides.takeIf { it.isNotEmpty() }?.let { invalides ->
            val premieres = invalides.take(5).joinToString(", ") + if (invalides.size > 5) "…" else ""
            Text(
                    translate("membres.promotion.aCorriger", premieres),
                    style = MaterialTheme.typography.caption, color = VetNutriColors.Error
            )
        }
        promotion.avancement?.let { (faites, total) ->
            LinearProgressIndicator(faites / total.toFloat(), Modifier.fillMaxWidth(), color = VetNutriColors.Primary)
            Text(
                    translate("membres.promotion.avancement", faites.toString(), total.toString()),
                    style = MaterialTheme.typography.caption
            )
        }
        if (promotion.avancement == null) {
            promotion.bilan.forEach { (etat, n) ->
                val aReprendre = etat in EtatInvitation.A_REPRENDRE
                Text(
                        translate("membres.promotion.bilan.$etat", n.toString()),
                        style = MaterialTheme.typography.body2,
                        color = if (aReprendre) VetNutriColors.Error else MaterialTheme.colors.onSurface
                )
            }
            if (promotion.bilan.isNotEmpty() && promotion.texte.isNotBlank()) {
                Text(translate("membres.promotion.reste"), style = MaterialTheme.typography.caption)
            }
        }
    }
    if (aConfirmer) {
        Confirmation(
                "membres.promotion.titre",
                translate("membres.promotion.confirmer", nombre.toString(), espace.name), { aConfirmer = false }
        ) { viewModel.inviterPromotion(jours.toIntOrNull() ?: 0, groupeId) }
    }
}

/** Nouvelle clé d'invitation : rôle donné, durée de validité, nombre d'utilisations, ou envoi à une adresse. */
@Composable
private fun FormulaireCle(espace: EspaceApi, ecran: EcranMembresEspace, viewModel: MembresEspaceViewModel) {
    var role by remember(espace.id) { mutableStateOf(RoleEspace.VETERINAIRE) }
    var jours by remember(espace.id) { mutableStateOf("30") }
    var utilisations by remember(espace.id) { mutableStateOf("1") }
    var courriel by remember(espace.id) { mutableStateOf("") }
    var groupeId by remember(espace.id) { mutableStateOf<String?>(null) }
    val parCourriel = courriel.isNotBlank()
    ChampLigne("membres.cle.courriel", courriel, 254, clavier = KeyboardType.Email) { courriel = it }
    Text(translate("membres.cle.courriel.aide"), style = MaterialTheme.typography.caption)
    FlowRow(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
            itemVerticalAlignment = Alignment.CenterVertically
    ) {
        BoutonListe(
                libelleRole(role, espace.type), RoleEspace.pourCle(espace.type), { libelleRole(it, espace.type) },
                { role = it }
        )
        ChampNombre("membres.cle.jours", jours, 3) { jours = it }
        if (role == RoleEspace.ETUDIANT) ChoixGroupe(ecran, groupeId) { groupeId = it }
        // Envoyée à une adresse, la clé ne sert qu'une fois
        if (!parCourriel) ChampNombre("membres.cle.nombre", utilisations, 5) { utilisations = it }
    }
    BoutonPrincipal(
            translate(if (parCourriel) "membres.cle.inviter" else "membres.cle.creer"),
            enabled = !ecran.chargement
    ) {
        val nombre = if (parCourriel) 1 else utilisations.toIntOrNull() ?: 0
        viewModel.creerCle(role, jours.toIntOrNull() ?: 0, nombre, courriel, groupeId)
        courriel = ""
    }
}

/** Petit champ d'un nombre entier d'au plus [chiffres] chiffres. */
@Composable
private fun ChampNombre(cle: String, valeur: String, chiffres: Int, onChange: (String) -> Unit) =
        ChampLigne(cle, valeur, modifier = Modifier.width(110.dp), clavier = KeyboardType.Number) {
            onChange(it.filter(Char::isDigit).take(chiffres))
        }

/** Groupe où entrent les étudiants invités ; rien sans groupe dans l'école. */
@Composable
private fun ChoixGroupe(ecran: EcranMembresEspace, groupeId: String?, onChoisir: (String?) -> Unit) {
    if (ecran.groupes.isEmpty()) return
    val aucun = translate("membres.groupe.aucun")
    val choisi = ecran.groupes.firstOrNull { it.id == groupeId }?.name
    MenuGroupes(choisi ?: aucun, ecran.groupes, !ecran.chargement, aucun) { onChoisir(it?.id) }
}
