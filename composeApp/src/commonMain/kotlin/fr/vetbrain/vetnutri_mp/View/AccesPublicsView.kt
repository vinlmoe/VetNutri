package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.AccesPublics.AccesPublic
import fr.vetbrain.vetnutri_mp.AccesPublics.CodeSaisi
import fr.vetbrain.vetnutri_mp.AccesPublics.DUREES_ACCES_PUBLIC
import fr.vetbrain.vetnutri_mp.AccesPublics.DUREE_ACCES_PUBLIC_PAR_DEFAUT
import fr.vetbrain.vetnutri_mp.AccesPublics.FicheDAcces
import fr.vetbrain.vetnutri_mp.AccesPublics.FinDAcces
import fr.vetbrain.vetnutri_mp.AccesPublics.codeLisible
import fr.vetbrain.vetnutri_mp.Components.ActionMenu
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.CodeQrView
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Components.MenuActions
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.rememberOuvrirAdresse
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.ViewModel.AccesPublicsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.DemandeAccesPublic
import fr.vetbrain.vetnutri_mp.ViewModel.ReponseMontree

private const val TITRE_MAX = 200
private const val CONSIGNE_MAX = 4000

/** [LigneRadio] de cet écran, dans la couleur secondaire du thème. */
@Composable
private fun ChoixDAcces(
    choisi: Boolean,
    onChoisir: () -> Unit,
    modifier: Modifier = Modifier,
    contenu: @Composable RowScope.() -> Unit
) = LigneRadio(choisi, onChoisir, modifier, couleur = MaterialTheme.colors.secondary, contenu = contenu)

/**
 * Fin de l'accès : une durée comptée d'aujourd'hui ou, pour un administrateur du site ([livres]),
 * « livre », sans date de fin. [garder] : laisser la fin actuelle ([fin] null).
 */
@Composable
private fun ChoixFin(fin: FinDAcces?, livres: Boolean, garder: Boolean = false, onFin: (FinDAcces?) -> Unit) {
    Column {
        Text(translate("tp.duree"), style = MaterialTheme.typography.body2)
        val choix = listOfNotNull(FinDAcces.LIVRE.takeIf { livres })
        FlowRow(mainAxisSpacing = 8.dp) {
            ((if (garder) listOf<FinDAcces?>(null) else emptyList()) + DUREES_ACCES_PUBLIC + choix).forEach { c ->
                ChoixDAcces(fin == c, { onFin(c) }) {
                    Text(
                        when {
                            c == null -> translate("tp.duree.garder")
                            c.livre -> translate("tp.duree.livre")
                            else -> translate("tp.duree.jours", c.jours.toString())
                        }
                    )
                }
            }
        }
        if (fin?.livre == true) TexteDiscret(translate("tp.livre.aide"))
    }
}

@Composable
private fun ChampsAcces(
    livre: Boolean,
    titre: String,
    onTitre: (String) -> Unit,
    consigne: String,
    onConsigne: (String) -> Unit
) {
    ChampTexte(
        value = titre, onValueChange = { onTitre(it.take(TITRE_MAX)) }, singleLine = true,
        label = { Text(translate(if (livre) "tp.livre.titre" else "tp.titre")) }, modifier = Modifier.fillMaxWidth()
    )
    ChampTexte(
        value = consigne, onValueChange = { onConsigne(it.take(CONSIGNE_MAX)) }, minLines = 3, maxLines = 8,
        label = { Text(translate(if (livre) "tp.livre.presentation" else "tp.consigne")) },
        modifier = Modifier.fillMaxWidth()
    )
}

/** Code, lien et QR code d'un accès : ce que l'enseignant montre à ses étudiants, ou imprime dans son livre. */
@Composable
private fun CodeEtLien(acces: AccesPublic, lien: String, numero: Int? = null, qrOuvert: Boolean = false) {
    var qr by remember(acces.id) { mutableStateOf(qrOuvert) }
    val ouvrir = rememberOuvrirAdresse()
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                CodeSaisi(acces.code, numero?.takeIf { it > 0 }).lisible, style = MaterialTheme.typography.h5,
                fontWeight = FontWeight.Bold, color = VetNutriColors.Primary
            )
            Text(lien, style = MaterialTheme.typography.body2)
        }
    }
    FlowRow(mainAxisSpacing = AppSizes.paddingSmall, crossAxisSpacing = 4.dp) {
        BoutonCopierLien(lien)
        OutlinedButton(onClick = { qr = !qr }) { Text(translate(if (qr) "tp.qr.masquer" else "tp.qr.montrer")) }
        OutlinedButton(onClick = { ouvrir(lien) }) { Text(translate(if (acces.book) "tp.livre.voir" else "tp.voir")) }
    }
    if (qr) CodeQrView(lien, translate("tp.qr.description"), Modifier.size(220.dp))
}

/** Action sur un accès, à confirmer. */
private data class ActionAConfirmer(
    val titre: String,
    val message: String,
    val destructive: Boolean = false,
    val executer: () -> Unit
)

/** Onglet « Accès TP / TD » de l'écran des cas : accès du compte, du plus récent au plus ancien. */
@Composable
fun OngletAccesPublics(viewModel: AccesPublicsViewModel) {
    val ecran by viewModel.ecran.collectAsState()
    LaunchedEffect(viewModel) { viewModel.oublierResultat() }
    var creation by remember { mutableStateOf(false) }
    var aModifier by remember { mutableStateOf<AccesPublic?>(null) }
    var aConfirmer by remember { mutableStateOf<ActionAConfirmer?>(null) }
    var aReutiliser by remember { mutableStateOf<Pair<AccesPublic, FicheDAcces>?>(null) }

    Text(translate("tp.onglet.titre"), style = MaterialTheme.typography.h6)
    Text(translate("tp.onglet.aide"), style = MaterialTheme.typography.body2)
    if (ecran.livres) Text(translate("tp.livre.onglet.aide"), style = MaterialTheme.typography.body2)
    ecran.erreur?.let { Text(it, color = VetNutriColors.Error) }
    ecran.message?.let { Text(it, color = VetNutriColors.Primary) }
    if (ecran.peutCreer) {
        BoutonPrincipal(
            translate("tp.creer"),
            onClick = {
                viewModel.oublierResultat()
                creation = true
            },
            enabled = !ecran.enCours
        )
    }
    ecran.acces.forEach { acces ->
        key(acces.id) {
            CarteAcces(
                acces, viewModel, !ecran.enCours, peutPublier = !acces.book || ecran.livres,
                onModifier = { aModifier = acces }, onReutiliser = { aReutiliser = acces to it }
            ) { aConfirmer = it }
        }
    }

    if (creation) DialogueAcces(null, ecran.livres, onDismiss = { creation = false }) { titre, consigne, fin ->
        viewModel.creer(titre, consigne, fin ?: DUREE_ACCES_PUBLIC_PAR_DEFAUT)
        creation = false
    }
    aModifier?.let { acces ->
        DialogueAcces(acces, ecran.livres, onDismiss = { aModifier = null }) { titre, consigne, fin ->
            viewModel.modifier(acces, titre, consigne, fin)
            aModifier = null
        }
    }
    aReutiliser?.let { (source, fiche) ->
        val cibles = ecran.acces.filter { it.id != source.id && it.ouvert && (ecran.livres || !it.book) }
        DialogueReutiliser(fiche, cibles, onDismiss = { aReutiliser = null }) { cible ->
            viewModel.reutiliser(source, fiche, cible)
            aReutiliser = null
        }
    }
    aConfirmer?.let { action ->
        ConfirmDialog(
            title = action.titre, message = action.message,
            onConfirm = {
                action.executer()
                aConfirmer = null
            },
            onDismiss = { aConfirmer = null }, confirmText = action.titre, isDestructive = action.destructive
        )
    }
}

/**
 * Un accès : état, consigne, code et lien s'il est ouvert, fiches qu'il montre. [peutPublier] : faux pour
 * un livre dont l'auteur n'est plus administrateur, qu'il peut seulement fermer et effacer.
 */
@Composable
private fun CarteAcces(
    acces: AccesPublic,
    viewModel: AccesPublicsViewModel,
    libre: Boolean,
    peutPublier: Boolean,
    onModifier: () -> Unit,
    onReutiliser: (FicheDAcces) -> Unit,
    onConfirmer: (ActionAConfirmer) -> Unit
) {
    val nouveauCode = ActionAConfirmer(
        translate("tp.code.nouveau"), translate("tp.code.nouveau.confirmer", codeLisible(acces.code))
    ) { viewModel.nouveauCode(acces) }
    val suppression = ActionAConfirmer(
        translate("tp.supprimer"), translate("tp.supprimer.confirmer", acces.title), destructive = true
    ) { viewModel.supprimer(acces) }
    // Fermer un livre coupe tous ses QR codes : jamais d'un seul clic
    val fermeture = ActionAConfirmer(translate("tp.fermer"), translate("tp.livre.fermer.confirmer", acces.title)) {
        viewModel.fermer(acces)
    }
    val modifiable = libre && !acces.protege
    Card(modifier = Modifier.fillMaxWidth(), elevation = 1.dp) {
        Column(Modifier.padding(AppSizes.paddingMedium), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    acces.title, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                MenuActions(
                    listOf(
                        ActionMenu(translate("tp.modifier"), Icons.Default.Edit, onModifier, libre && peutPublier),
                        if (acces.ouvert) {
                            ActionMenu(
                                fermeture.titre, Icons.Default.Block,
                                { if (acces.book) onConfirmer(fermeture) else viewModel.fermer(acces) }, libre
                            )
                        } else {
                            ActionMenu(
                                translate("tp.rouvrir"), Icons.Default.LockOpen, { viewModel.rouvrir(acces) },
                                libre && peutPublier
                            )
                        },
                        ActionMenu(nouveauCode.titre, Icons.Default.Refresh, { onConfirmer(nouveauCode) }, modifiable),
                        ActionMenu(
                            suppression.titre, Icons.Default.Delete, { onConfirmer(suppression) }, modifiable,
                            danger = true
                        )
                    )
                )
            }
            Text(
                listOfNotNull(
                    when (acces.state) {
                        AccesPublic.FERME -> translate(if (acces.book) "tp.etat.livre.ferme" else "tp.etat.ferme")
                        AccesPublic.ECHU -> translate("tp.etat.echu", dateHeureIsoLisible(acces.expiresAt))
                        else -> if (acces.book) translate("tp.etat.livre")
                        else translate("tp.etat.ouvert", dateHeureIsoLisible(acces.expiresAt))
                    },
                    translate("tp.ouvertures", acces.opens.toString()),
                    acces.lastOpenedAt?.let { translate("tp.derniereOuverture", dateHeureIsoLisible(it)) }
                ).joinToString(" · "),
                style = MaterialTheme.typography.caption,
                color = if (acces.ouvert) Color.Gray else VetNutriColors.Error
            )
            acces.instructions?.let { Text(it, style = MaterialTheme.typography.body2) }
            if (acces.ouvert) CodeEtLien(acces, viewModel.lien(acces))
            else OutlinedButton(onClick = { viewModel.rouvrir(acces) }, enabled = libre && peutPublier) {
                Text(translate("tp.rouvrir"))
            }
            if (acces.aDesCorriges) CorrigesGardes(acces, libre && peutPublier) {
                viewModel.montrerCorriges(acces, !acces.correctionsShown)
            }
            Divider()
            if (acces.files.isEmpty()) TexteDiscret(translate("tp.fiches.aucune"), MaterialTheme.typography.body2)
            else if (acces.protege) {
                TexteDiscret(translate("tp.livre.protege"))
                OutlinedButton(onClick = { viewModel.exporterQrCodes(acces) }, enabled = libre) {
                    Text(translate("tp.livre.qr.exporter"))
                }
            }
            acces.files.forEach { fiche ->
                val lien = if (acces.protege) viewModel.lien(acces, fiche) else null
                LigneFiche(fiche, numerotee = acces.book, lien, modifiable, { onReutiliser(fiche) }, libre) {
                    onConfirmer(
                        ActionAConfirmer(
                            translate("commun.retirer"),
                            translate("tp.fiche.retirer.confirmer", fiche.title, acces.title)
                        ) { viewModel.retirerFiche(acces, fiche.id) }
                    )
                }
            }
        }
    }
}

/**
 * Une fiche de l'accès, avec dans un livre le numéro imprimé ([numerotee]). [lien] : dans un livre ouvert,
 * celui qui l'ouvre directement, à imprimer sous son cas ; elle ne se retire pas.
 */
@Composable
private fun LigneFiche(
    fiche: FicheDAcces,
    numerotee: Boolean,
    lien: String?,
    modifiable: Boolean,
    onReutiliser: () -> Unit,
    reutilisable: Boolean,
    onRetirer: () -> Unit
) {
    var qr by remember(fiche.id) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                if (numerotee) "${fiche.number}. ${fiche.title}" else fiche.title,
                style = MaterialTheme.typography.body2
            )
            TexteDiscret(
                listOfNotNull(
                    translate("tp.fiche.du", dateHeureIsoLisible(fiche.updatedAt)),
                    translate("tp.fiche.corrige").takeIf { fiche.correction }
                ).joinToString(" · ")
            )
        }
        TextButton(onClick = onReutiliser, enabled = reutilisable) { Text(translate("tp.reutiliser")) }
        if (lien != null) TextButton(onClick = { qr = !qr }) {
            Text(translate(if (qr) "tp.livre.qr.masquer" else "tp.livre.qr.montrer"))
        }
        if (lien == null) TextButton(onClick = onRetirer, enabled = modifiable) { Text(translate("commun.retirer")) }
    }
    if (qr && lien != null) {
        SelectionContainer { Text(lien, style = MaterialTheme.typography.body2) }
        BoutonCopierLien(lien)
        CodeQrView(lien, translate("tp.qr.description"), Modifier.size(180.dp))
    }
}

/** État des corrigés gardés à part, et le bouton qui les montre une fois la séance finie. */
@Composable
private fun CorrigesGardes(acces: AccesPublic, libre: Boolean, onBasculer: () -> Unit) {
    val montres = acces.correctionsShown
    TexteDiscret(translate(if (montres) "tp.corriges.etat.montres" else "tp.corriges.etat.caches"))
    if (montres) OutlinedButton(onClick = onBasculer, enabled = libre) { Text(translate("tp.corriges.cacher")) }
    else BoutonPrincipal(translate("tp.corriges.montrer"), onClick = onBasculer, enabled = libre)
}

/** Range aussi la [fiche] dans un autre accès, sans la préparer de nouveau : un corrigé sert à un livre et à un TD. */
@Composable
private fun DialogueReutiliser(
    fiche: FicheDAcces,
    cibles: List<AccesPublic>,
    onDismiss: () -> Unit,
    onValider: (AccesPublic) -> Unit
) {
    var choisie by remember(fiche.id) { mutableStateOf(cibles.singleOrNull()) }
    DialogueAdaptatif(
        titre = translate("tp.reutiliser.titre"),
        onDismiss = onDismiss,
        boutons = {
            TextButton(onClick = onDismiss) { Text(translate("general.cancel")) }
            BoutonPrincipal(
                translate("tp.reutiliser.valider"), onClick = { choisie?.let(onValider) }, enabled = choisie != null
            )
        }
    ) {
        Text(translate("tp.reutiliser.aide", fiche.title), style = MaterialTheme.typography.body2)
        if (cibles.isEmpty()) TexteDiscret(translate("tp.reutiliser.aucun"), MaterialTheme.typography.body2)
        cibles.forEach { acces ->
            ChoixDAcces(choisie?.id == acces.id, { choisie = acces }, Modifier.fillMaxWidth()) {
                Column {
                    Text(acces.title, style = MaterialTheme.typography.body2)
                    TexteDiscret(
                        listOfNotNull(
                            translate(if (acces.book) "tp.reutiliser.livre" else "tp.reutiliser.seance"),
                            translate("tp.publier.remplace").takeIf {
                                acces.files.any { f -> f.animalId != null && f.animalId == fiche.animalId }
                            }
                        ).joinToString(" ")
                    )
                }
            }
        }
    }
}

/** Création ou modification d'un accès ([acces] null : création). */
@Composable
private fun DialogueAcces(
    acces: AccesPublic?,
    livres: Boolean,
    onDismiss: () -> Unit,
    onValider: (String, String, FinDAcces?) -> Unit
) {
    var titre by remember(acces?.id) { mutableStateOf(acces?.title.orEmpty()) }
    var consigne by remember(acces?.id) { mutableStateOf(acces?.instructions.orEmpty()) }
    var fin by remember(acces?.id) { mutableStateOf(DUREE_ACCES_PUBLIC_PAR_DEFAUT.takeIf { acces == null }) }
    DialogueAdaptatif(
        titre = translate(if (acces == null) "tp.creer" else "tp.modifier"),
        onDismiss = onDismiss,
        boutons = {
            TextButton(onClick = onDismiss) { Text(translate("general.cancel")) }
            BoutonPrincipal(
                translate(if (acces == null) "tp.creer" else "general.save"),
                onClick = { onValider(titre, consigne, fin) }, enabled = titre.isNotBlank()
            )
        }
    ) {
        val livre = fin?.livre ?: (acces?.book == true)
        ChampsAcces(livre, titre, { titre = it }, consigne, { consigne = it })
        if (acces?.protege == true) TexteDiscret(translate("tp.livre.sansFin"))
        else ChoixFin(fin, livres, garder = acces != null) { fin = it }
        if (acces == null) TexteDiscret(translate("tp.creer.suite"))
    }
}

/**
 * « Accès public (TP, TD) » de la fiche animal : ce que verront les étudiants ou les lecteurs
 * (consultations, corrigé ou non), dans quel accès, puis le code et le lien à donner.
 * [exporterAnimal] : export de la fiche.
 */
@Composable
fun DialogueAccesPublic(
    viewModel: AccesPublicsViewModel,
    animal: AnimalEv,
    exporterAnimal: suspend () -> String,
    onDismiss: () -> Unit
) {
    val ecran by viewModel.ecran.collectAsState()
    LaunchedEffect(viewModel) {
        viewModel.oublierResultat()
        viewModel.charger()
    }
    val consultations = remember(animal) {
        animal.consultations.sortedByDescending { it.date?.toEpochDays() ?: Long.MIN_VALUE }
    }
    var accesId by remember { mutableStateOf<String?>(null) }
    var titre by remember { mutableStateOf("") }
    var consigne by remember { mutableStateOf("") }
    var fin by remember { mutableStateOf(DUREE_ACCES_PUBLIC_PAR_DEFAUT) }
    var choisies by remember { mutableStateOf(consultations.map { it.uuid }.toSet()) }
    // Titre proposé tant que rien n'est tapé : il suit le choix, pour ne pas dire le motif d'une consultation cachée
    var titreSaisi by remember { mutableStateOf<String?>(null) }
    val titreFiche = titreSaisi ?: titreProposePourEtudiants(animal, consultations.filter { it.uuid in choisies })
    val livre = if (accesId == null) fin.livre else ecran.acces.any { it.id == accesId && it.book }
    // Séance : la réponse est gardée jusqu'à ce que l'enseignant la montre. Un livre renvoie au corrigé : montré
    // tout de suite, tant que l'auteur ne dit pas le contraire.
    var reponseChoisie by remember { mutableStateOf<ReponseMontree?>(null) }
    val reponse = reponseChoisie?.takeIf { !livre || it != ReponseMontree.APRES }
        ?: if (livre) ReponseMontree.TOUT_DE_SUITE else ReponseMontree.APRES
    val aRemplir = rememberFicheARemplir(animal.uuid)
    // Un troupeau ne se donne pas vide ; et une réponse visible donnerait les valeurs
    val peutEtreARemplir = !animal.estTroupeau && consultations.isNotEmpty() && reponse != ReponseMontree.TOUT_DE_SUITE
    val publie = ecran.publie
    val fermer = {
        viewModel.oublierResultat()
        onDismiss()
    }

    DialogueAdaptatif(
        titre = translate("tp.publier.titre"),
        onDismiss = { if (!ecran.enCours) fermer() },
        boutons = {
            TextButton(onClick = fermer, enabled = !ecran.enCours) {
                Text(translate(if (publie != null) "general.close" else "general.cancel"))
            }
            if (publie == null) BoutonPrincipal(
                translate(if (ecran.enCours) "tp.publier.enCours" else "tp.publier"),
                onClick = {
                    viewModel.publier(
                        DemandeAccesPublic(
                            accesId, titre, consigne, fin, titreFiche, animal.uuid,
                            choisies.takeIf { consultations.isNotEmpty() }, reponse,
                            aRemplir.enonce.takeIf { peutEtreARemplir }
                        ),
                        exporterAnimal
                    )
                },
                enabled = !ecran.enCours && titreFiche.isNotBlank() && (accesId != null || titre.isNotBlank()) &&
                    (consultations.isEmpty() || choisies.isNotEmpty()) && (!peutEtreARemplir || aRemplir.pret)
            )
        }
    ) {
        if (publie != null) {
            Text(translate("tp.publie", publie.title), color = VetNutriColors.Primary)
            // Dans un livre, le code et le QR code à imprimer sont ceux de ce corrigé
            val fiche = publie.files.firstOrNull { it.animalId == animal.uuid }.takeIf { publie.book }
            Text(
                if (publie.book) translate("tp.livre.publie.aide")
                else translate("tp.publie.aide", dateHeureIsoLisible(publie.expiresAt)),
                style = MaterialTheme.typography.body2
            )
            CodeEtLien(publie, viewModel.lien(publie, fiche), fiche?.number, qrOuvert = true)
            return@DialogueAdaptatif
        }
        Text(
            translate(if (livre) "tp.livre.publier.aide" else "tp.publier.aide"),
            style = MaterialTheme.typography.body2
        )
        ecran.erreur?.let { Text(it, color = VetNutriColors.Error) }

        Text(
            translate(if (livre) "tp.livre.montrer" else "tp.publier.montrer"),
            style = MaterialTheme.typography.subtitle2, fontWeight = FontWeight.Bold
        )
        ChampTexte(
            value = titreFiche, onValueChange = { titreSaisi = it.take(TITRE_MAX) }, singleLine = true,
            label = { Text(translate(if (livre) "tp.livre.fiche.titre" else "tp.fiche.titre")) },
            modifier = Modifier.fillMaxWidth()
        )
        consultations.forEach { c ->
            LigneACocher(
                libelleConsultation(c), c.uuid in choisies,
                { choisies = if (it) choisies + c.uuid else choisies - c.uuid }, Modifier.fillMaxWidth()
            )
        }
        if (consultations.isNotEmpty()) {
            Text(translate("tp.corrige"), style = MaterialTheme.typography.subtitle2, fontWeight = FontWeight.Bold)
            listOf(
                ReponseMontree.APRES to "tp.corrige.apres",
                ReponseMontree.JAMAIS to "tp.corrige.jamais",
                ReponseMontree.TOUT_DE_SUITE to "tp.corrige.toutDeSuite"
            ).filter { (r, _) -> !livre || r != ReponseMontree.APRES }.forEach { (r, cle) ->
                ChoixDAcces(reponse == r, { reponseChoisie = r }, Modifier.fillMaxWidth()) {
                    Text(translate(cle), style = MaterialTheme.typography.body2)
                }
            }
            TexteDiscret(translate("tp.corrige.aide"))
            if (peutEtreARemplir)
                ChoixFicheARemplir(aRemplir, choisies) { viewModel.proposerEnonce(it, exporterAnimal) }
        }

        Text(translate("tp.publier.ou"), style = MaterialTheme.typography.subtitle2, fontWeight = FontWeight.Bold)
        val ouverts = ecran.acces.filter { it.ouvert && (ecran.livres || !it.book) }
        ChoixDeLAcces(ouverts, accesId, animal.uuid) { accesId = it }
        if (accesId == null) {
            ChampsAcces(livre, titre, { titre = it }, consigne, { consigne = it })
            ChoixFin(fin, ecran.livres) { fin = it ?: DUREE_ACCES_PUBLIC_PAR_DEFAUT }
        }
        if (livre && reponseChoisie == null && consultations.isNotEmpty()) TexteDiscret(translate("tp.livre.corrige"))
        TexteDiscret(translate("tp.publier.anonyme"))
    }
}

/** Accès où montrer la fiche : un de ceux déjà [ouverts], ou un nouveau (null). */
@Composable
private fun ChoixDeLAcces(
    ouverts: List<AccesPublic>,
    choisi: String?,
    animalId: String,
    onChoisir: (String?) -> Unit
) {
    ouverts.forEach { acces ->
        ChoixDAcces(choisi == acces.id, { onChoisir(acces.id) }, Modifier.fillMaxWidth()) {
            Column {
                Text(acces.title, style = MaterialTheme.typography.body2)
                if (acces.files.any { it.animalId == animalId }) {
                    Text(
                        translate("tp.publier.remplace"), style = MaterialTheme.typography.caption,
                        color = VetNutriColors.Primary
                    )
                }
            }
        }
    }
    if (ouverts.isNotEmpty()) ChoixDAcces(choisi == null, { onChoisir(null) }, Modifier.fillMaxWidth()) {
        Text(translate("tp.publier.nouveau"), style = MaterialTheme.typography.body2)
    }
}
