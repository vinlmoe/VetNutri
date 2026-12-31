package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Administration.ComparaisonProposition
import fr.vetbrain.vetnutri_mp.Administration.StatutProposition
import fr.vetbrain.vetnutri_mp.Components.AttenteBarre
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.CarteMessage
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.CaseACocher
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.Interrupteur
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.CelluleRevue
import fr.vetbrain.vetnutri_mp.Data.DecisionCellule
import fr.vetbrain.vetnutri_mp.Data.NatureCellule
import fr.vetbrain.vetnutri_mp.Data.RevueProposition
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.View.SettingsSections.libelleTable
import fr.vetbrain.vetnutri_mp.ViewModel.AdministrationSiteViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranAdministration
import kotlinx.serialization.json.JsonElement

/**
 * Revue d'une proposition pour la base partagée, en pleine page : justification, puis toute la
 * fiche proposée case par case, la valeur actuelle (avant) en regard de la valeur proposée
 * (après). Chaque écart se retient ou s'écarte (case à cocher) et sa valeur se retouche
 * (crayon) ; la décision en bas porte sur ce qui reste retenu. Sans le contenu de la
 * proposition ([EcranAdministration.revue] null), seule la comparaison du serveur est montrée
 * et la proposition se décide d'un bloc.
 */
@Composable
internal fun RevuePropositionView(
        comparaison: ComparaisonProposition, ecran: EcranAdministration, viewModel: AdministrationSiteViewModel
) {
    val proposition = comparaison.proposal
    val revue = ecran.revue
    val ouverte = StatutProposition.ouverte(proposition.status)
    val libre = !ecran.chargement
    var seulementEcarts by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBarSimple(
                title = proposition.label ?: translate("admin.propositions.titre"),
                onNavigateBack = viewModel::fermerProposition
        ) { AttenteBarre(ecran.chargement) }
        LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = AppSizes.paddingMedium),
                verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                    CarteMessage(ecran.message, ecran.erreur, viewModel::effacerMessage)
                    CarteTitree(translate("admin.revue.demande")) {
                        DetailsProposition(proposition)
                        ChampLu("admin.propositions.justification", proposition.justification)
                        ChampLu("admin.propositions.source", proposition.source)
                        ChampLu("admin.propositions.reponse", proposition.response)
                    }
                }
            }
            if (revue == null) {
                item { ComparaisonSeule(comparaison) }
            } else {
                item {
                    EnTeteRevue(
                            revue, ecran.decisions, modifiable = ouverte && libre, seulementEcarts,
                            onSeulementEcarts = { seulementEcarts = it }, viewModel
                    )
                }
                revue.parTable.forEach { (table, cellules) ->
                    val montrees = if (seulementEcarts) cellules.filter { it.changee } else cellules
                    if (montrees.isEmpty()) return@forEach
                    item(key = "table-$table") { EnTeteTable(table, cellules) }
                    items(montrees, key = { it.index }) { cellule ->
                        LigneCellule(
                                revue.table, cellule, ecran.decisions[cellule.index] ?: DecisionCellule(),
                                modifiable = ouverte && libre,
                                onRetenir = { viewModel.retenir(cellule, it) },
                                onRetoucher = { viewModel.retoucher(cellule, it) }
                        )
                    }
                }
            }
        }
        if (ouverte) {
            // Une proposition complétée par son auteur se relit avec une réponse vide
            key(proposition.id, proposition.rowVersion) { DecisionProposition(revue, ecran, viewModel) }
        }
    }
}

/** Bas de la revue : réponse à l'auteur, puis complément, refus ou acceptation. */
@Composable
private fun DecisionProposition(
        revue: RevueProposition?, ecran: EcranAdministration, viewModel: AdministrationSiteViewModel
) {
    var reponse by remember { mutableStateOf("") }
    val libre = !ecran.chargement
    val rienRetenu = remember(revue, ecran.decisions) { revue?.rienRetenu(ecran.decisions) == true }
    val retouchee = remember(revue, ecran.decisions) { revue?.retouchee(ecran.decisions) == true }
    Surface(elevation = 6.dp) {
        Column(
                Modifier.fillMaxWidth().padding(AppSizes.paddingSmall),
                verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ChampTexte(
                    value = reponse, onValueChange = { reponse = it.take(2000) },
                    label = { Text(translate("admin.propositions.reponse.champ")) },
                    modifier = Modifier.fillMaxWidth(), maxLines = 3
            )
            TexteDiscret(translate("admin.propositions.reponse.aide"))
            if (rienRetenu) {
                Text(
                        translate("admin.revue.rienRetenu"),
                        style = MaterialTheme.typography.caption, color = VetNutriColors.Error
                )
            }
            FlowRow(mainAxisSpacing = AppSizes.paddingSmall, crossAxisSpacing = 4.dp) {
                BoutonContour(translate("admin.propositions.complement"), libre && reponse.isNotBlank()) {
                    viewModel.demanderComplement(reponse)
                }
                BoutonContour(
                        translate("admin.comptes.refuser"), libre && reponse.isNotBlank(), destructif = true
                ) { viewModel.refuserProposition(reponse) }
                BoutonPrincipal(
                        translate(if (retouchee) "admin.revue.accepterRetouche" else "commun.accepter"),
                        enabled = libre && !rienRetenu
                ) { viewModel.accepter(reponse) }
            }
        }
    }
}

/** Résumé de la revue (écarts retenus, écartés, retouchés) et réglages de l'affichage. */
@Composable
private fun EnTeteRevue(
        revue: RevueProposition,
        decisions: Map<Int, DecisionCellule>,
        modifiable: Boolean,
        seulementEcarts: Boolean,
        onSeulementEcarts: (Boolean) -> Unit,
        viewModel: AdministrationSiteViewModel
) {
    val total = revue.changees.size
    val ecartees = remember(revue, decisions) { revue.ecartees(decisions) }
    val retouchees = remember(revue, decisions) { revue.retouchees(decisions) }
    Column(Modifier.padding(top = AppSizes.paddingSmall), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
                if (total == 0) translate("admin.revue.aucunEcart")
                else translate(
                        "admin.revue.resume", total.toString(), (total - ecartees).toString(), ecartees.toString(),
                        retouchees.toString()
                ),
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.body2
        )
        TexteDiscret(translate("admin.revue.aide"))
        FlowRow(mainAxisSpacing = AppSizes.paddingSmall, crossAxisSpacing = 2.dp) {
            if (modifiable && revue.changees.any { it.refusable }) {
                TextButton(onClick = { viewModel.retenirTout(true) }) {
                    Text(translate("admin.revue.toutRetenir"), color = VetNutriColors.Primary)
                }
                TextButton(onClick = { viewModel.retenirTout(false) }) {
                    Text(translate("admin.revue.toutEcarter"), color = VetNutriColors.Primary)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Interrupteur(seulementEcarts, onSeulementEcarts)
                Text(translate("admin.revue.seulementEcarts"), style = MaterialTheme.typography.body2)
            }
        }
    }
}

/** Titre d'une table de la fiche, son nombre d'écarts, et les intitulés des deux colonnes de valeurs. */
@Composable
internal fun EnTeteTable(
        table: String,
        cellules: List<CelluleRevue>,
        cleAvant: String = "admin.revue.avant",
        cleApres: String = "admin.revue.apres"
) {
    Column(Modifier.padding(top = AppSizes.paddingSmall)) {
        val ecarts = cellules.count { it.changee }
        val suite = if (ecarts > 0) " — " + translate("admin.revue.ecarts", ecarts.toString()) else ""
        Text(
                libelleTable(table) + suite, fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.subtitle2, color = VetNutriColors.PrimaryVariant
        )
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Box(Modifier.width(LARGEUR_CASE))
            TexteDiscret(translate("admin.revue.champ"), modifier = Modifier.weight(1.2f))
            TexteDiscret(translate(cleAvant), modifier = Modifier.weight(1f))
            TexteDiscret(translate(cleApres), modifier = Modifier.weight(1f))
            Box(Modifier.width(LARGEUR_CASE))
        }
        Divider()
    }
}

private val LARGEUR_CASE = 44.dp

/** Nom lisible d'une case : colonne de la fiche, ou ligne enfant (et sa colonne si elle en a plusieurs). */
internal fun nomCellule(racine: String, cellule: CelluleRevue): String =
        if (cellule.table == racine) libelleColonneFiche(cellule.colonne.orEmpty())
        else listOfNotNull(
                libelleLigneFiche(cellule.table, cellule.ligne),
                cellule.colonne?.takeIf { it != "value" }?.let { libelleColonneFiche(it) }
        ).filter { it.isNotBlank() }.joinToString(" · ")

/** Valeur d'une case : colonne lisible, ou présence de la ligne (« ✓ ») quand elle n'a pas de valeur. */
private fun valeurCellule(cellule: CelluleRevue, valeur: JsonElement?, presente: Boolean): String = when {
    !presente -> "—"
    cellule.colonne == null -> "✓"
    else -> valeurLisible(valeur)
}

/**
 * Une case de la fiche : nom, valeur actuelle, valeur proposée. Un écart porte une case à
 * cocher (retenu ou écarté) et un crayon pour retoucher la valeur proposée. [lireSaisie] :
 * valeur d'une saisie, null si elle ne convient pas.
 */
@Composable
internal fun LigneCellule(
        racine: String,
        cellule: CelluleRevue,
        decision: DecisionCellule,
        modifiable: Boolean,
        onRetenir: (Boolean) -> Unit,
        onRetoucher: (JsonElement?) -> Unit,
        lireSaisie: (String) -> JsonElement? = { RevueProposition.valeurSaisie(it, cellule.apres ?: cellule.avant) }
) {
    val retenue = !cellule.ecartee(decision)
    // Texte en cours de retouche ; null : la valeur est seulement montrée
    var saisie by remember(cellule.index) { mutableStateOf<String?>(null) }
    var saisieInvalide by remember(cellule.index) { mutableStateOf(false) }
    // Fiche corrigée directement : la case devient un écart dès qu'elle est corrigée
    val ecart = cellule.changee || (cellule.editable && decision.retouche != null)
    val fond = when {
        !ecart -> Color.Transparent
        !retenue -> MaterialTheme.colors.onSurface.copy(alpha = 0.04f)
        cellule.nature == NatureCellule.RETIREE -> VetNutriColors.Error.copy(alpha = 0.07f)
        else -> VetNutriColors.Primary.copy(alpha = 0.07f)
    }

    Row(
            Modifier.fillMaxWidth().background(fond).padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(LARGEUR_CASE), contentAlignment = Alignment.Center) {
            if (cellule.changee && cellule.refusable) {
                CaseACocher(decision.retenue, onRetenir, enabled = modifiable)
            }
        }
        Text(
                nomCellule(racine, cellule), Modifier.weight(1.2f).padding(end = 6.dp),
                style = MaterialTheme.typography.body2, fontWeight = if (ecart) FontWeight.Medium else FontWeight.Normal
        )
        TexteDiscret(
                valeurCellule(cellule, cellule.avant, cellule.nature != NatureCellule.AJOUTEE),
                MaterialTheme.typography.body2, Modifier.weight(1f).padding(end = 6.dp)
        )
        Box(Modifier.weight(1f)) {
            val edition = saisie
            when {
                edition != null -> ChampTexte(
                        value = edition,
                        onValueChange = { saisie = it; saisieInvalide = false },
                        isError = saisieInvalide,
                        textStyle = MaterialTheme.typography.body2,
                        modifier = Modifier.fillMaxWidth()
                )
                ecart -> ValeurProposee(cellule, decision, retenue)
                // Fiche modifiable, rien de corrigé : la valeur actuelle est à côté
                !cellule.editable ->
                    TexteDiscret(valeurCellule(cellule, cellule.apres, true), MaterialTheme.typography.body2)
            }
        }
        Box(Modifier.width(LARGEUR_CASE), contentAlignment = Alignment.Center) {
            val edition = saisie
            if (edition != null) {
                Column {
                    BoutonCase(Icons.Default.Check, "admin.revue.validerRetouche") {
                        val valeur = lireSaisie(edition)
                        if (valeur == null) saisieInvalide = true
                        else {
                            onRetoucher(valeur)
                            saisie = null
                        }
                    }
                    BoutonCase(Icons.Default.Close, "general.cancel", couleurDiscrete()) {
                        saisie = null
                        saisieInvalide = false
                    }
                }
            } else if (cellule.retouchable && retenue && modifiable) {
                val cle = if (cellule.editable) "admin.fiches.corriger" else "admin.revue.retoucher"
                BoutonCase(Icons.Default.Edit, cle) {
                    saisie = valeurLisible(decision.retouche ?: cellule.apres).let { if (it == "—") "" else it }
                }
            }
        }
    }
}

/** Valeur proposée d'un écart, retouchée ou barrée s'il est écarté, et ce qu'il faut en savoir. */
@Composable
private fun ValeurProposee(cellule: CelluleRevue, decision: DecisionCellule, retenue: Boolean) {
    val retouche = decision.retouche?.takeIf { cellule.retouchable && retenue }
    val retiree = cellule.nature == NatureCellule.RETIREE
    val note = when {
        !retenue -> translate("admin.revue.ecarte")
        cellule.editable -> null
        retouche != null -> translate("admin.revue.retouche", valeurLisible(cellule.apres))
        cellule.nature == NatureCellule.AJOUTEE && cellule.refusable -> translate("admin.propositions.ligne.added")
        retiree -> translate("admin.propositions.ligne.removed")
        else -> null
    }
    Column {
        Text(
                valeurCellule(cellule, retouche ?: cellule.apres, !retiree),
                style = MaterialTheme.typography.body2,
                fontWeight = FontWeight.Bold,
                color = when {
                    !retenue -> couleurDiscrete()
                    retiree -> VetNutriColors.Error
                    else -> VetNutriColors.Primary
                },
                textDecoration = if (retenue) null else TextDecoration.LineThrough
        )
        if (note != null) TexteDiscret(note)
    }
}

/** Petit bouton d'une case ; [cle] : description lue par un lecteur d'écran. */
@Composable
private fun BoutonCase(icone: ImageVector, cle: String, teinte: Color = VetNutriColors.Primary, onClick: () -> Unit) =
        IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
            Icon(icone, contentDescription = translate(cle), tint = teinte)
        }
