package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.ActionMenu
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.MenuActions
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ProcedeType
import fr.vetbrain.vetnutri_mp.Data.procedeType
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureLisible
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationResumee
import fr.vetbrain.vetnutri_mp.ViewModel.nomEtape

/** Que fabriquer : un type d'aliment pour commencer, ou une fabrication à rouvrir. */
@Composable
internal fun AccueilFabrication(
    viewModel: FabricationAlimentViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier
) {
    val fabrications by viewModel.fabrications.collectAsState()
    val ouverte by viewModel.ouverte.collectAsState()
    val modifiee by viewModel.modifiee.collectAsState()
    val courante by viewModel.fabricationCourante.collectAsState()
    val nomCourant = courante?.nom ?: translate("fabrication.accueil.sansNom")
    var aSupprimer by remember { mutableStateOf<FabricationResumee?>(null) }
    // Ce qui remplacerait une saisie non enregistrée, en attente de confirmation
    var aConfirmer by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun remplacer(action: () -> Unit) {
        if (ouverte && modifiee) aConfirmer = action else action()
    }

    Column(modifier.fillMaxSize()) {
        TopBarSimple(title = translate("fabrication.titre"), onNavigateBack = onNavigateBack)
        MessagesFabrication(viewModel)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val colonnes = when {
                maxWidth >= AppSizes.breakpointWideScreen -> 4
                maxWidth >= AppSizes.breakpointCompact -> 2
                else -> 1
            }
            ColonneDefilante(Modifier.fillMaxSize().padding(horizontal = if (colonnes == 1) 8.dp else 16.dp)) {
                BandeauPedagogique()
                if (ouverte) {
                    TitreSection(translate("fabrication.accueil.enCours"))
                    LigneEnCours(nomCourant, modifiee, courante == null) { viewModel.reprendre() }
                }
                TitreSection(translate("fabrication.accueil.question"), aide = translate("fabrication.accueil.aide"))
                TypesAliment(viewModel, colonnes) { type -> remplacer { viewModel.commencer(type) } }
                Spacer(Modifier.height(6.dp))
                TitreSection(translate("fabrication.enregistrees"))
                if (fabrications.isNullOrEmpty()) Text(
                    translate(
                        if (fabrications == null) "fabrication.accueil.lecture" else "fabrication.aucuneEnregistree"
                    ),
                    fontSize = 13.sp, color = couleurDiscrete()
                )
                fabrications?.forEach { f ->
                    LigneFabricationEnregistree(f, onSupprimer = { aSupprimer = f }) {
                        if (f.uuid == courante?.uuid && !modifiee) viewModel.reprendre()
                        else remplacer { viewModel.chargerFabrication(f.uuid) }
                    }
                }
            }
        }
    }

    aConfirmer?.let { action ->
        ConfirmDialog(
            title = translate("fabrication.accueil.remplacerTitre"),
            message = translate("fabrication.accueil.remplacerTexte", nomCourant),
            confirmText = translate("fabrication.accueil.abandonner"),
            onConfirm = {
                aConfirmer = null
                action()
            },
            onDismiss = { aConfirmer = null },
            isDestructive = true
        )
    }
    aSupprimer?.let { f ->
        ConfirmDialog(
            title = translate("fabrication.supprimerTitre"),
            message = translate("fabrication.supprimerTexte", f.nom),
            confirmText = translate("general.delete"),
            onConfirm = {
                aSupprimer = null
                viewModel.supprimerFabrication(f.uuid)
            },
            onDismiss = { aSupprimer = null },
            isDestructive = true
        )
    }
}

/** Les types d'aliment, par rangées de cartes de même hauteur. */
@Composable
private fun TypesAliment(viewModel: FabricationAlimentViewModel, colonnes: Int, onChoix: (ProcedeType) -> Unit) {
    ProcedeType.entries.chunked(colonnes).forEach { rangee ->
        Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            rangee.forEach { t ->
                CarteType(viewModel, t, compact = colonnes == 1, Modifier.weight(1f).fillMaxHeight()) { onChoix(t) }
            }
        }
    }
}

/** Chaleur du produit étape par étape : la signature d'un procédé, lisible sans l'ouvrir. */
@Composable
private fun BandeChaleur(temperatures: List<Double>, modifier: Modifier) =
    Row(modifier.height(12.dp).clip(RoundedCornerShape(3.dp)), horizontalArrangement = Arrangement.spacedBy(1.dp)) {
        temperatures.forEach { Box(Modifier.weight(1f).fillMaxHeight().background(teinteChaleur(it))) }
    }

/** Un type d'aliment : température la plus haute et étapes de son procédé type. */
@Composable
private fun CarteType(
    viewModel: FabricationAlimentViewModel,
    type: ProcedeType,
    compact: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val procede = remember(type) { procedeType(type) }
    val temperatures = remember(type) { viewModel.temperaturesEtapes(procede) }
    Card(
        modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick),
        elevation = 0.dp,
        border = BorderStroke(1.dp, VetNutriColors.Primary.copy(alpha = 0.45f))
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                translate("fabrication.procede.${type.name}"),
                fontSize = 16.sp, fontWeight = FontWeight.Bold, color = VetNutriColors.PrimaryVariant
            )
            BandeChaleur(temperatures, Modifier.fillMaxWidth())
            Text(
                translate("fabrication.accueil.auPlus", nombreCourt(temperatures.maxOrNull() ?: 0.0, 0)),
                fontSize = 14.sp
            )
            if (!compact) Text(
                procede.etapes.joinToString(", ") { nomEtape(it).lowercase() }.replaceFirstChar { it.uppercase() },
                fontSize = 12.sp, lineHeight = 17.sp, color = couleurDiscrete()
            )
        }
    }
}

/** La fabrication ouverte, à reprendre là où elle en était. */
@Composable
private fun LigneEnCours(nom: String, modifiee: Boolean, nouvelle: Boolean, onReprendre: () -> Unit) {
    Card(Modifier.fillMaxWidth(), elevation = 0.dp, border = BorderStroke(1.dp, VetNutriColors.Primary)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                NomFabrication(nom)
                if (modifiee) Text(
                    translate("fabrication.atelier.nonEnregistree"), fontSize = 12.sp,
                    color = VetNutriColors.Avertissement
                )
                else if (nouvelle) Text(
                    translate("fabrication.atelier.jamaisEnregistree"), fontSize = 12.sp, color = couleurDiscrete()
                )
            }
            BoutonPrincipal(onClick = onReprendre) { Text(translate("fabrication.accueil.reprendre")) }
        }
    }
}

@Composable
private fun NomFabrication(nom: String) =
    Text(nom, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)

/** Une fabrication de la base : chaleur du procédé, espèce, nombre de matières et date. */
@Composable
private fun LigneFabricationEnregistree(f: FabricationResumee, onSupprimer: () -> Unit, onOuvrir: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onOuvrir),
        elevation = 0.dp,
        border = BorderStroke(1.dp, VetNutriColors.Filet)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp)
        ) {
            BandeChaleur(f.temperatures, Modifier.width(72.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                NomFabrication(f.nom)
                val matieres =
                    if (f.nombreMatieres == 1) "fabrication.accueil.uneMatiere" else "fabrication.accueil.matieres"
                Text(
                    listOfNotNull(
                        f.espece?.translateEnum(),
                        translate(matieres, f.nombreMatieres.toString()),
                        dateHeureLisible(f.updatedAt)
                    ).joinToString(", "),
                    fontSize = 12.sp, color = couleurDiscrete()
                )
            }
            MenuActions(
                listOf(
                    ActionMenu(translate("general.delete"), Icons.Default.Delete, onSupprimer, danger = true)
                ),
                description = translate("fabrication.accueil.actions", f.nom)
            )
        }
    }
}
