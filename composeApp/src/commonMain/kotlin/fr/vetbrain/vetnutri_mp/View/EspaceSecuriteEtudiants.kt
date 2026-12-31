package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Card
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonListe
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.CaseACocher
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.ChampMotDePasse
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.TexteErreur
import fr.vetbrain.vetnutri_mp.Compte.MembreEspace
import fr.vetbrain.vetnutri_mp.Compte.RoleEspace
import fr.vetbrain.vetnutri_mp.Examens.EtudiantInscrit
import fr.vetbrain.vetnutri_mp.Examens.GroupeEtudiants
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.EspaceApi
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.ViewModel.ActionProtegee
import fr.vetbrain.vetnutri_mp.ViewModel.EcranMembresEspace
import fr.vetbrain.vetnutri_mp.ViewModel.MembresEspaceViewModel

/** Double authentification des membres, export et fermeture de l'espace (responsable). */
@Composable
internal fun SectionSecurite(
        espace: EspaceApi,
        ecran: EcranMembresEspace,
        viewModel: MembresEspaceViewModel,
        monId: String?,
        espaceUtiliseId: String?
) {
    val apercu = ecran.apercu ?: return
    val libre = !ecran.chargement
    var exiger by remember(espace.id) { mutableStateOf(false) }

    CarteTitree(translate("membres.securite.totp")) {
        val exigee = espace.totpRequiredFrom
        Text(
                if (exigee == null) translate("membres.securite.totp.aide", apercu.totpGraceDays.toString())
                else translate("membres.securite.totp.exigee", dateHeureIsoLisible(exigee)),
                style = MaterialTheme.typography.body2
        )
        Text(
                translate("membres.securite.totp.sans", apercu.withoutTotp.toString()),
                style = MaterialTheme.typography.body2,
                color = if (apercu.withoutTotp > 0) VetNutriColors.Error else MaterialTheme.colors.onSurface
        )
        ecran.membres.filter { it.totpEnabled == false }.takeIf { it.isNotEmpty() }?.let { membres ->
            Text(membres.joinToString(", ") { it.displayName }, style = MaterialTheme.typography.caption)
        }
        if (exigee == null) {
            BoutonContour(translate("membres.securite.totp.exiger"), libre) { exiger = true }
        } else {
            BoutonTexte(translate("membres.securite.totp.lever"), libre) {
                viewModel.demanderIdentite(ActionProtegee.LEVER_TOTP)
            }
        }
    }

    CarteTitree(translate("membres.securite.exporter")) {
        Text(translate("membres.securite.exporter.aide"), style = MaterialTheme.typography.body2)
        BoutonContour(translate("membres.securite.exporter"), libre) {
            viewModel.demanderIdentite(ActionProtegee.EXPORTER)
        }
    }

    CarteTitree(translate("membres.securite.transmettre")) {
        TransmissionEspace(espace, ecran, monId) { membre, role ->
            viewModel.demanderTransmission(membre, role, espaceUtiliseId)
        }
    }

    CarteTitree(translate("membres.securite.fermer")) {
        Text(
                translate("membres.securite.fermer.aide", apercu.closureDelayDays.toString()),
                style = MaterialTheme.typography.body2
        )
        if (espace.closingAt == null) {
            BoutonContour(translate("membres.securite.fermer"), libre, destructif = true) {
                viewModel.demanderIdentite(ActionProtegee.FERMER)
            }
        }
    }

    if (exiger) {
        Confirmation(
                "membres.securite.totp.exiger",
                translate("membres.securite.totp.confirmer", espace.name, apercu.totpGraceDays.toString()),
                { exiger = false }
        ) { viewModel.exigerDoubleAuthentification() }
    }
    ecran.actionProtegee?.let { DialogueIdentite(it, espace, ecran, viewModel) }
}

/** Choix du prochain responsable et du rôle que garde le compte. */
@Composable
private fun TransmissionEspace(
        espace: EspaceApi, ecran: EcranMembresEspace, monId: String?, onTransmettre: (MembreEspace, String) -> Unit
) {
    val candidats = ecran.membres.filter { it.userId != monId }
    var choisi by remember(espace.id) { mutableStateOf<String?>(null) }
    var role by remember(espace.id) { mutableStateOf(RoleEspace.VETERINAIRE) }
    val libre = !ecran.chargement
    val membre = candidats.firstOrNull { it.userId == choisi }
    fun libelleApres(r: String) =
            if (r == RoleEspace.DEPART) translate("membres.quitter") else roleLisible(r, espace.type)

    Text(translate("membres.securite.transmettre.aide"), style = MaterialTheme.typography.body2)
    if (candidats.isEmpty()) {
        Text(translate("membres.securite.transmettre.aucun"), style = MaterialTheme.typography.caption)
        return
    }
    FlowRow(
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
            itemVerticalAlignment = Alignment.CenterVertically
    ) {
        val responsable = translate("membres.securite.transmettre.a", membre?.displayName ?: "…")
        BoutonListe(
                responsable, candidats, { it.displayName }, { choisi = it.userId }, enabled = libre, fleche = true
        )
        val monRole = translate("membres.securite.transmettre.monRole", libelleApres(role))
        BoutonListe(
                monRole, RoleEspace.APRES_TRANSMISSION, ::libelleApres, { role = it }, enabled = libre, fleche = true
        )
        BoutonContour(translate("membres.securite.transmettre"), libre && membre != null) {
            membre?.let { onTransmettre(it, role) }
        }
    }
}

/** Rappel, pour tous les membres, que l'espace sera effacé ; un responsable peut l'annuler. */
@Composable
internal fun AvisFermeture(espace: EspaceApi, ecran: EcranMembresEspace, viewModel: MembresEspaceViewModel) {
    val date = espace.closingAt ?: return
    Card(elevation = 0.dp, border = BorderStroke(1.dp, VetNutriColors.Error), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(AppSizes.paddingSmall)) {
            TexteErreur(translate("membres.fermeture.avis", dateHeureIsoLisible(date)))
            if (ecran.gestion) {
                BoutonTexte(translate("membres.fermeture.annuler"), !ecran.chargement) { viewModel.annulerFermeture() }
            }
        }
    }
}

/** Mot de passe (et code si le serveur le demande) ; ils ne quittent le dialogue que pour l'envoi. */
@Composable
private fun DialogueIdentite(
        action: ActionProtegee, espace: EspaceApi, ecran: EcranMembresEspace, viewModel: MembresEspaceViewModel
) {
    var motDePasse by remember(action) { mutableStateOf("") }
    var code by remember(action) { mutableStateOf("") }
    val titre = translate("membres.securite.${action.cle}")
    DialogueFormulaire(
            titre, confirmer = titre,
            actif = !ecran.chargement && motDePasse.isNotEmpty() && (!ecran.totpDemande || code.isNotBlank()),
            onFermer = viewModel::abandonnerAction,
            onConfirmer = { viewModel.confirmerIdentite(motDePasse, code) },
            erreur = ecran.erreur, destructif = action == ActionProtegee.FERMER
    ) {
        // Transmission : le prochain responsable ; fermeture : le délai avant l'effacement
        val precision = ecran.transmission?.membre?.displayName ?: (ecran.apercu?.closureDelayDays ?: 0).toString()
        Text(
                translate("membres.securite.${action.cle}.confirmer", espace.name, precision),
                style = MaterialTheme.typography.body2
        )
        ChampMotDePasse(motDePasse) { motDePasse = it }
        if (ecran.totpDemande) ChampLigne("compte.suppression.totp", code, 64) { code = it }
    }
}

/** Étudiants inscrits d'une école : recherche, groupes, désinscription d'un étudiant ou d'une sélection. */
@Composable
internal fun SectionEtudiants(espace: EspaceApi, ecran: EcranMembresEspace, viewModel: MembresEspaceViewModel) {
    val inscrits = ecran.etudiants ?: return
    var recherche by remember(espace.id) { mutableStateOf("") }
    var groupeId by remember(espace.id) { mutableStateOf<String?>(null) }
    var selection by remember(espace.id, inscrits) { mutableStateOf(emptySet<String>()) }
    var aRetirer by remember(espace.id) { mutableStateOf<EtudiantInscrit?>(null) }
    var desinscrire by remember(espace.id) { mutableStateOf(false) }
    val libre = !ecran.chargement
    val avecGroupes = ecran.groupesPossibles
    val groupe = ecran.groupes.firstOrNull { it.id == groupeId }

    Text(translate("membres.etudiants.aide"), style = MaterialTheme.typography.caption)
    if (avecGroupes) GroupesEtudiants(espace, ecran, viewModel, groupe) { groupeId = it }
    if (inscrits.isEmpty()) Text(translate("membres.etudiants.aucun"), style = MaterialTheme.typography.body2)
    ChampRechercheListe(inscrits.size, recherche) { recherche = it }
    val duGroupe = remember(inscrits, groupe?.id) { inscrits.filter { groupe == null || groupe.id in it.groupIds } }
    val trouves = lignesTrouvees(duGroupe, recherche) { listOf(it.displayName, it.email, it.studentNumber) }
    CompteRecherche(trouves.size, inscrits.size)

    // Seulement ce qui est affiché : une sélection cachée par un filtre surprendrait
    val choisis = trouves.map { it.userId }.filter { it in selection }
    if (avecGroupes && trouves.isNotEmpty()) {
        ActionsSelection(
                trouves.size, choisis, groupe, ecran, viewModel,
                onToutChoisir = { tous -> selection = if (tous) trouves.map { it.userId }.toSet() else emptySet() },
                onDesinscrire = { desinscrire = true }
        )
    }
    trouves.forEach { etudiant ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (avecGroupes) {
                CaseACocher(
                        etudiant.userId in selection,
                        { selection = if (it) selection + etudiant.userId else selection - etudiant.userId },
                        enabled = libre
                )
            }
            Column(Modifier.weight(1f)) {
                Text(etudiant.displayName, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Bold)
                val numero = etudiant.studentNumber?.takeIf { it.isNotBlank() }
                val groupes = ecran.groupes.filter { it.id in etudiant.groupIds }.joinToString(", ") { it.name }
                Text(
                        listOfNotNull(
                                numero?.let { translate("membres.etudiant.numero", it) },
                                groupes.takeIf { it.isNotEmpty() },
                                etudiant.email,
                                etudiant.enrolledAt
                                        ?.let { translate("membres.etudiant.inscrit", dateHeureIsoLisible(it)) }
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.caption
                )
            }
            BoutonTexte(translate("membres.etudiant.retirer"), libre, destructif = true) { aRetirer = etudiant }
        }
        Divider()
    }
    aRetirer?.let { etudiant ->
        Confirmation(
                "membres.etudiant.retirer",
                translate("membres.etudiant.retirer.confirmer", etudiant.displayName, espace.name), { aRetirer = null }
        ) { viewModel.retirerEtudiant(etudiant) }
    }
    if (desinscrire) {
        Confirmation(
                "membres.etudiant.retirer",
                translate("membres.etudiants.retirer.confirmer", choisis.size.toString(), espace.name),
                { desinscrire = false }
        ) { viewModel.retirerEtudiants(choisis) }
    }
}

/** Ce qui se fait sur les étudiants [choisis] parmi les [total] affichés : groupe, désinscription. */
@Composable
private fun ActionsSelection(
        total: Int,
        choisis: List<String>,
        groupe: GroupeEtudiants?,
        ecran: EcranMembresEspace,
        viewModel: MembresEspaceViewModel,
        onToutChoisir: (Boolean) -> Unit,
        onDesinscrire: () -> Unit
) = FlowRow(
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
        itemVerticalAlignment = Alignment.CenterVertically
) {
    val libre = !ecran.chargement
    val tous = choisis.size == total
    val cleTous = if (tous) "membres.etudiants.aucunChoisi" else "membres.etudiants.toutChoisir"
    BoutonTexte(translate(cleTous, total.toString())) { onToutChoisir(!tous) }
    if (choisis.isEmpty()) return@FlowRow
    val autres = ecran.groupes.filter { it.id != groupe?.id }
    if (autres.isNotEmpty()) {
        MenuGroupes(translate("membres.groupe.ajouter", choisis.size.toString()), autres, libre) { cible ->
            cible?.let { viewModel.ajouterAuGroupe(it, choisis) }
        }
    }
    if (groupe != null) {
        BoutonContour(translate("membres.groupe.retirer"), libre) { viewModel.retirerDuGroupe(groupe, choisis) }
    }
    BoutonContour(
            translate("membres.etudiants.retirer", choisis.size.toString()), libre, destructif = true,
            onClick = onDesinscrire
    )
}

/** Choix du groupe affiché ; créer, renommer, supprimer. */
@Composable
private fun GroupesEtudiants(
        espace: EspaceApi,
        ecran: EcranMembresEspace,
        viewModel: MembresEspaceViewModel,
        groupe: GroupeEtudiants?,
        onChoisir: (String?) -> Unit
) {
    var nom by remember(espace.id, groupe?.id, groupe?.name) { mutableStateOf(groupe?.name.orEmpty()) }
    var aSupprimer by remember(espace.id) { mutableStateOf<GroupeEtudiants?>(null) }
    val libre = !ecran.chargement
    CarteTitree(translate("membres.groupes")) {
        Text(translate("membres.groupes.aide"), style = MaterialTheme.typography.caption)
        FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
                itemVerticalAlignment = Alignment.CenterVertically
        ) {
            if (ecran.groupes.isNotEmpty()) {
                val tous = translate("membres.groupes.tous")
                MenuGroupes(groupe?.let(::libelleGroupe) ?: tous, ecran.groupes, true, tous) { onChoisir(it?.id) }
            }
            ChampTexte(
                    value = nom, onValueChange = { nom = it.take(100) }, singleLine = true,
                    label = { Text(translate(if (groupe == null) "membres.groupe.nouveau" else "membres.groupe.nom")) }
            )
            if (groupe == null) {
                BoutonContour(translate("general.create"), libre && nom.isNotBlank()) {
                    viewModel.creerGroupe(nom); nom = ""
                }
            } else {
                BoutonContour(translate("membres.renommer"), libre && nom.isNotBlank() && nom.trim() != groupe.name) {
                    viewModel.renommerGroupe(groupe, nom)
                }
                BoutonTexte(translate("membres.groupe.supprimer"), libre, destructif = true) { aSupprimer = groupe }
            }
        }
    }
    aSupprimer?.let { cible ->
        Confirmation(
                "membres.groupe.supprimer", translate("membres.groupe.supprimer.confirmer", cible.name),
                { aSupprimer = null }
        ) { viewModel.supprimerGroupe(cible) }
    }
}

private fun libelleGroupe(groupe: GroupeEtudiants) = "${groupe.name} (${groupe.students})"

/** Bouton et liste des groupes ; [aucun] : choix sans groupe (rend null). */
@Composable
internal fun MenuGroupes(
        libelle: String,
        groupes: List<GroupeEtudiants>,
        libre: Boolean,
        aucun: String? = null,
        onChoisir: (GroupeEtudiants?) -> Unit
) = BoutonListe(
        libelle, if (aucun == null) groupes else listOf(null) + groupes,
        { it?.let(::libelleGroupe) ?: aucun.orEmpty() }, onChoisir, enabled = libre, fleche = true
)
