package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.Bandeau
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ExamCopyImportSession
import fr.vetbrain.vetnutri_mp.ExcelPlatform.openCsvFileForImport
import fr.vetbrain.vetnutri_mp.LocalModeEnLigne
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureLisible
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.ConsultationItem
import fr.vetbrain.vetnutri_mp.ViewModel.ExamGradingViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.derniereParAnimal
import fr.vetbrain.vetnutri_mp.openJsonFilesContent
import kotlinx.coroutines.launch

private const val ERREURS_MONTREES = 10

/** Étape « Copies » : les trois façons de les importer, le suivi des imports et les copies présentes. */
@Composable
internal fun EtapeCopies(
    analysisViewModel: CrossConsultationAnalysisViewModel,
    gradingViewModel: ExamGradingViewModel,
    examId: String,
    exerciseId: String,
    copies: List<ConsultationItem>,
    onOpenCopie: (String, String?) -> Unit
) {
    val importEnCours by gradingViewModel.isImportingBins.collectAsState()
    val onImportees = {
        analysisViewModel.loadConsultations()
        gradingViewModel.loadGrades(examId, exerciseId)
    }

    // Copies remises en ligne (compte connecté : version web, ou application associée à un compte)
    val synchronisation = LocalSynchronisation.current
    val sessionOuverte = synchronisation?.etat?.collectAsState()?.value?.sessionOuverte == true
    if (synchronisation != null && sessionOuverte) {
        CarteCopiesEnLigne(gradingViewModel, examId, exerciseId, synchronisation, importEnCours, onImportees)
    }
    CarteLotJson(gradingViewModel, examId, exerciseId, importEnCours, onImportees)
    // Version web : les liens jsonbin du CSV Moodle ne se téléchargent pas (appels limités au
    // serveur de l'application) ; seul le lot de fichiers JSON est proposé.
    if (!LocalModeEnLigne.current) {
        CarteCsvMoodle(gradingViewModel, examId, exerciseId, importEnCours, onImportees)
    }
    SuiviDesImports(gradingViewModel, importEnCours)
    CopiesPresentes(copies, onOpenCopie)
}

/** Source « Copies remises en ligne » : examen de l'école aux mêmes identifiants, chargement des copies. */
@Composable
private fun CarteCopiesEnLigne(
    gradingViewModel: ExamGradingViewModel,
    examId: String,
    exerciseId: String,
    synchronisation: SynchronisationService,
    importEnCours: Boolean,
    onImportees: () -> Unit
) {
    val trouve by gradingViewModel.examenEnLigne.collectAsState()
    val operation by gradingViewModel.operationEnLigne.collectAsState()
    val scope = rememberCoroutineScope()
    val chercher: () -> Unit = {
        scope.launch {
            synchronisation.examens()?.let {
                gradingViewModel.chercherExamenEnLigne(
                    it, examId, exerciseId, synchronisation.etat.value.espace?.id
                )
            }
        }
    }
    LaunchedEffect(examId, exerciseId) { chercher() }
    CarteTitree(translate("notation.enLigne.titre"), aide = translate("notation.enLigne.aide"), action = {
        if (operation) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = VetNutriColors.Primary)
        }
        TextButton(onClick = chercher, enabled = !operation) {
            Text(translate("general.search"), fontSize = 12.sp)
        }
    }) {
        val t = trouve
        if (t == null) {
            Text(
                translate("notation.enLigne.aucunExamen", examId, exerciseId),
                fontSize = 13.sp, color = VetNutriColors.Avertissement
            )
            return@CarteTitree
        }
        Text(
            translate("notation.enLigne.examenTrouve", t.examen.title, t.ecoleNom, t.examen.submissions.toString()),
            fontSize = 13.sp, color = VetNutriColors.Conforme
        )
        // Copies (identité des étudiants comprise) chargées seulement dans l'espace de l'école
        if (!t.dansEspaceOuvert) {
            Text(
                translate("notation.enLigne.autreEspace", t.ecoleNom),
                fontSize = 13.sp, color = VetNutriColors.Avertissement
            )
        } else {
            BoutonImport(translate("notation.enLigne.charger"), enabled = !importEnCours && !operation) {
                val service = synchronisation.examens() ?: return@BoutonImport
                gradingViewModel.chargerCopiesEnLigne(service) {
                    onImportees()
                    chercher()
                }
            }
        }
    }
}

/** Bouton qui importe des copies par [importer], dans la portée de l'écran. */
@Composable
private fun BoutonImport(texte: String, enabled: Boolean, importer: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    BoutonPrincipal(onClick = { scope.launch { importer() } }, enabled = enabled) {
        IconeEtTexte(Icons.Default.Upload, texte, tailleIcone = 18.dp, ecart = 6.dp)
    }
}

@Composable
private fun Option(texte: String, cochee: Boolean, onCoche: (Boolean) -> Unit) =
    LigneACocher(cochee, onCoche) { Text(texte, fontSize = 13.sp) }

/** Import d'un lot de fichiers JSON, rattachés ou non à l'examen. */
@Composable
private fun CarteLotJson(
    gradingViewModel: ExamGradingViewModel,
    examId: String,
    exerciseId: String,
    importEnCours: Boolean,
    onImportees: () -> Unit
) {
    var rattacher by remember { mutableStateOf(true) }
    CarteTitree(translate("notation.lotJsonTitre"), aide = translate("notation.lotJsonAide")) {
        Option(translate("notation.rattacher", examId, exerciseId), rattacher) { rattacher = it }
        BoutonImport(translate("notation.lotJsonBouton"), enabled = !importEnCours) {
            val fichiers = openJsonFilesContent() ?: return@BoutonImport
            gradingViewModel.importerLotJson(fichiers, examId, exerciseId, rattacher, onImportees)
        }
    }
}

/** Import des copies désignées par les liens jsonbin d'un CSV de Moodle. */
@Composable
private fun CarteCsvMoodle(
    gradingViewModel: ExamGradingViewModel,
    examId: String,
    exerciseId: String,
    importEnCours: Boolean,
    onImportees: () -> Unit
) {
    var forcer by remember { mutableStateOf(false) }
    var horsLigne by remember { mutableStateOf(false) }
    CarteTitree(
        translate("auto.view.crossconsultationgradingview.import_copies_jsonbin_csv_moodle"),
        aide = translate("notation.importAide")
    ) {
        FlowRow(mainAxisSpacing = 16.dp, crossAxisSpacing = 4.dp) {
            Option(translate("auto.view.crossconsultationgradingview.forcer_refresh"), forcer) { forcer = it }
            Option(translate("auto.view.crossconsultationgradingview.hors_ligne"), horsLigne) { horsLigne = it }
        }
        BoutonImport(
            translate("auto.view.crossconsultationgradingview.importer_csv_de_bins"), enabled = !importEnCours
        ) {
            val csv = openCsvFileForImport() ?: return@BoutonImport
            gradingViewModel.importFromMoodleCsv(
                csvContent = csv, examId = examId, exerciseId = exerciseId,
                forceRefresh = forcer, offlineOnly = horsLigne, onCompleted = onImportees
            )
        }
    }
}

/** Progression, bilan et journal du dernier import, et imports précédents, quel que soit leur mode. */
@Composable
private fun SuiviDesImports(gradingViewModel: ExamGradingViewModel, importEnCours: Boolean) {
    val progression by gradingViewModel.importProgress.collectAsState()
    val journal by gradingViewModel.importLogs.collectAsState()
    val derniere by gradingViewModel.lastImportSession.collectAsState()
    val precedentes by gradingViewModel.importSessionHistory.collectAsState()
    if (!importEnCours && derniere == null && journal.isEmpty() && precedentes.isEmpty()) return

    CarteTitree(translate("notation.suiviImports")) {
        if (importEnCours) LinearProgressIndicator(
            progress = progression.toFloat(), color = VetNutriColors.Primary, modifier = Modifier.fillMaxWidth()
        )
        derniere?.let { BilanImport(it) }
        if (journal.isNotEmpty()) JournalImport(journal)
        if (precedentes.isNotEmpty()) {
            Text(
                translate("auto.view.crossconsultationgradingview.imports_precedents"), fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
            precedentes.take(HISTORIQUE_MONTRE).forEach { s ->
                LigneHistorique(
                    "${dateHeureLisible(s.importedAtEpochMs)} • ${s.sourceFileName} • ${s.successCount}/${s.total}"
                ) { gradingViewModel.selectImportSession(s.sessionId) }
            }
        }
    }
}

@Composable
private fun BilanImport(session: ExamCopyImportSession) {
    Text(
        translate(
            "auto.view.crossconsultationgradingview.last_import_summary",
            session.successCount.toString(), session.total.toString(), session.errorCount.toString()
        ),
        fontSize = 13.sp,
        color = if (session.errorCount > 0) VetNutriColors.Avertissement else VetNutriColors.Conforme
    )
    session.entries.filter { !it.success }.take(ERREURS_MONTREES).forEach { e ->
        val copie = listOf(e.prenom, e.nom).filter { it.isNotBlank() }.joinToString(" ").ifBlank { e.binId }
        Text("• $copie${deuxPoints()} ${e.error}", fontSize = 12.sp, color = VetNutriColors.HorsLimites)
    }
}

@Composable
private fun JournalImport(lignes: List<String>) {
    var ouvert by remember { mutableStateOf(false) }
    TextButton(onClick = { ouvert = !ouvert }) {
        Text(
            translate("auto.view.crossconsultationgradingview.logs_import_arg", lignes.size.toString()),
            fontSize = 12.sp
        )
        Icon(
            if (ouvert) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null,
            modifier = Modifier.size(16.dp)
        )
    }
    if (ouvert) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 160.dp)) {
        items(lignes) { Text(it, fontSize = 11.sp, color = couleurDiscrete()) }
    }
}

/** Copies de l'exercice dans la base ; numéros d'étudiant absents ou en double signalés. */
@Composable
private fun CopiesPresentes(copies: List<ConsultationItem>, onOpenCopie: (String, String?) -> Unit) {
    val parAnimal = remember(copies) { copies.derniereParAnimal().sortedBy { it.animalName.lowercase() } }
    val numeros = remember(parAnimal) { parAnimal.map { it.studentIdentifier.orEmpty().trim() } }
    val doublons = remember(numeros) {
        numeros.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
    }
    val sansNumero = numeros.count { it.isEmpty() }

    CarteTitree(
        translate("notation.copiesTitre", parAnimal.size.toString()), aide = translate("notation.copiesAide")
    ) {
        if (parAnimal.isEmpty()) {
            Text(translate("notation.aucuneCopie"), fontSize = 13.sp, color = VetNutriColors.Avertissement)
            return@CarteTitree
        }
        if (sansNumero > 0) Bandeau(
            translate("notation.sansNumero", sansNumero.toString()), VetNutriColors.Avertissement, Icons.Default.Warning
        )
        if (doublons.isNotEmpty()) Bandeau(
            translate("notation.doublons", doublons.joinToString()), VetNutriColors.Avertissement, Icons.Default.Warning
        )
        parAnimal.forEach { LigneCopie(it, onOpenCopie) }
    }
}

@Composable
private fun LigneCopie(copie: ConsultationItem, onOpenCopie: (String, String?) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            copie.animalName, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f),
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(
            copie.studentIdentifier?.ifBlank { null } ?: "—", fontSize = 12.sp, color = couleurDiscrete(),
            modifier = Modifier.width(110.dp)
        )
        Text(
            translate("crossConsultation.nbRations", copie.rationCount.toString()), fontSize = 12.sp,
            color = couleurDiscrete(), modifier = Modifier.width(80.dp), textAlign = TextAlign.End
        )
        IconButton(
            onClick = { onOpenCopie(copie.animalId, copie.consultationId) }, modifier = Modifier.size(32.dp)
        ) {
            Icon(
                Icons.Default.Visibility, contentDescription = translate("notation.voirCopie"),
                tint = VetNutriColors.Primary, modifier = Modifier.size(18.dp)
            )
        }
    }
}
