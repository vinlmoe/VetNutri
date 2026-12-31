package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.SectionCategory
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.ViewModel.ConseilsViewModel

/** Nombre de tags montrés sur la carte d'un conseil ; les autres sont comptés. */
private const val TAGS_MONTRES = 3
private val OR_PRIORITE = Color(0xFFFFD700)

/**
 * Conseils enregistrés par l'utilisateur : recherche, filtre par catégorie, création (vide ou depuis un modèle). Un
 * conseil désactivé reste montré, grisé : il se réactive dans sa fiche.
 */
@Composable
fun ConseilsPersonnalisesView(
    viewModel: ConseilsViewModel,
    onEditConseil: (String) -> Unit = {},
    onCreateConseil: () -> Unit = {}
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<SectionCategory?>(null) }
    var showTemplates by remember { mutableStateOf(false) }
    var conseilToDelete by remember { mutableStateOf<HtmlSection?>(null) }

    val conseils by viewModel.conseils.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    LaunchedEffect(viewModel) { viewModel.loadConseils() }

    val filteredConseils = remember(conseils, searchQuery, selectedCategory) {
        conseils.filter {
            (selectedCategory == null || it.category == selectedCategory) &&
                Recherche.correspond(searchQuery, it.title, *it.tags.toTypedArray())
        }
    }

    EcranCatalogue({
        BoutonNouvelleFiche(translate("auto.view.conseilspersonnalisesview.ajouter_un_conseil"), onCreateConseil)
    }) {
        ChampRecherche(
            searchQuery, { searchQuery = it },
            translate("auto.view.conseilspersonnalisesview.rechercher_un_conseil")
        )
        Spacer(Modifier.height(16.dp))

        // Seules les catégories des conseils enregistrés
        val categories = remember(conseils) { conseils.map { it.category }.distinct().sortedBy { it.libelle() } }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PuceFiltre(
                translate("commun.toutes"),
                selectionnee = selectedCategory == null, onClick = { selectedCategory = null }
            )
            categories.forEach { category ->
                PuceFiltre(
                    category.libelle(),
                    selectionnee = selectedCategory == category, onClick = { selectedCategory = category }
                )
            }
        }
        Spacer(Modifier.height(16.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = { showTemplates = true }) {
                Icon(AppIcons.Library, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(translate("auto.view.conseilspersonnalisesview.templates"))
            }
        }
        Spacer(Modifier.height(16.dp))

        val filtre = searchQuery.isNotEmpty() || selectedCategory != null
        CartesCatalogue(
            filteredConseils,
            cle = { it.id },
            titre = translate("conseil.liste", filteredConseils.size.toString()),
            vide = translate(if (filtre) "conseil.aucunFiltre" else "conseil.aucun"),
            enChargement = isLoading
        ) { conseil ->
            ConseilCard(
                conseil, onEdit = { onEditConseil(conseil.id) }, onDelete = { conseilToDelete = conseil }
            )
        }
    }

    if (showTemplates) {
        TemplatesDialog(
            viewModel,
            onDismiss = { showTemplates = false },
            onSelectTemplate = { template ->
                showTemplates = false
                viewModel.createFromTemplate(template) { nouveau -> onEditConseil(nouveau.id) }
            }
        )
    }

    conseilToDelete?.let { conseil ->
        ConfirmDialog(
            title = translate("auto.view.conseilspersonnalisesview.supprimer_le_conseil"),
            message = translate("conseil.confirmerSuppression", conseil.title),
            confirmText = translate("general.delete"),
            isDestructive = true,
            onConfirm = {
                viewModel.deleteConseil(conseil.id)
                conseilToDelete = null
            },
            onDismiss = { conseilToDelete = null }
        )
    }
}

@Composable
private fun ConseilCard(conseil: HtmlSection, onEdit: () -> Unit, onDelete: () -> Unit) {
    val discret = couleurDiscrete()
    Card(
        modifier = Modifier.fillMaxWidth().alpha(if (conseil.isActive) 1f else 0.5f).clickable(onClick = onEdit),
        elevation = 4.dp,
        shape = RoundedCornerShape(8.dp),
        backgroundColor = MaterialTheme.colors.surface
    ) {
        Column(Modifier.padding(AppSizes.paddingMedium)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        conseil.title, style = MaterialTheme.typography.h6, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colors.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        conseil.category.libelle(), style = MaterialTheme.typography.caption,
                        color = VetNutriColors.Primary
                    )
                    if (!conseil.isActive) Text(
                        translate("conseil.desactive"), style = MaterialTheme.typography.caption,
                        fontWeight = FontWeight.Bold
                    )
                }
                ActionsFiche(onModifier = onEdit, onDupliquer = null, onSupprimer = onDelete)
            }
            Spacer(Modifier.height(8.dp))

            if (conseil.tags.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    conseil.tags.take(TAGS_MONTRES).forEach { EtiquetteTag(it) }
                    val autres = conseil.tags.size - TAGS_MONTRES
                    if (autres > 0) Text("+$autres", style = MaterialTheme.typography.caption, color = discret)
                }
            }
            Spacer(Modifier.height(8.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    translate("conseil.utilise", conseil.usageCount.toString()),
                    style = MaterialTheme.typography.caption, color = discret
                )
                if (conseil.priority > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Star, contentDescription = null, modifier = Modifier.size(12.dp),
                            tint = OR_PRIORITE
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            translate("conseil.priorite", conseil.priority.toString()),
                            style = MaterialTheme.typography.caption, color = discret
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EtiquetteTag(tag: String) {
    Surface(color = VetNutriColors.Primary.copy(alpha = 0.1f), shape = RoundedCornerShape(12.dp)) {
        Text(
            tag, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.caption, fontSize = 10.sp, color = VetNutriColors.Primary
        )
    }
}

/** Choix d'un modèle de conseil à copier. */
@Composable
private fun TemplatesDialog(
    viewModel: ConseilsViewModel,
    onDismiss: () -> Unit,
    onSelectTemplate: (HtmlSection) -> Unit
) {
    val templates by viewModel.templates.collectAsState()
    val isLoading by viewModel.templatesLoading.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadTemplates() }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(translate("auto.view.conseilspersonnalisesview.templates_de_conseils")) },
        text = {
            when {
                isLoading -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                templates.isEmpty() ->
                    Text(translate("auto.view.conseilspersonnalisesview.aucun_template_disponible"))
                else -> LazyColumn(Modifier.height(300.dp)) {
                    items(templates, key = { it.id }) { template ->
                        Card(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp)
                                .clickable { onSelectTemplate(template) },
                            elevation = 1.dp
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(
                                    template.title, style = MaterialTheme.typography.subtitle1,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    template.category.libelle(), style = MaterialTheme.typography.caption,
                                    color = MaterialTheme.colors.primary
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { BoutonTexte(translate("general.close"), onClick = onDismiss) }
    )
}

/** Nom traduit d'une catégorie de conseil (« Hygiène », « Activité »…). */
internal fun SectionCategory.libelle(): String = translate("sectionCategory.$name")
