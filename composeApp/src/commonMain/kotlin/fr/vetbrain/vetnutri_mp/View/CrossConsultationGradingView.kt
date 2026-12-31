package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Save
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.Bandeau
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ExamenDisponible
import fr.vetbrain.vetnutri_mp.Data.examensDisponibles
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ExamGradingViewModel
import fr.vetbrain.vetnutri_mp.exportJsonToFile
import fr.vetbrain.vetnutri_mp.openJsonFileContent
import kotlinx.coroutines.launch

/** Étapes de la notation, dans l'ordre de travail. */
private enum class EtapeNotation { COPIES, ANALYSE, BAREME, NOTES }

private fun EtapeNotation.titre(): String = translate("notation.etape.$name")

private fun String?.designe(id: String): Boolean = this?.trim().equals(id, ignoreCase = true)

/**
 * Notation d'un exercice d'examen : choix de l'examen parmi les copies présentes, import des copies
 * (CSV Moodle de liens jsonbin), analyse des distributions pour fixer les seuils, barème et notes.
 */
@Composable
fun CrossConsultationGradingView(
    analysisViewModel: CrossConsultationAnalysisViewModel,
    gradingViewModel: ExamGradingViewModel,
    onNavigateBack: () -> Unit,
    /** Ouvre la copie (fiche de l'animal) en lecture seule ; son retour ramène ici. */
    onOpenCopie: (animalId: String, consultationId: String?) -> Unit = { _, _ -> }
) {
    val allItems by analysisViewModel.allItems.collectAsState()
    val rule by gradingViewModel.rule.collectAsState()
    val grades by gradingViewModel.grades.collectAsState()
    val message by gradingViewModel.message.collectAsState()
    val metricDistributions by gradingViewModel.metricDistributions.collectAsState()
    val pointsDisponibles by gradingViewModel.pointsDisponibles.collectAsState()

    // État gardé par le ViewModel : il survit à l'ouverture d'une copie puis au retour
    val examId by gradingViewModel.examIdCourant.collectAsState()
    val exerciseId by gradingViewModel.exerciseIdCourant.collectAsState()
    val etapeIndex by gradingViewModel.etape.collectAsState()
    val etape = EtapeNotation.entries[etapeIndex.coerceIn(EtapeNotation.entries.indices)]
    val examen = examId.trim()
    val exercice = exerciseId.trim()
    val idsValides = examen.isNotEmpty() && exercice.isNotEmpty()

    LaunchedEffect(Unit) { if (allItems.isEmpty()) analysisViewModel.loadConsultations() }

    val examens = remember(allItems) {
        examensDisponibles(allItems.map { Triple(it.examId, it.examExerciseId, it.animalId) })
    }
    // Un seul examen présent : il est choisi d'office
    LaunchedEffect(examens) {
        if (examId.isBlank() && exerciseId.isBlank()) {
            examens.singleOrNull()?.let { gradingViewModel.choisirExamen(it.examId, it.exerciseId) }
        }
    }
    val copies = remember(allItems, examen, exercice) {
        if (!idsValides) emptyList()
        else allItems.filter { it.examId.designe(examen) && it.examExerciseId.designe(exercice) }
    }
    val animaux = remember(copies) { copies.map { it.animalId }.toSet() }

    // Changer d'examen recharge son barème et ses notes ; revenir d'une copie ne recharge rien
    LaunchedEffect(examen, exercice) { gradingViewModel.chargerExamenSiNouveau(examId, exerciseId) }
    LaunchedEffect(etape, copies.size) {
        if (etape == EtapeNotation.ANALYSE && copies.isNotEmpty()) gradingViewModel.runRmdLikeAnalysis(copies)
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TopBarSimple(
            title = translate("auto.view.crossconsultationgradingview.notation_examen"),
            onNavigateBack = onNavigateBack
        )
        // En-tête fixe : examen, message et étapes restent visibles quand le contenu défile
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = AppSizes.paddingMedium)
                .padding(top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExamenANoter(analysisViewModel, gradingViewModel, examens, examId, exerciseId, animaux)
            message?.takeIf { it.isNotBlank() }?.let { texte ->
                Bandeau(texte, VetNutriColors.PrimaryVariant, Icons.Default.Info) {
                    gradingViewModel.clearMessage()
                }
            }
            if (idsValides) {
                val faites = buildSet {
                    if (animaux.isNotEmpty()) add(EtapeNotation.COPIES)
                    if (metricDistributions.isNotEmpty()) add(EtapeNotation.ANALYSE)
                    if (pointsDisponibles > 0.0) add(EtapeNotation.BAREME)
                    if (grades.isNotEmpty()) add(EtapeNotation.NOTES)
                }
                BarreEtapes(etape, faites) { gradingViewModel.choisirEtape(it.ordinal) }
            }
        }
        Divider()
        if (!idsValides) {
            Text(
                translate("notation.choisirExamen"), color = couleurDiscrete(), fontSize = 13.sp,
                modifier = Modifier.padding(AppSizes.paddingMedium)
            )
            return@Column
        }
        // Une position de défilement par étape : changer d'étape repart du haut
        key(etape) {
            Column(
                modifier = Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = AppSizes.paddingMedium, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (etape) {
                    EtapeNotation.COPIES ->
                        EtapeCopies(analysisViewModel, gradingViewModel, examen, exercice, copies, onOpenCopie)
                    EtapeNotation.ANALYSE -> EtapeAnalyse(gradingViewModel, copies, animaux.size)
                    EtapeNotation.BAREME -> EtapeBareme(gradingViewModel, copies)
                    EtapeNotation.NOTES -> EtapeNotes(gradingViewModel, copies, examen, exercice, onOpenCopie)
                }
                NavigationEtapes(etape) { gradingViewModel.choisirEtape(it.ordinal) }
                if (rule == null) {
                    Text(translate("notation.chargementBareme"), color = couleurDiscrete(), fontSize = 12.sp)
                }
            }
        }
    }
}

/** Choix de l'examen, sauvegarde de sa notation dans un fichier et reprise d'un fichier. */
@Composable
private fun ExamenANoter(
    analysisViewModel: CrossConsultationAnalysisViewModel,
    gradingViewModel: ExamGradingViewModel,
    examens: List<ExamenDisponible>,
    examId: String,
    exerciseId: String,
    animaux: Set<String>
) {
    val occupe by gradingViewModel.sauvegardeEnCours.collectAsState()
    val scope = rememberCoroutineScope()
    // Saisie libre : pour importer les copies d'un examen absent de la base
    var saisieLibre by remember { mutableStateOf(examens.isEmpty()) }
    LaunchedEffect(examens.isEmpty()) { if (examens.isEmpty()) saisieLibre = true }
    val idsValides = examId.isNotBlank() && exerciseId.isNotBlank()

    Card(Modifier.fillMaxWidth(), elevation = 0.dp, border = BorderStroke(1.dp, VetNutriColors.Filet)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    translate("notation.examen"), fontWeight = FontWeight.Bold, color = VetNutriColors.PrimaryVariant,
                    modifier = Modifier.weight(1f)
                )
                if (occupe) CircularProgressIndicator(
                    Modifier.size(18.dp), strokeWidth = 2.dp, color = VetNutriColors.Primary
                )
                TextButton(
                    onClick = {
                        scope.launch {
                            val json = gradingViewModel.dossierNotationJson(animaux) ?: return@launch
                            val fichier = "notation_${examId.trim()}_${exerciseId.trim()}.json"
                            gradingViewModel.signalerSauvegarde(exportJsonToFile(json, fichier))
                        }
                    },
                    enabled = !occupe && idsValides
                ) { IconeEtTexte(Icons.Default.Save, translate("notation.sauvegarder"), taille = 12.sp) }
                TextButton(
                    onClick = {
                        scope.launch {
                            val texte = openJsonFileContent() ?: return@launch
                            gradingViewModel.restaurerDossier(texte) { analysisViewModel.loadConsultations() }
                        }
                    },
                    enabled = !occupe
                ) { IconeEtTexte(Icons.Default.FolderOpen, translate("notation.reprendre"), taille = 12.sp) }
                if (examens.isNotEmpty()) {
                    TextButton(onClick = { saisieLibre = !saisieLibre }) {
                        Text(
                            translate(if (saisieLibre) "notation.choisirDansListe" else "notation.autreExamen"),
                            fontSize = 12.sp
                        )
                    }
                }
            }
            ChoixExamen(examens, examId, exerciseId, saisieLibre, gradingViewModel::choisirExamen)
            if (idsValides) {
                Text(
                    translate("notation.nbCopies", animaux.size.toString()), fontSize = 12.sp,
                    color = if (animaux.isNotEmpty()) VetNutriColors.Conforme else VetNutriColors.Avertissement
                )
            }
        }
    }
}

/** Examen choisi dans la liste de ceux des copies présentes, ou identifiants saisis ([saisieLibre]). */
@Composable
private fun ChoixExamen(
    examens: List<ExamenDisponible>,
    examId: String,
    exerciseId: String,
    saisieLibre: Boolean,
    onChoix: (String, String) -> Unit
) {
    if (!saisieLibre) {
        DropdownField(
            label = translate("notation.examenExercice"),
            selectedValue = examens.firstOrNull {
                it.examId.designe(examId.trim()) && it.exerciseId.designe(exerciseId.trim())
            },
            options = examens,
            onValueChange = { onChoix(it.examId, it.exerciseId) },
            valueToString = { translate("notation.examenOption", it.examId, it.exerciseId, it.copies.toString()) },
            modifier = Modifier.fillMaxWidth()
        )
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChampTexte(
            value = examId,
            onValueChange = { onChoix(it, exerciseId) },
            label = { Text(translate("auto.view.crossconsultationgradingview.id_examen")) },
            modifier = Modifier.weight(1f),
            singleLine = true
        )
        ChampTexte(
            value = exerciseId,
            onValueChange = { onChoix(examId, it) },
            label = { Text(translate("animal.examExerciseId")) },
            modifier = Modifier.weight(1f),
            singleLine = true
        )
    }
    if (examens.isEmpty()) Text(translate("notation.aucunExamen"), fontSize = 12.sp, color = couleurDiscrete())
}

/** Étapes numérotées, cliquables ; une coche marque une étape faite. */
@Composable
private fun BarreEtapes(courante: EtapeNotation, faites: Set<EtapeNotation>, onChoix: (EtapeNotation) -> Unit) {
    val forme = RoundedCornerShape(18.dp)
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        EtapeNotation.entries.forEach { e ->
            val active = e == courante
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clip(forme)
                    .background(if (active) VetNutriColors.Primary else MaterialTheme.colors.surface)
                    .border(1.dp, if (active) VetNutriColors.Primary else VetNutriColors.Filet, forme)
                    .clickable { onChoix(e) }
                    .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp)
            ) {
                PastilleEtape(e, active, faite = e in faites)
                Spacer(Modifier.width(8.dp))
                Text(
                    e.titre(), fontSize = 13.sp, color = if (active) Color.White else MaterialTheme.colors.onSurface
                )
            }
        }
    }
}

@Composable
private fun PastilleEtape(etape: EtapeNotation, active: Boolean, faite: Boolean) {
    val fond = when {
        active -> Color.White
        faite -> VetNutriColors.Conforme
        else -> VetNutriColors.Primary.copy(alpha = 0.12f)
    }
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(22.dp).clip(CircleShape).background(fond)) {
        if (faite && !active) {
            Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        } else {
            Text(
                (etape.ordinal + 1).toString(), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = VetNutriColors.PrimaryVariant
            )
        }
    }
}

@Composable
private fun NavigationEtapes(etape: EtapeNotation, onChoix: (EtapeNotation) -> Unit) {
    val precedente = EtapeNotation.entries.getOrNull(etape.ordinal - 1)
    val suivante = EtapeNotation.entries.getOrNull(etape.ordinal + 1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        if (precedente != null) {
            OutlinedButton(onClick = { onChoix(precedente) }) {
                Text(translate("auto.view.crossconsultationgradingview.precedent"))
            }
        } else Spacer(Modifier.width(1.dp)) // garde « Suivant » à droite
        if (suivante != null) {
            BoutonPrincipal(translate("notation.suivant", suivante.titre()), onClick = { onChoix(suivante) })
        }
    }
}
