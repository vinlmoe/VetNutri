package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BufferedNumberTextField
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ClasseNotes
import fr.vetbrain.vetnutri_mp.Data.CritereBareme
import fr.vetbrain.vetnutri_mp.Data.ExamGrade
import fr.vetbrain.vetnutri_mp.Data.ExamGradeDetail
import fr.vetbrain.vetnutri_mp.Data.NOTE_MAX_PAR_DEFAUT
import fr.vetbrain.vetnutri_mp.Data.PREFIXE_COPIE_SANS_NUMERO
import fr.vetbrain.vetnutri_mp.Data.QuestionResult
import fr.vetbrain.vetnutri_mp.Data.ReussiteCritere
import fr.vetbrain.vetnutri_mp.Data.StatistiquesNotes
import fr.vetbrain.vetnutri_mp.Data.TypeCritereNotation
import fr.vetbrain.vetnutri_mp.Data.critereValide
import fr.vetbrain.vetnutri_mp.Data.criteresBareme
import fr.vetbrain.vetnutri_mp.Data.resultatNutriment
import fr.vetbrain.vetnutri_mp.Data.resultatPersonnalise
import fr.vetbrain.vetnutri_mp.ExcelPlatform.saveCsvFileForExport
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Service.ExamGradingCsvService
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.ConsultationItem
import fr.vetbrain.vetnutri_mp.ViewModel.ExamGradingViewModel
import kotlinx.coroutines.launch

private enum class TriNotes { NOM, NOTE_DESC, NOTE_ASC }

/** Taux de réussite au-delà duquel, ou au-dessous de son complément, un critère ne départage personne. */
private const val REUSSITE_QUASI_TOTALE = 0.95
private const val REUSSITE_QUASI_NULLE = 0.05
private const val COPIES_A_COMPARER = 3

/** Étape « Notes » : calcul, publication en ligne, statistiques, et note détaillée de chaque copie. */
@Composable
internal fun EtapeNotes(
    gradingViewModel: ExamGradingViewModel,
    copies: List<ConsultationItem>,
    examId: String,
    exerciseId: String,
    onOpenCopie: (String, String?) -> Unit
) {
    val rule by gradingViewModel.rule.collectAsState()
    val grades by gradingViewModel.grades.collectAsState()
    val stats by gradingViewModel.statistiques.collectAsState()
    val pointsDisponibles by gradingViewModel.pointsDisponibles.collectAsState()
    val noteMax = rule?.autoScoreMax ?: NOTE_MAX_PAR_DEFAUT

    FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 8.dp) {
        BoutonPrincipal(
            translate(
                if (grades.isEmpty()) "auto.view.crossconsultationgradingview.calculer_notes"
                else "notation.recalculer"
            ),
            onClick = { gradingViewModel.computeGrades(copies, examId, exerciseId) },
            enabled = copies.isNotEmpty() && pointsDisponibles > 0.0
        )
        OutlinedButton(onClick = { gradingViewModel.saveGrades() }, enabled = grades.isNotEmpty()) {
            IconeEtTexte(Icons.Default.Save, translate("auto.view.crossconsultationgradingview.sauver_notes"))
        }
        BoutonExportNotes(grades, "notes_${examId}_$exerciseId.csv")
    }
    when {
        copies.isEmpty() -> Text(
            translate("notation.aucuneCopie"), fontSize = 13.sp, color = VetNutriColors.Avertissement
        )
        grades.isEmpty() && pointsDisponibles > 0.0 ->
            Text(translate("notation.notesAide"), fontSize = 13.sp, color = couleurDiscrete())
    }
    rule?.let { BilanBareme(it, pointsDisponibles) }
    CarteNotesEnLigne(gradingViewModel, grades.size)
    val aNoter = grades.sumOf { g -> g.detail.questionResults.count { it.aNoter } }
    if (aNoter > 0) Text(
        translate("notation.questions.resteANoter", aNoter.toString()), fontSize = 13.sp, color = VetNutriColors.Avertissement
    )
    stats?.let { StatistiquesDesNotes(it, noteMax) }
    if (grades.isNotEmpty()) {
        val criteres = remember(rule) { rule?.let(::criteresBareme).orEmpty() }
        ListeDesNotes(gradingViewModel, grades, criteres, noteMax, onOpenCopie)
    }
}

@Composable
private fun BoutonExportNotes(grades: List<ExamGrade>, fichier: String) {
    val scope = rememberCoroutineScope()
    OutlinedButton(
        onClick = { scope.launch { saveCsvFileForExport(ExamGradingCsvService().exportGradesToCsv(grades), fichier) } },
        enabled = grades.isNotEmpty()
    ) {
        IconeEtTexte(Icons.Default.FileDownload, translate("auto.view.crossconsultationgradingview.exporter_csv"))
    }
}

/** Publication des notes des copies remises en ligne. */
@Composable
private fun CarteNotesEnLigne(gradingViewModel: ExamGradingViewModel, nbNotes: Int) {
    val synchronisation = LocalSynchronisation.current ?: return
    val trouve by gradingViewModel.examenEnLigne.collectAsState()
    val operation by gradingViewModel.operationEnLigne.collectAsState()
    val t = trouve ?: return
    val scope = rememberCoroutineScope()
    fun publier(oui: Boolean) {
        scope.launch {
            val service = synchronisation.examens() ?: return@launch
            gradingViewModel.publierNotesEnLigne(service, oui, ::libelleCritere)
        }
    }
    CarteTitree(translate("notation.enLigne.notesTitre"), aide = translate("notation.enLigne.notesAide")) {
        if (!t.dansEspaceOuvert) {
            Text(
                translate("notation.enLigne.autreEspace", t.ecoleNom),
                fontSize = 13.sp, color = VetNutriColors.Avertissement
            )
            return@CarteTitree
        }
        val publiees = t.examen.gradesPublished
        Text(
            translate(if (publiees) "notation.enLigne.notesVisibles" else "notation.enLigne.notesMasquees"),
            fontSize = 13.sp, color = if (publiees) VetNutriColors.Conforme else VetNutriColors.Avertissement
        )
        // Remises encore acceptées : les notes s'enregistrent, la publication attend la clôture
        if (t.examen.open) {
            Text(
                translate("notation.enLigne.publicationApresCloture"),
                fontSize = 13.sp, color = VetNutriColors.Avertissement
            )
        }
        FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 8.dp) {
            BoutonPrincipal(
                translate(
                    when {
                        t.examen.open -> "notation.enLigne.enregistrerNotes"
                        publiees -> "notation.enLigne.republier"
                        else -> "notation.enLigne.publier"
                    }
                ),
                onClick = { publier(true) },
                enabled = nbNotes > 0 && !operation
            )
            if (publiees) OutlinedButton(onClick = { publier(false) }, enabled = !operation) {
                Text(translate("notation.enLigne.depublier"))
            }
        }
    }
}

@Composable
private fun StatistiquesDesNotes(s: StatistiquesNotes, noteMax: Double) {
    FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 8.dp) {
        TuileNote(translate("notation.kpi.copies"), s.copies.toString())
        TuileNote(
            translate("notation.kpi.moyenne"), "${pts(s.moyenne)} / ${pts(noteMax)}",
            translate("notation.kpi.ecartType", pts(s.ecartType))
        )
        TuileNote(translate("notation.kpi.mediane"), pts(s.mediane))
        TuileNote(translate("notation.kpi.etendue"), "${pts(s.min)} – ${pts(s.max)}")
        TuileNote(translate("notation.kpi.moyenneAtteinte"), "${s.auDessusMoyenne} / ${s.copies}")
    }
    CarteTitree(translate("notation.repartition")) { HistogrammeNotes(s.histogramme) }
    if (s.reussites.isNotEmpty()) {
        CarteTitree(translate("notation.reussiteCriteres"), aide = translate("notation.reussiteAide")) {
            s.reussites.forEach { LigneReussite(it) }
        }
    }
}

@Composable
private fun TuileNote(titre: String, valeur: String, detail: String? = null) {
    val forme = RoundedCornerShape(8.dp)
    Column(
        Modifier.widthIn(min = 130.dp)
            .background(MaterialTheme.colors.surface, forme)
            .border(1.dp, VetNutriColors.Filet, forme)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(titre, fontSize = 11.sp, color = couleurDiscrete())
        Text(valeur, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = VetNutriColors.PrimaryVariant)
        if (detail != null) Text(detail, fontSize = 11.sp, color = couleurDiscrete())
    }
}

/** Une barre par classe de notes ; une classe vide garde un trait. */
@Composable
private fun HistogrammeNotes(classes: List<ClasseNotes>) {
    val max = (classes.maxOfOrNull { it.copies } ?: 1).coerceAtLeast(1)
    Row(
        Modifier.fillMaxWidth().height(140.dp), verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        classes.forEach { c ->
            Column(
                Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (c.copies > 0) Text(c.copies.toString(), fontSize = 10.sp, color = couleurDiscrete())
                Box(
                    Modifier.fillMaxWidth()
                        .fillMaxHeight((c.copies.toFloat() / max * 0.85f).coerceAtLeast(0.01f))
                        .background(
                            if (c.copies > 0) VetNutriColors.Primary else VetNutriColors.Filet,
                            RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
                        )
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        classes.forEach {
            Text(
                pts(it.de), fontSize = 10.sp, color = couleurDiscrete(), textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Taux de réussite d'un critère ; signalé si presque toutes les copies le valident, ou aucune. */
@Composable
private fun LigneReussite(r: ReussiteCritere) {
    val tropFacile = r.taux >= REUSSITE_QUASI_TOTALE
    val peuDiscriminant = r.copies >= COPIES_A_COMPARER && (tropFacile || r.taux <= REUSSITE_QUASI_NULLE)
    val forme = RoundedCornerShape(3.dp)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            libelleCritere(r.critere), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(190.dp)
        )
        Box(Modifier.weight(1f).height(10.dp).background(VetNutriColors.Primary.copy(alpha = 0.1f), forme)) {
            Box(
                Modifier.fillMaxHeight().fillMaxWidth(r.taux.toFloat())
                    .background(if (peuDiscriminant) VetNutriColors.Avertissement else VetNutriColors.Primary, forme)
            )
        }
        Text(
            "${r.valides}/${r.copies} · ${pts(r.critere.points)} pts", fontSize = 11.sp, color = couleurDiscrete(),
            modifier = Modifier.width(110.dp), textAlign = TextAlign.End
        )
    }
    if (peuDiscriminant) Text(
        translate(if (tropFacile) "notation.critereTropFacile" else "notation.critereJamaisValide"),
        fontSize = 11.sp, color = VetNutriColors.Avertissement, modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun ListeDesNotes(
    gradingViewModel: ExamGradingViewModel,
    grades: List<ExamGrade>,
    criteres: List<CritereBareme>,
    noteMax: Double,
    onOpenCopie: (String, String?) -> Unit
) {
    val ouverte by gradingViewModel.copieOuverte.collectAsState()
    var tri by remember { mutableStateOf(TriNotes.NOM) }
    val triees = remember(grades, tri) {
        when (tri) {
            TriNotes.NOM -> grades.sortedBy { it.animalName.lowercase() }
            TriNotes.NOTE_DESC -> grades.sortedByDescending { it.finalScore }
            TriNotes.NOTE_ASC -> grades.sortedBy { it.finalScore }
        }
    }
    CarteTitree(translate("auto.view.crossconsultationgradingview.notes"), action = {
        TriNotes.entries.forEach { t ->
            PuceFiltre(
                translate("notation.tri.${t.name}"), selectionnee = tri == t, onClick = { tri = t },
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }) {
        triees.forEach { grade ->
            key(grade.studentId) {
                val estOuverte = ouverte == grade.studentId
                Column(Modifier.fillMaxWidth().border(1.dp, VetNutriColors.Filet, RoundedCornerShape(6.dp))) {
                    ResumeNote(grade, noteMax, estOuverte) { gradingViewModel.basculerCopie(grade.studentId) }
                    if (estOuverte) {
                        Divider()
                        DetailNote(gradingViewModel, grade, criteres, onOpenCopie)
                    }
                }
            }
        }
    }
}

@Composable
private fun ResumeNote(grade: ExamGrade, noteMax: Double, ouverte: Boolean, onBasculer: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onBasculer)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                grade.animalName, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (grade.studentId.startsWith(PREFIXE_COPIE_SANS_NUMERO)) translate("notation.sansNumeroCourt")
                else grade.studentId,
                fontSize = 11.sp, color = couleurDiscrete()
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                "${pts(grade.finalScore)} / ${pts(noteMax)}", fontWeight = FontWeight.Bold, fontSize = 16.sp,
                color = if (grade.finalScore >= noteMax / 2) VetNutriColors.Conforme else VetNutriColors.HorsLimites
            )
            val aNoter = grade.detail.questionResults.count { it.aNoter }
            if (aNoter > 0) Text(
                translate("notation.questions.aNoter", aNoter.toString()), fontSize = 11.sp,
                color = VetNutriColors.Avertissement
            )
            val manuelle = grade.manualScore != null
            Text(
                if (manuelle) translate("notation.noteManuelleAuto", pts(grade.autoScore))
                else translate("notation.noteAuto"),
                fontSize = 10.sp, color = if (manuelle) VetNutriColors.Avertissement else couleurDiscrete()
            )
        }
        Icon(if (ouverte) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
    }
}

/** Critères du barème validés ou non par la copie, note manuelle et accès à la copie. */
@Composable
private fun DetailNote(
    gradingViewModel: ExamGradingViewModel,
    grade: ExamGrade,
    criteres: List<CritereBareme>,
    onOpenCopie: (String, String?) -> Unit
) {
    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        criteres.forEach { LigneCritere(it, grade.detail) }
        grade.detail.questionResults.forEach { q ->
            key(q.id) { LigneQuestion(q) { gradingViewModel.noterLaReponse(grade.studentId, q.id, it) } }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BufferedNumberTextField(
                value = grade.manualScore?.let(::pts).orEmpty(),
                onValueChange = { gradingViewModel.updateManualScore(grade.studentId, it.enNombre()) },
                label = { Text(translate("auto.view.crossconsultationgradingview.note_manuelle")) },
                modifier = Modifier.width(160.dp)
            )
            Text(
                translate("notation.noteManuelleAide"), fontSize = 11.sp, color = couleurDiscrete(),
                modifier = Modifier.weight(1f)
            )
            grade.animalId?.let { animalId ->
                OutlinedButton(onClick = { onOpenCopie(animalId, grade.consultationId) }) {
                    IconeEtTexte(
                        Icons.Default.Visibility, translate("notation.voirCopie"), ecart = 6.dp, taille = 12.sp
                    )
                }
            }
        }
    }
}

/** Réponse à une question, son corrigé, et ses points : proposés pour un choix, à donner pour une réponse courte. */
@Composable
private fun LigneQuestion(q: QuestionResult, onPoints: (Double?) -> Unit) {
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(q.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(
                q.answer.ifBlank { translate("notation.questions.sansReponse") }, fontSize = 13.sp,
                color = when {
                    !q.aNoter && q.points >= q.maxPoints -> VetNutriColors.Conforme
                    q.aNoter || q.points > 0.0 -> VetNutriColors.Avertissement
                    else -> VetNutriColors.HorsLimites
                }
            )
            if (q.expected.isNotBlank()) Text(
                translate("notation.questions.attendue", q.expected), fontSize = 11.sp, color = couleurDiscrete()
            )
        }
        BufferedNumberTextField(
            value = (q.manualPoints ?: q.autoPoints)?.let(::pts).orEmpty(),
            onValueChange = { texte -> onPoints(texte.enNombre()?.takeIf { it != q.autoPoints }) },
            label = { Text(translate("notation.questions.sur", pts(q.maxPoints))) },
            modifier = Modifier.width(110.dp)
        )
    }
}

@Composable
private fun LigneCritere(critere: CritereBareme, detail: ExamGradeDetail) {
    val valide = critereValide(critere, detail)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (valide) Icons.Default.Check else Icons.Default.Close, contentDescription = null,
            tint = if (valide) VetNutriColors.Conforme else VetNutriColors.HorsLimites, modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(libelleCritere(critere), fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(mesureCritere(critere, detail), fontSize = 11.sp, color = couleurDiscrete())
        Text(
            if (valide) "+${pts(critere.points)}" else "0 / ${pts(critere.points)}", fontSize = 12.sp,
            fontWeight = FontWeight.Medium, modifier = Modifier.width(70.dp), textAlign = TextAlign.End
        )
    }
}

/** Valeur mesurée sur la copie, « inconnue » si elle ne la donne pas ; vide si le critère n'est pas numérique. */
internal fun mesureCritere(critere: CritereBareme, detail: ExamGradeDetail): String {
    fun mesure(valeur: Double?, unite: String = "") =
        valeur?.let { pts(it) + unite } ?: translate("notation.mesureInconnue")
    return when (critere.type) {
        TypeCritereNotation.QUANTITE -> mesure(detail.rationQuantity, " g")
        TypeCritereNotation.DENSITE -> mesure(detail.energyDensity, " kcal/g")
        TypeCritereNotation.NUTRIMENT -> resultatNutriment(critere, detail)?.let { mesure(it.value) } ?: "—"
        TypeCritereNotation.PERSONNALISE -> resultatPersonnalise(critere, detail)?.takeIf { !it.metric.textuelle }
            ?.let { mesure(it.measuredNumber) }.orEmpty()
        else -> ""
    }
}
