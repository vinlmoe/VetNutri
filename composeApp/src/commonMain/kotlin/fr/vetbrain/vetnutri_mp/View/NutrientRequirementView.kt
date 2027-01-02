package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.ExtendedFloatingActionButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonListe
import fr.vetbrain.vetnutri_mp.Components.CaseACocher
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.StadePhysio
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.NewReference
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.nomAvecStatut
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.ReferenceEvViewModel
import kotlinx.coroutines.launch

/**
 * Liste des référentiels. « Sélectionner » coche ceux de l'espèce et du stade filtrés, pour les ouvrir ensemble dans
 * l'éditeur groupé ([onBulkEdit]).
 */
@Composable
fun NutrientRequirementView(
    viewModel: ReferenceEvViewModel,
    onEditReference: (String) -> Unit,
    onCreateReference: () -> Unit,
    onBulkEdit: (List<String>) -> Unit
) {
    val references by viewModel.allReferences.collectAsState()
    val enChargement by viewModel.loading.collectAsState()
    val scope = rememberCoroutineScope()
    var recherche by remember { mutableStateOf("") }
    var enSelection by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var filtreEspece by remember { mutableStateOf<Espece?>(null) }
    var filtreStade by remember { mutableStateOf<StadePhysio?>(null) }
    var aSupprimer by remember { mutableStateOf<ReferenceEv?>(null) }
    val trouves = lignesTrouvees(references, recherche) {
        val maladie = if (it.maladie) it.nomMaladie else null
        listOf(it.nom, it.espece.translateEnum(), it.stadePhysio.translateEnum(), maladie)
    }

    LaunchedEffect(Unit) { viewModel.loadAllReferences() }

    // Un filtre ajoute ses référentiels à la sélection ; il n'en retire pas
    LaunchedEffect(filtreEspece, filtreStade, enSelection) {
        if (enSelection) selection += references
            .filter {
                (filtreEspece == null || it.espece == filtreEspece) &&
                    (filtreStade == null || it.stadePhysio == filtreStade)
            }
            .map { it.uuid }
    }

    EcranCatalogue(
        bouton = {
            if (selection.isEmpty()) BoutonNouvelleFiche(translate("food_edit.biblio.add_button"), onCreateReference)
            else ExtendedFloatingActionButton(
                text = { Text(translate("referentiels.editerSelection", "${selection.size}")) },
                onClick = { onBulkEdit(selection.toList()) },
                backgroundColor = VetNutriColors.Primary,
                contentColor = VetNutriColors.OnPrimary
            )
        }
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ChampRecherche(
                recherche, { recherche = it },
                translate("auto.view.nutrientrequirementview.rechercher_une_reference"), Modifier.weight(1f)
            )
            Spacer(Modifier.width(AppSizes.paddingSmall))
            OutlinedButton(
                onClick = {
                    enSelection = !enSelection
                    selection = emptySet()
                    filtreEspece = null
                    filtreStade = null
                },
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = if (enSelection) VetNutriColors.Primary else Color.Gray
                )
            ) { Text(translate(if (enSelection) "general.cancel" else "commun.selectionner")) }
        }
        if (enSelection) FiltresSelection(
            espece = filtreEspece,
            onEspece = { filtreEspece = it },
            stade = filtreStade,
            onStade = { filtreStade = it },
            onVider = { selection = emptySet() }.takeIf { selection.isNotEmpty() }
        )
        Spacer(Modifier.height(AppSizes.paddingMedium))
        CartesCatalogue(
            fiches = trouves,
            cle = { it.uuid },
            titre = if (selection.isEmpty()) translate("referentiels.disponibles", "${trouves.size}")
            else translate("referentiels.disponiblesSelection", "${trouves.size}", "${selection.size}"),
            vide = if (recherche.isEmpty()) translate("referentiels.aucun")
            else translate("referentiels.aucunFiltre", recherche),
            enChargement = enChargement
        ) { reference ->
            val id = reference.uuid
            CarteReferentiel(
                reference = reference,
                coche = if (enSelection) id in selection else null,
                onCocher = { selection = if (id in selection) selection - id else selection + id },
                onEdit = { onEditReference(id) }
            ) {
                ActionsFiche(
                    onModifier = { onEditReference(id) },
                    onDupliquer = { scope.launch { viewModel.duplicateReference(reference) } },
                    onSupprimer = { aSupprimer = reference },
                    texteModifier = translate("auto.view.nutrientrequirementview.editer_la_reference"),
                    texteDupliquer = translate("auto.view.nutrientrequirementview.dupliquer_la_reference"),
                    texteSupprimer = translate("consultation.edit.ref.delete_tooltip")
                )
            }
        }
    }

    SuppressionFiche(
        table = "REFERENCE_EV",
        fiche = aSupprimer,
        cle = { it.uuid },
        message = { translate("referentiels.confirmerSuppression", it.nom) },
        onFermer = { aSupprimer = null },
        onSupprimer = { scope.launch { viewModel.deleteReference(it.uuid) } }
    )
}

/** Espèce et stade dont les référentiels s'ajoutent à la sélection ; [onVider] : null si elle est vide. */
@Composable
private fun FiltresSelection(
    espece: Espece?,
    onEspece: (Espece?) -> Unit,
    stade: StadePhysio?,
    onStade: (StadePhysio?) -> Unit,
    onVider: (() -> Unit)?
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = AppSizes.paddingSmall),
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            translate("auto.view.nutrientrequirementview.filtrer"),
            style = MaterialTheme.typography.body2, color = Color.Gray
        )
        BoutonListe(
            libelle = espece?.nomAvecStatut() ?: translate("animal.species"),
            options = listOf(null) + Espece.parStatut,
            texte = { it?.nomAvecStatut() ?: translate("commun.toutes") },
            onChoix = onEspece,
            modifier = Modifier.widthIn(min = 100.dp)
        )
        BoutonListe(
            libelle = stade?.translateEnum() ?: translate("reference.filtreStade"),
            options = listOf(null) + StadePhysio.entries,
            texte = { it?.translateEnum() ?: translate("commun.tous") },
            onChoix = onStade,
            modifier = Modifier.widthIn(min = 100.dp)
        )
        if (onVider != null) TextButton(onClick = onVider) {
            Text(translate("auto.view.nutrientrequirementview.tout_deselectionner"))
        }
    }
}

/**
 * Nom, espèce, stade et équations manquantes d'un référentiel. Pendant une sélection ([coche] non null), un appui le
 * coche au lieu de l'ouvrir et les [actions] disparaissent.
 */
@Composable
private fun CarteReferentiel(
    reference: ReferenceEv,
    coche: Boolean?,
    onCocher: () -> Unit,
    onEdit: () -> Unit,
    actions: @Composable () -> Unit
) {
    val discret = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
    val manquantes = equationsManquantes(reference)
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = if (coche == null) onEdit else onCocher),
        elevation = AppSizes.cardElevationNormal,
        backgroundColor =
            if (coche == true) VetNutriColors.Primary.copy(alpha = 0.08f) else MaterialTheme.colors.surface
    ) {
        Row(Modifier.padding(AppSizes.paddingMedium), verticalAlignment = Alignment.CenterVertically) {
            if (coche != null) CaseACocher(coche, { onCocher() }, Modifier.padding(end = AppSizes.paddingSmall))
            Column(Modifier.weight(1f)) {
                Text(reference.nom, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Bold)
                if (manquantes.isNotEmpty()) Surface(
                    modifier = Modifier.padding(top = 6.dp),
                    color = VetNutriColors.Error.copy(alpha = 0.12f),
                    contentColor = VetNutriColors.Error,
                    shape = MaterialTheme.shapes.small
                ) {
                    Text(
                        "${manquantes.size} ${translate(NewReference.NOT_DEFINED)}",
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.caption,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    translate("reference.espece", reference.espece.nomAvecStatut()),
                    style = MaterialTheme.typography.body2, color = discret
                )
                Text(
                    translate("reference.stade", reference.stadePhysio.translateEnum()),
                    style = MaterialTheme.typography.body2, color = discret
                )
                if (reference.maladie) Text(
                    translate("reference.maladie", reference.nomMaladie),
                    style = MaterialTheme.typography.caption, color = VetNutriColors.Error
                )
                if (manquantes.isNotEmpty()) Text(
                    "${translate(NewReference.NOT_DEFINED)}${deuxPoints()} ${manquantes.joinToString()}",
                    style = MaterialTheme.typography.caption, color = VetNutriColors.Error
                )
            }
            if (coche == null) actions()
        }
    }
}

/** Noms des équations d'énergie sans expression ; un besoin complémentaire (maladie) n'en demande aucune. */
private fun equationsManquantes(reference: ReferenceEv): List<String> =
    if (reference.maladie) emptyList()
    else listOf(
        reference.equationBW to NewReference.EQ_METABOLIC_WEIGHT,
        reference.equationBEE to NewReference.EQ_BEE,
        reference.equationDEcom to NewReference.EQ_DECOM,
        reference.equationDEraw to NewReference.EQ_DERAW
    ).filter { (equation, _) -> equation?.equationScript.isNullOrBlank() }.map { (_, cle) -> translate(cle) }
