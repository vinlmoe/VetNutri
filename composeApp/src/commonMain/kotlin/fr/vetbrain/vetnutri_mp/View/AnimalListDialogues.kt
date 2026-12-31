package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.AlertDialog
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.CaseACocher
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.JournalImport
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalList
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Settings
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Service.ShareLink
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.rememberCopierTexte
import fr.vetbrain.vetnutri_mp.View.Components.QRCodeScannerView
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalListViewModel

// Fenêtres de la liste des animaux : export de la copie, import d'un partage, tri et filtres

/** Contenu d'une fenêtre, en colonne aérée. */
@Composable
private fun Paragraphes(contenu: @Composable ColumnScope.() -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = contenu)

/** Export de la copie d'examen en cours : ne se referme pas. */
@Composable
internal fun DialogueExportEnCours() = AlertDialog(
    onDismissRequest = {},
    title = { Text(translate(AnimalList.EXPORT_EXAM_TITLE)) },
    text = {
        Paragraphes {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(translate(AnimalList.EXPORT_EXAM_IN_PROGRESS))
        }
    },
    confirmButton = {}
)

/** Code à donner pour la copie exportée, ou pourquoi l'export a échoué. */
@Composable
internal fun DialogueResultatExport(export: Result<ShareLink>, onFermer: () -> Unit) {
    val copier = rememberCopierTexte()
    val lien = export.getOrNull()
    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text(translate(AnimalList.EXPORT_EXAM_TITLE)) },
        text = {
            Paragraphes {
                if (lien != null) {
                    Text(translate(AnimalList.EXPORT_EXAM_SUCCESS))
                    Text(lien.binId, style = MaterialTheme.typography.subtitle1, color = VetNutriColors.Primary)
                    Text(translate(AnimalList.EXPORT_EXAM_NOTE))
                } else Text(
                    text = export.exceptionOrNull()?.message ?: translate(AnimalList.EXPORT_EXAM_ERROR),
                    color = MaterialTheme.colors.error
                )
            }
        },
        confirmButton = { BoutonPrincipal(translate(General.OK), onClick = onFermer) },
        dismissButton = {
            if (lien != null) OutlinedButton(onClick = { copier(lien.binId) }) { Text(translate(General.COPY)) }
        }
    )
}

/** Code ou adresse d'un partage à importer, écrit ou lu dans un QR code. */
@Composable
internal fun DialogueImportRapide(onFermer: () -> Unit, onImporter: (String) -> Unit) {
    var lien by remember { mutableStateOf("") }
    var lecteurOuvert by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onFermer,
        title = { Text(translate(AnimalList.QUICK_IMPORT_TITLE)) },
        text = {
            Paragraphes {
                Text(translate(Settings.JSONBIN_MESSAGE), style = MaterialTheme.typography.body2)
                ChampTexte(
                    value = lien,
                    onValueChange = { lien = it },
                    label = { Text(translate(Settings.JSONBIN_LABEL)) },
                    placeholder = { Text(translate(Settings.JSONBIN_PLACEHOLDER)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedButton(onClick = { lecteurOuvert = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(translate(AnimalList.SCAN_QR))
                }
            }
        },
        confirmButton = {
            BoutonPrincipal(translate(General.IMPORT), enabled = lien.isNotBlank()) { onImporter(lien.trim()) }
        },
        dismissButton = { TextButton(onClick = onFermer) { Text(translate(General.CANCEL)) } }
    )

    if (lecteurOuvert) AlertDialog(
        onDismissRequest = { lecteurOuvert = false },
        title = { Text(translate(AnimalList.SCAN_QR)) },
        text = {
            Box(Modifier.fillMaxWidth().height(360.dp)) {
                QRCodeScannerView(
                    onCodeScanned = { code ->
                        lien = code
                        lecteurOuvert = false
                    },
                    onClose = { lecteurOuvert = false },
                    modifier = Modifier.fillMaxSize()
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = { lecteurOuvert = false }) { Text(translate(General.CANCEL)) }
        }
    )
}

/** Avancement d'un import, puis son bilan ; [onBilanFerme] reçoit vrai s'il est refermé par « OK ». */
@Composable
internal fun DialoguesDImport(viewModel: AnimalListViewModel, onBilanFerme: (Boolean) -> Unit) {
    val enCours by viewModel.isApiImporting.collectAsState()
    val avancement by viewModel.apiImportProgress.collectAsState()
    val journal by viewModel.apiImportLogs.collectAsState()
    val bilan by viewModel.importResult.collectAsState()

    if (enCours) AppAlertDialog(
        onDismissRequest = {},
        title = { Text(translate(Settings.IMPORT_RUNNING)) },
        text = {
            Paragraphes {
                LinearProgressIndicator(progress = avancement.toFloat())
                JournalImport(journal)
            }
        },
        confirmButton = {}
    )

    val resultat = bilan ?: return
    fun fermer(valide: Boolean) {
        viewModel.resetImportResult()
        onBilanFerme(valide)
    }
    AppAlertDialog(
        onDismissRequest = { fermer(valide = false) },
        title = { Text(translate(AnimalList.IMPORT_RESULT_TITLE)) },
        text = {
            when (resultat) {
                is AnimalListViewModel.ImportResult.Success -> Column {
                    Text(translate(AnimalList.IMPORT_TOTAL_COUNT, resultat.count.toString()))
                    Text(translate("commun.nbImportes", resultat.count.toString()))
                    if (resultat.conseils > 0)
                        Text(translate("commun.nbConseils", resultat.conseils.toString()))
                }
                is AnimalListViewModel.ImportResult.Error -> Paragraphes {
                    Text(
                        text = translate("commun.erreurDetail", resultat.message),
                        color = MaterialTheme.colors.error
                    )
                    JournalImport(journal, erreursSeulement = true)
                }
            }
        },
        confirmButton = { BoutonPrincipal(translate(General.OK)) { fermer(valide = true) } }
    )
}

private val LARGEUR_CASE = 72.dp

/** Ordre de la liste, dossiers d'examen (hors examen) et mots-clés à garder ou à écarter. */
@Composable
internal fun DialogueTriEtFiltres(viewModel: AnimalListViewModel, enExamen: Boolean, onFermer: () -> Unit) {
    val tri by viewModel.sortOrder.collectAsState()
    val dossiersExamen by viewModel.showExamDossiers.collectAsState()

    AppAlertDialog(
        onDismissRequest = onFermer,
        title = { Text(translate(AnimalList.SORT_AND_FILTERS)) },
        text = {
            Column(Modifier.width(520.dp).height(520.dp)) {
                TitreDePartie(AnimalList.SORT_SECTION_TITLE, premiere = true)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(
                        AnimalList.SORT_LAST_CONSULTATION to AnimalListViewModel.AnimalSortOrder.LAST_CONSULTATION,
                        AnimalList.SORT_NAME_ASC to AnimalListViewModel.AnimalSortOrder.NAME_ASC,
                        AnimalList.SORT_AGE to AnimalListViewModel.AnimalSortOrder.AGE
                    ).forEach { (cle, ordre) ->
                        LigneRadio(choisi = tri == ordre, onChoisir = { viewModel.setSortOrder(ordre) }) {
                            Text(translate(cle))
                        }
                    }
                }
                if (!enExamen) {
                    TitreDePartie(AnimalList.EXAMS_SECTION_TITLE)
                    LigneACocher(dossiersExamen, viewModel::setShowExamDossiers, Modifier.fillMaxWidth()) {
                        Icon(
                            imageVector = AppIcons.ViewList,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                            tint = if (dossiersExamen) VetNutriColors.Secondary else LocalContentColor.current
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(translate(AnimalList.SHOW_EXAM_DOSSIERS))
                    }
                }
                TitreDePartie(AnimalList.KEYWORD_FILTER_TITLE)
                FiltreMotsCles(viewModel)
            }
        },
        confirmButton = { TextButton(onClick = onFermer) { Text(translate(General.CLOSE)) } },
        dismissButton = {
            TextButton(
                onClick = {
                    viewModel.clearKeywordFilters()
                    viewModel.setShowExamDossiers(false)
                }
            ) { Text(translate(General.RESET)) }
        }
    )
}

/** Titre d'une partie de la fenêtre, séparée de la précédente par un trait. */
@Composable
private fun TitreDePartie(cle: String, premiere: Boolean = false) {
    if (!premiere) Divider(Modifier.padding(vertical = 12.dp))
    Text(translate(cle), style = MaterialTheme.typography.subtitle1)
    Spacer(Modifier.height(6.dp))
}

/** Mots-clés des consultations : chacun peut être exigé ou écarté, pas les deux. */
@Composable
private fun ColumnScope.FiltreMotsCles(viewModel: AnimalListViewModel) {
    val motsCles by viewModel.availableKeywords.collectAsState()
    val inclus by viewModel.keywordIncludeIds.collectAsState()
    val exclus by viewModel.keywordExcludeIds.collectAsState()
    val tries = remember(motsCles) { motsCles.sortedBy { it.label.lowercase() } }

    if (tries.isEmpty()) {
        Text(translate(AnimalList.KEYWORD_FILTER_EMPTY))
        return
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(AnimalList.KEYWORD_FILTER_INCLUDE, AnimalList.KEYWORD_FILTER_EXCLUDE).forEach {
            Text(translate(it), Modifier.width(LARGEUR_CASE), style = MaterialTheme.typography.caption)
        }
    }
    Spacer(Modifier.height(8.dp))
    LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
        items(tries, key = { it.uuid }, contentType = { "mot-cle" }) { motCle ->
            val id = motCle.uuid
            fun filtrer(garder: Boolean = false, ecarter: Boolean = false) = viewModel.setKeywordFilters(
                if (garder) inclus + id else inclus - id,
                if (ecarter) exclus + id else exclus - id
            )
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(LARGEUR_CASE)) {
                    CaseACocher(id in inclus, { filtrer(garder = it) })
                }
                Box(Modifier.width(LARGEUR_CASE)) {
                    CaseACocher(id in exclus, { filtrer(ecarter = it) })
                }
                Text(motCle.label, style = MaterialTheme.typography.body1)
            }
            Divider(color = Color.LightGray.copy(alpha = 0.3f))
        }
    }
}
