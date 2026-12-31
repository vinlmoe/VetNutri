package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.LocalTextStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Scaffold
import androidx.compose.material.ScrollableTabRow
import androidx.compose.material.Surface
import androidx.compose.material.Tab
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.MenuListe
import fr.vetbrain.vetnutri_mp.Components.OngletsTexte
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.ExcelPlatform.saveCsvFileForExport
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.NutrientUtils
import fr.vetbrain.vetnutri_mp.ViewModel.BULK_EDITABLE_CATEGORIES
import fr.vetbrain.vetnutri_mp.ViewModel.BulkReferenceEditorViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CelluleSeuil
import kotlinx.coroutines.launch

private val LARGEUR_NUTRIMENT = 170.dp
private val LARGEUR_REFERENTIEL = 130.dp

private val FOND_MODIFIE = Color(0xFFFFF9C4)
private val BORD_MODIFIE = Color(0xFFFFB300)

/** Tableau des seuils de plusieurs référentiels : un nutriment par ligne, un référentiel par colonne. */
@Composable
fun BulkReferenceEditorView(viewModel: BulkReferenceEditorViewModel, onNavigateBack: () -> Unit) {
    val references by viewModel.references.collectAsState()
    val categorie by viewModel.selectedCategory.collectAsState()
    val niveau by viewModel.selectedLevel.collectAsState()
    val incoherences by viewModel.consistencyErrors.collectAsState()
    val enCours by viewModel.loading.collectAsState()
    val erreur by viewModel.error.collectAsState()

    val nutriments = remember(categorie) { NutrientUtils.getNutrientsForCategory(categorie) }
    var filtre by remember(categorie) { mutableStateOf("") }
    val lignes = lignesTrouvees(nutriments, filtre) { listOf(it.label, nomTraduitNutriment(it)) }
    // L'en-tête et les lignes défilent ensemble
    val defilement = rememberScrollState()

    Scaffold(
        topBar = { TopBarSimple(translate("reference.editionGroupee", references.size.toString()), onNavigateBack) }
    ) { marges ->
        if (enCours) {
            Box(Modifier.fillMaxSize().padding(marges), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = VetNutriColors.Primary)
            }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(marges)) {
            if (erreur.isNotBlank()) Text(
                erreur, color = MaterialTheme.colors.error, style = MaterialTheme.typography.caption,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            if (incoherences.isNotEmpty()) BandeauIncoherences(incoherences.size, viewModel::clearConsistencyErrors)
            OngletsCategories(categorie, viewModel::selectCategory)
            OngletsTexte(
                Reflevel.entries.map { it.translateEnum() }, niveau.ordinal,
                { viewModel.selectLevel(Reflevel.entries[it]) }
            )
            FiltreNutriments(filtre) { filtre = it }
            EnTeteTableau(references, defilement, viewModel::copyColumn)
            Divider()
            if (lignes.isEmpty()) Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    if (filtre.isEmpty()) translate("editeurReferentiels.aucunNutriment")
                    else translate("editeurReferentiels.aucunNutrimentFiltre", filtre),
                    color = Color.Gray,
                    style = MaterialTheme.typography.body2
                )
            } else LignesTableau(viewModel, lignes, references, niveau, defilement, Modifier.weight(1f))
            Divider()
            BarreActions(viewModel, incoherences.size, onNavigateBack)
        }
    }
}

/** Nombre de seuils contradictoires, et la croix qui le masque. */
@Composable
private fun BandeauIncoherences(nombre: Int, onFermer: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), color = VetNutriColors.Error.copy(alpha = 0.10f)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                AppIcons.Warning, contentDescription = null, tint = VetNutriColors.Error,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                translate("reference.incoherences", nombre.toString()),
                color = VetNutriColors.Error,
                style = MaterialTheme.typography.caption,
                modifier = Modifier.weight(1f)
            )
            PetitBouton(AppIcons.Close, translate("general.close"), VetNutriColors.Error, onFermer)
        }
    }
}

@Composable
private fun PetitBouton(
    icone: ImageVector,
    description: String,
    couleur: Color,
    onClick: () -> Unit
) = IconButton(onClick = onClick, modifier = Modifier.size(24.dp)) {
    Icon(icone, contentDescription = description, tint = couleur, modifier = Modifier.size(14.dp))
}

@Composable
private fun OngletsCategories(categorie: MainNutrientEnum, onChoix: (MainNutrientEnum) -> Unit) {
    ScrollableTabRow(
        selectedTabIndex = BULK_EDITABLE_CATEGORIES.indexOf(categorie).coerceAtLeast(0),
        backgroundColor = MaterialTheme.colors.surface,
        contentColor = VetNutriColors.Primary,
        edgePadding = 0.dp
    ) {
        BULK_EDITABLE_CATEGORIES.forEach {
            Tab(
                selected = it == categorie,
                onClick = { onChoix(it) },
                text = { Text(NutrientUtils.getCategoryDisplayName(it), maxLines = 1) }
            )
        }
    }
}

@Composable
private fun FiltreNutriments(filtre: String, onFiltre: (String) -> Unit) = ChampTexte(
    value = filtre,
    onValueChange = onFiltre,
    placeholder = {
        Text(translate("auto.view.bulkreferenceeditorview.filtrer_les_nutriments"), fontSize = 12.sp)
    },
    leadingIcon = { Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
    trailingIcon = {
        if (filtre.isNotEmpty()) IconButton(onClick = { onFiltre("") }, modifier = Modifier.size(20.dp)) {
            Icon(
                AppIcons.Close, contentDescription = translate("commun.effacer"),
                modifier = Modifier.size(14.dp)
            )
        }
    },
    singleLine = true,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
)

/** Nom de chaque référentiel, et le menu qui copie sa colonne vers un autre ([onCopier] : source, cible). */
@Composable
private fun EnTeteTableau(
    references: List<ReferenceEv>,
    defilement: ScrollState,
    onCopier: (String, String) -> Unit
) {
    var source by remember { mutableStateOf<String?>(null) }
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colors.surface).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            translate("nutrientComponents.columnNutrient"),
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            modifier = Modifier.width(LARGEUR_NUTRIMENT).padding(start = 8.dp)
        )
        Row(Modifier.horizontalScroll(defilement)) {
            references.forEach { reference ->
                Row(
                    Modifier.width(LARGEUR_REFERENTIEL).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        reference.nom,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (references.size > 1) Box {
                        PetitBouton(
                            AppIcons.ContentCopy, translate("auto.view.bulkreferenceeditorview.copier_colonne"),
                            VetNutriColors.Primary
                        ) { source = reference.uuid.takeIf { it != source } }
                        MenuListe(source == reference.uuid, onFermer = { source = null }) {
                            Text(
                                translate("reference.copierVers", reference.nom),
                                style = MaterialTheme.typography.caption,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                color = Color.Gray
                            )
                            references.filter { it.uuid != reference.uuid }.forEach { cible ->
                                DropdownMenuItem(
                                    onClick = {
                                        onCopier(reference.uuid, cible.uuid)
                                        source = null
                                    }
                                ) { Text("→ ${cible.nom}") }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LignesTableau(
    viewModel: BulkReferenceEditorViewModel,
    nutriments: List<Nutrient>,
    references: List<ReferenceEv>,
    niveau: Reflevel,
    defilement: ScrollState,
    modifier: Modifier
) {
    val saisies by viewModel.editedValues.collectAsState()
    val copie by viewModel.copyVersion.collectAsState()
    val incoherences by viewModel.consistencyErrors.collectAsState()
    val enErreur = remember(incoherences) { incoherences.mapTo(HashSet()) { it.refUuid to it.nutrient } }

    LazyColumn(modifier.fillMaxWidth()) {
        items(nutriments, key = { it.label }) { nutriment ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    nomTraduitNutriment(nutriment),
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.width(LARGEUR_NUTRIMENT).padding(start = 8.dp)
                )
                Row(Modifier.horizontalScroll(defilement)) {
                    references.forEach { reference ->
                        // Relue quand la colonne vient d'être copiée ; entre-temps, le champ garde ce qui est tapé
                        var valeur by remember(reference.uuid, nutriment, niveau, copie) {
                            mutableStateOf(viewModel.getCellValue(reference.uuid, nutriment))
                        }
                        CaseSeuil(
                            valeur = valeur,
                            modifiee = CelluleSeuil(reference.uuid, nutriment, niveau) in saisies,
                            enErreur = (reference.uuid to nutriment) in enErreur,
                            onValeur = {
                                valeur = it
                                viewModel.updateCell(reference.uuid, nutriment, it)
                            }
                        )
                    }
                }
            }
            Divider(color = Color.LightGray, thickness = 0.5.dp)
        }
    }
}

/** Case du tableau : jaune si elle a changé, rouge si son seuil en contredit un autre. */
@Composable
private fun CaseSeuil(valeur: String, modifiee: Boolean, enErreur: Boolean, onValeur: (String) -> Unit) {
    val fond = when {
        enErreur -> VetNutriColors.FondHorsLimites
        modifiee -> FOND_MODIFIE
        else -> Color.Transparent
    }
    ChampTexte(
        value = valeur,
        onValueChange = onValeur,
        modifier = Modifier.width(LARGEUR_REFERENTIEL).padding(horizontal = 4.dp, vertical = 2.dp).background(fond),
        singleLine = true,
        isError = enErreur,
        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp),
        colors = TextFieldDefaults.outlinedTextFieldColors(
            unfocusedBorderColor = if (modifiee) BORD_MODIFIE else Color.Gray,
            errorBorderColor = VetNutriColors.Error
        )
    )
}

/** Vérifier, exporter, annuler, enregistrer ; un enregistrement incohérent demande confirmation. */
@Composable
private fun BarreActions(viewModel: BulkReferenceEditorViewModel, incoherences: Int, onNavigateBack: () -> Unit) {
    val portee = rememberCoroutineScope()
    var confirmer by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedButton(
            onClick = viewModel::validateConsistency,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = VetNutriColors.Error)
        ) {
            Icon(AppIcons.Warning, contentDescription = null, modifier = Modifier.size(16.dp).padding(end = 4.dp))
            Text(translate("general.validate"), fontSize = 12.sp)
        }
        OutlinedButton(
            onClick = { portee.launch { saveCsvFileForExport(viewModel.generateCsv(), "references_export.csv") } }
        ) { Text(translate("auto.view.crossconsultationgradingview.exporter_csv"), fontSize = 12.sp) }
        Spacer(Modifier.weight(1f))
        OutlinedButton(onClick = onNavigateBack) { Text(translate("general.cancel")) }
        BoutonPrincipal(translate("auto.view.bulkreferenceeditorview.enregistrer_tout")) {
            // L'écran reste ouvert si l'enregistrement échoue
            if (incoherences > 0) confirmer = true else viewModel.saveAll(onSaved = onNavigateBack)
        }
    }
    if (confirmer) ConfirmDialog(
        title = translate("auto.view.bulkreferenceeditorview.incoherences_detectees"),
        message = translate("editeurReferentiels.incoherences", "$incoherences"),
        confirmText = translate("auto.view.bulkreferenceeditorview.enregistrer_quand_meme"),
        onConfirm = {
            confirmer = false
            viewModel.saveAll(onSaved = onNavigateBack)
        },
        onDismiss = { confirmer = false }
    )
}
