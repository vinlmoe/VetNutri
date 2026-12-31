package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonColors
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentExcelRow
import fr.vetbrain.vetnutri_mp.ExcelPlatform.openCsvFileForImport
import fr.vetbrain.vetnutri_mp.ExcelPlatform.saveCsvFileForExport
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Service.AlimentExcelService
import fr.vetbrain.vetnutri_mp.Service.ExcelFoodService
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.DataB
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.launch

private const val TEXTES = "auto.view.excelimportexportcomponents"

/** Résultat d'une opération annoncé sous la section correspondante. */
private data class Annonce(val texte: String, val reussie: Boolean)

/** Contenu d'un fichier CSV et son aperçu, qui attend « Confirmer l'import ». */
private data class ImportPropose(val csv: String, val apercu: ExcelFoodService.ExcelImportResult)

/**
 * Import et export des aliments en CSV. Avec [loadFoods], l'utilisateur choisit les aliments à exporter ; sinon tous le
 * sont. Un import n'écrit rien avant la confirmation de son aperçu.
 */
@Composable
fun ExcelImportExportSection(
    modifier: Modifier = Modifier,
    excelFoodService: ExcelFoodService,
    loadFoods: (suspend () -> List<AlimentEv>)? = null,
    choisirFichierCsv: suspend () -> String? = { openCsvFileForImport() }
) {
    var exportEnCours by remember { mutableStateOf(false) }
    var importEnCours by remember { mutableStateOf(false) }
    val occupe = exportEnCours || importEnCours

    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(Modifier.fillMaxWidth(), backgroundColor = VetNutriColors.Primary.copy(alpha = 0.1f), elevation = 2.dp) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    translate("$TEXTES.import_export_excel_aliments"),
                    style = MaterialTheme.typography.h6,
                    color = VetNutriColors.Primary
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    translate("$TEXTES.cette_section_vous_permet_d_importer_et_exporter"),
                    style = MaterialTheme.typography.body2
                )
            }
        }
        SectionExport(excelFoodService, loadFoods, exportEnCours, occupe) { exportEnCours = it }
        SectionImport(excelFoodService, choisirFichierCsv, importEnCours, occupe) { importEnCours = it }
        FormatCsv()
    }
}

@Composable
private fun SectionExport(
    service: ExcelFoodService,
    lireAliments: (suspend () -> List<AlimentEv>)?,
    enCours: Boolean,
    occupe: Boolean,
    onEnCours: (Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var resultat by remember { mutableStateOf<Annonce?>(null) }
    val selection = remember {
        SelectionChargee<AlimentEv>("csvAliments.erreurChargement") { lireAliments?.invoke().orEmpty() }
    }

    fun exporter(aliments: Set<String>) {
        scope.launch {
            onEnCours(true)
            resultat = try {
                val csv =
                    if (aliments.isEmpty()) service.exportAllFoodsToCsv()
                    else service.exportSelectedFoodsToCsv(aliments)
                val enregistre = saveCsvFileForExport(csv, "aliments_export.csv")
                Annonce(
                    translate(if (enregistre) "csvAliments.exportReussi" else "csvAliments.exportNonEnregistre"),
                    enregistre
                )
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                Annonce(translate("csvAliments.erreurExport", e.messageLisible()), reussie = false)
            } finally {
                onEnCours(false)
            }
        }
    }

    CarteOperation(translate("$TEXTES.export_des_aliments")) {
        Text(
            translate("$TEXTES.exporter_tous_les_aliments_de_la_base_de_donnees"),
            style = MaterialTheme.typography.body2,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        if (selection.choisis.isNotEmpty()) Text(
            translate("csvAliments.selectionActuelle", "${selection.choisis.size}"),
            style = MaterialTheme.typography.caption,
            color = Color.Gray,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        BoutonOperation(
            texte = translate("$TEXTES.selectionner_et_exporter"),
            icone = Icons.Default.Download,
            enCours = enCours,
            actif = !occupe,
            onClick = { if (lireAliments == null) exporter(emptySet()) else scope.launch { selection.ouvrir() } }
        )
    }
    resultat?.let { CarteResultat(it, onFermer = { resultat = null }) }
    FenetreSelectionAliments(selection, action = translate("csvAliments.exporterSelection")) {
        exporter(selection.choisis)
    }
}

@Composable
private fun SectionImport(
    service: ExcelFoodService,
    choisirFichierCsv: suspend () -> String?,
    enCours: Boolean,
    occupe: Boolean,
    onEnCours: (Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var base by remember { mutableStateOf("") }
    var fusionner by remember { mutableStateOf(false) }
    var plusRecentsSeulement by remember { mutableStateOf(false) }
    var optionsOuvertes by remember { mutableStateOf(false) }
    var propose by remember { mutableStateOf<ImportPropose?>(null) }
    var resultat by remember { mutableStateOf<ExcelFoodService.ExcelImportResult?>(null) }

    /** Exécute [operation] et annonce son échec, dont le texte est la clé [cleErreur]. */
    fun operer(cleErreur: String, operation: suspend () -> Unit) = scope.launch {
        onEnCours(true)
        try {
            operation()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            resultat = ExcelFoodService.ExcelImportResult(false, translate(cleErreur, e.messageLisible()))
        } finally {
            onEnCours(false)
        }
    }

    CarteOperation(translate("$TEXTES.import_des_aliments")) {
        Text(
            translate("$TEXTES.importer_des_aliments_depuis_un_fichier_csv_une"),
            style = MaterialTheme.typography.body2,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Spacer(Modifier.height(8.dp))
        DropdownField(
            label = translate("$TEXTES.base_de_donnees_prioritaire_sur_celle_du_csv"),
            selectedValue = base,
            // "" : la base écrite dans le fichier
            options = remember { listOf("") + DataB.getAllMappings().keys.sorted() },
            onValueChange = { base = it },
            valueToString = { code ->
                if (code.isEmpty()) translate("csvAliments.baseDuFichier") else "${DataB.getDisplayName(code)} ($code)"
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        BoutonOperation(
            texte = translate("$TEXTES.importer_depuis_csv"),
            icone = Icons.Default.Upload,
            enCours = enCours,
            actif = !occupe,
            couleurs = ButtonDefaults.buttonColors(backgroundColor = VetNutriColors.Secondary),
            onClick = { optionsOuvertes = true }
        )
    }
    resultat?.let { CarteResultatImport(it, onFermer = { resultat = null }) }

    if (optionsOuvertes) DialogueOptionsImport(
        titre = translate("$TEXTES.options_d_import_csv"),
        fusionner = fusionner,
        plusRecentsSeulement = plusRecentsSeulement,
        onFermer = { optionsOuvertes = false }
    ) { fusion, recents ->
        fusionner = fusion
        plusRecentsSeulement = recents
        scope.launch {
            val csv = choisirFichierCsv()
            if (csv == null) {
                resultat = ExcelFoodService.ExcelImportResult(false, translate("csvAliments.aucunFichier"))
            } else operer("csvAliments.erreurLecture") {
                resultat = null
                // Lecture seule : l'écriture attend « Confirmer l'import »
                propose = ImportPropose(csv, service.previewCsvImport(csv, base.ifEmpty { null }))
            }
        }
    }

    propose?.let { (csv, apercu) ->
        DialogueApercu(
            apercu = apercu,
            onConfirmer = {
                // Fermé dès le clic : un second clic n'importe pas une seconde fois
                propose = null
                operer("csvAliments.erreurImport") {
                    resultat = service.importFoodsFromCsv(
                        csv,
                        base.ifEmpty { null },
                        mergeNutrients = fusionner,
                        importOnlyIfNewer = plusRecentsSeulement
                    )
                }
            },
            onAnnuler = { propose = null }
        )
    }
}

@Composable
private fun CarteOperation(titre: String, contenu: @Composable ColumnScope.() -> Unit) =
    Card(Modifier.fillMaxWidth(), elevation = 4.dp) {
        Column(Modifier.padding(16.dp)) {
            Text(titre, style = MaterialTheme.typography.h6, modifier = Modifier.padding(bottom = 8.dp))
            contenu()
        }
    }

@Composable
private fun BoutonOperation(
    texte: String,
    icone: ImageVector,
    enCours: Boolean,
    actif: Boolean,
    couleurs: ButtonColors = ButtonDefaults.buttonColors(),
    onClick: () -> Unit
) = Button(onClick = onClick, enabled = actif, modifier = Modifier.fillMaxWidth(), colors = couleurs) {
    if (enCours) CircularProgressIndicator(Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
    else Icon(icone, contentDescription = null)
    Spacer(Modifier.width(8.dp))
    Text(texte)
}

@Composable
private fun CarteResultat(
    annonce: Annonce,
    onFermer: () -> Unit,
    details: @Composable ColumnScope.() -> Unit = {}
) = Card(
    modifier = Modifier.fillMaxWidth(),
    backgroundColor = if (annonce.reussie) VetNutriColors.FondConforme else VetNutriColors.FondHorsLimites,
    elevation = 2.dp
) {
    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                annonce.texte,
                style = MaterialTheme.typography.body2,
                color = if (annonce.reussie) VetNutriColors.Conforme else VetNutriColors.HorsLimites
            )
            details()
        }
        IconButton(onClick = onFermer) {
            Icon(Icons.Default.Close, contentDescription = translate("general.close"))
        }
    }
}

@Composable
private fun CarteResultatImport(resultat: ExcelFoodService.ExcelImportResult, onFermer: () -> Unit) =
    CarteResultat(Annonce(resultat.message, resultat.success), onFermer) {
        if (resultat.importedCount > 0 || resultat.updatedCount > 0) Text(
            translate("csvAliments.bilan", "${resultat.importedCount}", "${resultat.updatedCount}"),
            style = MaterialTheme.typography.caption,
            color = Color.Gray
        )
        if (resultat.errorCount > 0) Text(
            translate("commun.nbErreurs", "${resultat.errorCount}"),
            style = MaterialTheme.typography.caption,
            color = VetNutriColors.Avertissement
        )
    }

/** Règles d'écriture du fichier et liste de ses colonnes. */
@Composable
private fun FormatCsv() = Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
    Column(Modifier.padding(16.dp)) {
        Text(
            translate("$TEXTES.format_csv_requis"),
            style = MaterialTheme.typography.subtitle1,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        listOf(
            "separateur_point_virgule",
            "encodage_utf_8",
            "premiere_ligne_en_tetes_des_colonnes",
            "listes_separees_par_des_virgules",
            "valeurs_vides_cellules_vides_ou_absence_de_valeu",
            "date_derniere_mise_a_jour_idealement_yyyy_mm_dd"
        ).forEach { Text(translate("$TEXTES.$it"), style = MaterialTheme.typography.body2) }
        Spacer(Modifier.height(8.dp))
        Text(
            translate("$TEXTES.structure_des_colonnes"),
            style = MaterialTheme.typography.subtitle2,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        AlimentExcelService.COLONNES_GENERALES.forEach { colonne ->
            Text("• $colonne", style = MaterialTheme.typography.caption)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            translate("csvAliments.colonnesNutriments", "${AlimentExcelRow.ALL_NUTRIENTS.size}"),
            style = MaterialTheme.typography.subtitle2
        )
    }
}

/** Bilan de la lecture du fichier : se confirme s'il est importable, se ferme sinon. */
@Composable
private fun DialogueApercu(
    apercu: ExcelFoodService.ExcelImportResult,
    onConfirmer: () -> Unit,
    onAnnuler: () -> Unit
) = AppAlertDialog(
    onDismissRequest = onAnnuler,
    title = {
        Text(
            translate("csvAliments.apercu"),
            style = MaterialTheme.typography.h6,
            color = if (apercu.success) VetNutriColors.Primary else VetNutriColors.Avertissement
        )
    },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(apercu.message, style = MaterialTheme.typography.body1)
            if (apercu.errorCount > 0) Text(
                translate("commun.nbErreurs", "${apercu.errorCount}"),
                style = MaterialTheme.typography.body2,
                color = VetNutriColors.Avertissement
            )
            if (apercu.errors.isNotEmpty()) {
                Text(
                    translate("$TEXTES.details_des_erreurs"),
                    style = MaterialTheme.typography.subtitle2,
                    modifier = Modifier.padding(top = 8.dp)
                )
                LazyColumn(Modifier.height(120.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(apercu.errors) { erreur ->
                        Text(
                            "• $erreur", style = MaterialTheme.typography.caption, color = VetNutriColors.Avertissement
                        )
                    }
                }
            }
        }
    },
    confirmButton = {
        if (apercu.success) BoutonPrincipal(translate("$TEXTES.confirmer_l_import"), onClick = onConfirmer)
        else BoutonPrincipal(translate("general.close"), onClick = onAnnuler)
    },
    dismissButton = {
        if (apercu.success) OutlinedButton(onClick = onAnnuler) { Text(translate(General.CANCEL)) }
    }
)

/** Options d'un import d'aliments ; [onContinuer] reçoit la fusion des nutriments et « seulement les plus récents ». */
@Composable
internal fun DialogueOptionsImport(
    titre: String,
    fusionner: Boolean,
    plusRecentsSeulement: Boolean,
    onFermer: () -> Unit,
    onContinuer: (Boolean, Boolean) -> Unit
) {
    var fusion by remember { mutableStateOf(fusionner) }
    var recents by remember { mutableStateOf(plusRecentsSeulement) }
    DialogueFormulaire(
        titre = titre,
        confirmer = translate("commun.continuer"),
        actif = true,
        onFermer = onFermer,
        onConfirmer = {
            onFermer()
            onContinuer(fusion, recents)
        }
    ) {
        LigneACocher(
            translate("$TEXTES.fusionner_les_nutriments_ne_pas_supprimer_ceux_a"),
            fusion,
            onCoche = { fusion = it }
        )
        LigneACocher(
            translate("$TEXTES.n_importer_que_si_la_date_de_derniere_mise_a_jou"),
            recents,
            onCoche = { recents = it }
        )
    }
}
