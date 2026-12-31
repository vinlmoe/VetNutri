package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CaseACocher
import fr.vetbrain.vetnutri_mp.Components.TexteErreur
import fr.vetbrain.vetnutri_mp.LocalModeEnLigne
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.ChoixConflit
import fr.vetbrain.vetnutri_mp.Sync.ChoixDeChamps
import fr.vetbrain.vetnutri_mp.Sync.ConflitSync
import fr.vetbrain.vetnutri_mp.Sync.EtatConflit
import fr.vetbrain.vetnutri_mp.Sync.LigneDeRation
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Sync.TypeConflit
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AvertissementFermeture
import fr.vetbrain.vetnutri_mp.Utils.dateHeureLisible
import fr.vetbrain.vetnutri_mp.ViewModel.ConflitATraiter
import fr.vetbrain.vetnutri_mp.ViewModel.ConflitsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel

/**
 * En tête de l'application, sur tous les écrans : une même donnée a été modifiée ici et sur un
 * autre poste, l'utilisateur doit choisir. Reste affiché tant qu'il ne l'a pas fait. Une fiche
 * gardée malgré sa suppression n'est qu'une information, qui se masque.
 */
@Composable
fun BandeauConflits(synchronisation: SynchronisationService) {
    val etat by synchronisation.etat.collectAsState()
    var ouvert by remember(synchronisation) { mutableStateOf(false) }
    var suppressionsMasquees by remember(synchronisation) { mutableStateOf(0) }

    // Version web : les versions à choisir ne sont que dans la page.
    val aRetenir = LocalModeEnLigne.current && etat.conflitsADecider > 0
    DisposableEffect(aRetenir) {
        AvertissementFermeture.actif = aRetenir
        onDispose { AvertissementFermeture.actif = false }
    }

    val texte = when {
        etat.conflitsADecider == 1 -> translate("sync.conflits.bandeau.un")
        etat.conflitsADecider > 1 -> translate("sync.conflits.bandeau.plusieurs", etat.conflitsADecider.toString())
        etat.suppressionsEcartees > suppressionsMasquees -> translate("sync.conflits.bandeau.suppression")
        else -> null
    }
    if (texte != null) {
        Row(
                Modifier.fillMaxWidth().background(VetNutriColors.Attention)
                        .padding(horizontal = AppSizes.paddingMedium, vertical = AppSizes.paddingXSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            Text(
                    texte, Modifier.weight(1f), color = Color.White,
                    style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium
            )
            OutlinedButton(
                    onClick = { ouvert = true },
                    border = BorderStroke(1.dp, Color.White),
                    colors = ButtonDefaults.outlinedButtonColors(
                            backgroundColor = Color.Transparent, contentColor = Color.White
                    )
            ) { Text(translate(if (etat.conflitsADecider > 0) "sync.conflits.choisir" else "commun.voir")) }
            if (etat.conflitsADecider == 0) {
                TextButton(
                        onClick = { suppressionsMasquees = etat.suppressionsEcartees },
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White)
                ) { Text(translate("commun.masquer")) }
            }
        }
    }
    if (ouvert) DialogueConflits(synchronisation) { ouvert = false }
}

/** Conflits pas encore consultés : les deux versions côte à côte et le choix. */
@Composable
fun DialogueConflits(synchronisation: SynchronisationService, onFermer: () -> Unit) {
    val viewModel = rememberViewModel(synchronisation) { ConflitsViewModel(synchronisation) }
    val ecran by viewModel.ecran.collectAsState()
    var montres by remember { mutableStateOf(false) }
    LaunchedEffect(ecran.charge, ecran.conflits.isEmpty()) {
        if (ecran.conflits.isNotEmpty()) montres = true
        // Le dernier vient d'être traité.
        else if (ecran.charge && montres && ecran.erreur == null) onFermer()
    }
    Dialog(onDismissRequest = onFermer, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
                Modifier.padding(AppSizes.paddingSmall).widthIn(max = 760.dp).fillMaxWidth(),
                shape = MaterialTheme.shapes.medium, elevation = 24.dp
        ) {
            Column(
                    Modifier.fillMaxWidth().padding(AppSizes.paddingMedium),
                    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                Text(translate("sync.conflits.dialogue.titre"), style = MaterialTheme.typography.h6)
                Text(translate("sync.conflits.dialogue.explication"), style = MaterialTheme.typography.body2)
                ecran.erreur?.let { TexteErreur(it) }
                if (ecran.charge && ecran.conflits.isEmpty()) {
                    Text(translate("sync.conflits.aucun"), style = MaterialTheme.typography.body2)
                }
                LazyColumn(
                        Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
                ) {
                    items(ecran.conflits, key = { it.conflit.id }) { c ->
                        CarteConflit(c, libre = ecran.enCours == null) { choix, colonnes ->
                            viewModel.trancher(c.conflit, choix, colonnes)
                        }
                    }
                }
                Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall, Alignment.End)
                ) {
                    if (ecran.conflits.any { !it.conflit.aDecider }) {
                        BoutonTexte(translate("sync.conflits.marquerVus"), onClick = viewModel::marquerVus)
                    }
                    val aDecider = ecran.conflits.any { it.conflit.aDecider }
                    BoutonTexte(
                            translate(if (aDecider) "commun.plusTard" else "general.close"), onClick = onFermer
                    )
                }
            }
        }
    }
}

/**
 * Un conflit : d'où il vient, les deux versions champ par champ et les choix possibles ; [onChoix]
 * reçoit aussi les colonnes à reprendre de la version écartée.
 */
@Composable
internal fun CarteConflit(c: ConflitATraiter, libre: Boolean, onChoix: (ChoixConflit, Set<String>) -> Unit) {
    val ration = c.conflit.type == TypeConflit.RATION_DOUBLE
    // Champs repris : tous, jusqu'à ce que l'utilisateur en retire.
    var retires by remember(c.conflit.id) { mutableStateOf(emptySet<Set<String>>()) }
    val repris = c.detail.champs.map { it.colonnes }.filter { it !in retires }
    fun choix(choix: ChoixConflit) = onChoix(choix, emptySet())

    Card(Modifier.fillMaxWidth(), elevation = AppSizes.cardElevationSmall) {
        Column(
                Modifier.padding(AppSizes.paddingSmall),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)
        ) {
            Text(c.titre, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Bold)
            Text(provenance(c.conflit), style = MaterialTheme.typography.caption)
            when (c.detail.etat) {
                EtatConflit.INFORMATION -> Unit
                EtatConflit.DISPARUE -> {
                    Text(translate("sync.conflits.disparue"), style = MaterialTheme.typography.body2)
                    BoutonsDeChoix {
                        BoutonContour(translate("sync.conflits.marquerVu"), libre) { choix(ChoixConflit.GARDER) }
                    }
                }
                EtatConflit.IDENTIQUES -> {
                    Text(
                            translate(if (ration) "sync.conflits.rationsIdentiques" else "sync.conflits.identiques"),
                            style = MaterialTheme.typography.body2
                    )
                    BoutonsDeChoix {
                        if (ration) {
                            BoutonContour(translate("sync.conflits.garderLesDeux"), libre) {
                                choix(ChoixConflit.GARDER_LES_DEUX)
                            }
                            BoutonPrincipal(translate("sync.conflits.retirerSeconde"), enabled = libre) {
                                choix(ChoixConflit.GARDER)
                            }
                        } else {
                            BoutonContour(translate("sync.conflits.marquerVu"), libre) { choix(ChoixConflit.GARDER) }
                        }
                    }
                }
                EtatConflit.A_TRANCHER -> {
                    VersionsEnRegard(c, ration, retires) { groupe, garde ->
                        retires = if (garde) retires - setOf(groupe) else retires + setOf(groupe)
                    }
                    if (!ration && c.detail.champs.size > 1) {
                        Text(translate("sync.conflits.champsReprise"), style = MaterialTheme.typography.caption)
                    }
                    BoutonsDeChoix {
                        if (ration) {
                            BoutonContour(translate("sync.conflits.garderLesDeux"), libre) {
                                choix(ChoixConflit.GARDER_LES_DEUX)
                            }
                            BoutonContour(translate("sync.conflits.garderRationEnregistree"), libre) {
                                choix(ChoixConflit.GARDER)
                            }
                            BoutonPrincipal(translate("sync.conflits.garderMaRation"), enabled = libre) {
                                choix(ChoixConflit.REPRENDRE)
                            }
                        } else {
                            BoutonContour(translate("sync.conflits.garderEnregistree"), libre) {
                                choix(ChoixConflit.GARDER)
                            }
                            BoutonPrincipal(
                                    translate("sync.conflits.reprendreMaVersion"),
                                    enabled = libre && repris.isNotEmpty()
                            ) {
                                onChoix(ChoixConflit.REPRENDRE, repris.flatten().toSet())
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Les deux versions, en colonnes ou l'une sous l'autre ; une case par groupe de colonnes quand il y a
 * plusieurs champs à reprendre ([retires] : ceux que l'utilisateur ne reprend pas).
 */
@Composable
private fun VersionsEnRegard(
        c: ConflitATraiter, ration: Boolean, retires: Set<Set<String>>, onRepris: (Set<String>, Boolean) -> Unit
) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val etroit = maxWidth < 480.dp
    val seul = ration || c.detail.champs.size == 1
    Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)) {
        if (!etroit) {
            Row {
                if (!seul) Spacer(Modifier.width(LARGEUR_CASE))
                LigneComparee(
                        "", translate("sync.conflits.enregistree"), translate("sync.conflits.votreVersion"),
                        etroit = false, entete = true
                )
            }
            Divider()
        }
        c.detail.champs.forEach { groupe ->
            GroupeDeChamps(groupe, etroit, repris = groupe.colonnes !in retires, seul = seul) {
                onRepris(groupe.colonnes, it)
            }
        }
        c.detail.composition.forEach { LigneDeComposition(it, etroit) }
    }
}

/** Case à cocher d'un champ : cible tactile, et retrait de l'en-tête des colonnes. */
private val LARGEUR_CASE = 48.dp

/** Qui a modifié la même chose, et quand ; pour une simple information, ce qui s'est passé. */
private fun provenance(c: ConflitSync): String {
    val auteur = c.auteur ?: translate("sync.conflits.auteurInconnu")
    val quand = dateHeureLisible(c.dateAuteur ?: c.createdAt)
    return when {
        c.type == TypeConflit.RATION_DOUBLE -> translate("sync.conflits.provenance.ration", auteur, quand)
        c.aDecider -> translate("sync.conflits.provenance.champs", auteur, quand)
        c.type == TypeConflit.SUPPRESSION && c.gardee == "local" ->
            translate("sync.conflits.provenance.supprimeeAilleurs", auteur, quand)
        c.type == TypeConflit.SUPPRESSION -> translate("sync.conflits.provenance.supprimeeIci", auteur, quand)
        else -> translate("sync.conflit." + c.type) + " · " + dateHeureLisible(c.createdAt)
    }
}

/** Champs repris ensemble ; la case disparaît quand il n'y a qu'un choix ([seul]). */
@Composable
private fun GroupeDeChamps(
        groupe: ChoixDeChamps, etroit: Boolean, repris: Boolean, seul: Boolean, onRepris: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (!seul) {
            CaseACocher(repris, onRepris, Modifier.size(LARGEUR_CASE))
        }
        Column(Modifier.weight(1f)) {
            groupe.differences.forEach { LigneComparee(it.libelle, it.actuelle, it.ecartee, etroit) }
        }
    }
}

@Composable
private fun LigneDeComposition(ligne: LigneDeRation, etroit: Boolean) {
    val absent = translate("sync.valeur.absent")
    LigneComparee(ligne.libelle, ligne.actuelle ?: absent, ligne.ecartee ?: absent, etroit, differe = ligne.differe)
}

/** Une donnée dans les deux versions : en colonnes, ou l'une sous l'autre sur un téléphone. */
@Composable
private fun LigneComparee(
        libelle: String,
        actuelle: String,
        ecartee: String,
        etroit: Boolean,
        entete: Boolean = false,
        differe: Boolean = true
) {
    val style = MaterialTheme.typography.body2
    val graisse = if (entete || differe) FontWeight.Medium else FontWeight.Normal
    val couleur = if (differe) Color.Unspecified else Color.Gray
    if (etroit) {
        Column(Modifier.fillMaxWidth().padding(vertical = AppSizes.paddingTiny)) {
            Text(libelle, style = MaterialTheme.typography.caption, color = Color.Gray)
            if (differe) {
                Text("${translate("sync.conflits.enregistree")}${deuxPoints()} $actuelle", style = style)
                Text(
                        "${translate("sync.conflits.votreVersion")}${deuxPoints()} $ecartee",
                        style = style, fontWeight = graisse
                )
            } else Text(actuelle, style = style, color = couleur)
        }
    } else {
        Row(
                Modifier.fillMaxWidth().padding(vertical = AppSizes.paddingTiny),
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            Text(libelle, Modifier.weight(0.8f), style = style, color = Color.Gray)
            Text(actuelle, Modifier.weight(1f), style = style, fontWeight = graisse, color = couleur)
            Text(ecartee, Modifier.weight(1f), style = style, fontWeight = graisse, color = couleur)
        }
    }
}

@Composable
private fun BoutonsDeChoix(contenu: @Composable () -> Unit) = FlowRow(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall, Alignment.End)
) { contenu() }
