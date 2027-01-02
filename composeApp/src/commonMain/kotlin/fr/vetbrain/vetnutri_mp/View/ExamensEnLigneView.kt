package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Tab
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.AdaptiveTabRow
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.AttenteBarre
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.CarteMessage
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Examens.DatesExamens
import fr.vetbrain.vetnutri_mp.Examens.EcoleEtudiant
import fr.vetbrain.vetnutri_mp.Examens.EtatExamen
import fr.vetbrain.vetnutri_mp.Examens.ExamenEnLigne
import fr.vetbrain.vetnutri_mp.Examens.ExamenEtudiant
import fr.vetbrain.vetnutri_mp.Examens.GroupeEtudiants
import fr.vetbrain.vetnutri_mp.Examens.NotePubliee
import fr.vetbrain.vetnutri_mp.Examens.SaisieExamen
import fr.vetbrain.vetnutri_mp.Examens.groupesAEnvoyer
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.ViewModel.EcranExamens
import fr.vetbrain.vetnutri_mp.ViewModel.ExamensEnLigneViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import kotlin.time.Clock

/** Validité (jours) et nombre d'inscriptions d'une clé d'étudiants. */
private const val JOURS_CLE_ETUDIANTS = 30
private const val INSCRIPTIONS_CLE_ETUDIANTS = 500

/** Note arrondie au centième, sans zéro final. */
private fun noteSur(score: Double, maximum: Double): String = translate("examens.note", pts(score), pts(maximum))

@Composable
private fun TextePetit(texte: String, couleur: Color = Color.Unspecified) =
    Text(texte, fontSize = 12.sp, color = couleur)

/** Texte de remplacement d'une liste vide. */
@Composable
private fun TexteVide(cle: String, couleur: Color = couleurDiscrete()) =
    Text(translate(cle), fontSize = 13.sp, color = couleur)

/** Action d'un examen ; [cle] : son libellé. */
@Composable
private fun ActionExamen(
    cle: String,
    enabled: Boolean = true,
    couleur: Color = Color.Unspecified,
    onClick: () -> Unit
) = TextButton(onClick = onClick, enabled = enabled) { TextePetit(translate(cle), couleur) }

@Composable
private fun ChampCourt(valeur: String, onValeur: (String) -> Unit, cle: String, largeur: Dp) =
    ChampTexte(
        value = valeur, onValueChange = onValeur, singleLine = true,
        label = { Text(translate(cle)) }, modifier = Modifier.width(largeur)
    )

/**
 * Notation d'examen en ligne : onglet Étudiant (écoles, examens ouverts, remise, note publiée) et
 * onglet Enseignant (école, étudiants, examens, copies, publication des notes).
 * Sans compte connecté, l'écran explique où se connecter.
 */
@Composable
fun ExamensEnLigneView(
    viewModel: ExamensEnLigneViewModel,
    onNavigateBack: () -> Unit,
    /** Ouvre la notation sur l'examen (identifiants d'examen et d'exercice). */
    onOuvrirNotation: (String, String) -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TopBarSimple(title = translate("examens.titre"), onNavigateBack = onNavigateBack) {
            ActionsExamens(viewModel)
        }
        ContenuExamens(viewModel, onOuvrirNotation)
    }
}

/** Indicateur de chargement et « Actualiser » des examens, pour une barre du haut. */
@Composable
fun ActionsExamens(viewModel: ExamensEnLigneViewModel) {
    val ecran by viewModel.ecran.collectAsState()
    AttenteBarre(ecran.chargement)
    IconButton(onClick = { viewModel.charger() }) {
        Icon(
            Icons.Default.Refresh, contentDescription = translate("commun.actualiser"),
            tint = VetNutriColors.Primary
        )
    }
}

/** Examens en ligne sans barre du haut : onglets Étudiant / Enseignant (section Organisation). */
@Composable
fun ContenuExamens(viewModel: ExamensEnLigneViewModel, onOuvrirNotation: (String, String) -> Unit) {
    val ecran by viewModel.ecran.collectAsState()
    var onglet by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { viewModel.charger() }
    // Un enseignant arrive sur son onglet
    LaunchedEffect(ecran.ecolesEnseignantes.isNotEmpty(), ecran.ecoles.isEmpty()) {
        if (ecran.ecolesEnseignantes.isNotEmpty() && ecran.ecoles.isEmpty()) onglet = 1
    }

    Column(Modifier.fillMaxSize()) {
        if (ecran.disponible == false) {
            Text(
                translate("examens.indisponible"), modifier = Modifier.padding(AppSizes.paddingMedium),
                color = couleurDiscrete()
            )
            return@Column
        }
        val onglets = listOf("examens.onglet.etudiant", "examens.onglet.enseignant")
        AdaptiveTabRow(selectedTabIndex = onglet, tabCount = onglets.size) {
            onglets.forEachIndexed { i, cle ->
                Tab(selected = onglet == i, onClick = { onglet = i }, text = { Text(translate(cle)) })
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CarteMessage(ecran.message, ecran.erreur, viewModel::effacerMessage)
            if (onglet == 0) OngletEtudiant(viewModel, ecran)
            else OngletEnseignant(viewModel, ecran, onOuvrirNotation)
        }
    }
}

/** Carte d'un examen, pour l'étudiant comme pour l'enseignant : titre, état, puis [contenu]. */
@Composable
private fun CarteExamen(
    titre: String,
    status: String,
    open: Boolean,
    opensAt: String,
    contenu: @Composable ColumnScope.() -> Unit
) {
    Card(
        Modifier.fillMaxWidth(), elevation = 0.dp,
        border = BorderStroke(1.dp, VetNutriColors.Primary.copy(alpha = 0.15f))
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(titre, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                EtatExamenPuce(status, open, opensAt)
            }
            contenu()
        }
    }
}

@Composable
private fun PeriodeExamen(ouverture: String, cloture: String) =
    TextePetit(translate("examens.periode", dateHeureIsoLisible(ouverture), dateHeureIsoLisible(cloture)))

@Composable
private fun OngletEtudiant(viewModel: ExamensEnLigneViewModel, ecran: EcranExamens) {
    var cle by remember { mutableStateOf("") }
    CarteTitree(translate("examens.mesEcoles"), aide = translate("examens.mesEcolesAide")) {
        if (ecran.ecoles.isEmpty()) TexteVide("examens.aucuneEcole", VetNutriColors.Avertissement)
        ecran.ecoles.forEach { ecole -> key(ecole.workspaceId) { EcoleDeLEtudiant(ecole, viewModel) } }
        FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 4.dp) {
            ChampCourt(cle, { cle = it }, "examens.cleEcole", 320.dp)
            BoutonPrincipal(
                translate("examens.rejoindre"),
                onClick = {
                    viewModel.rejoindreEcole(cle)
                    cle = ""
                },
                enabled = cle.isNotBlank() && !ecran.chargement
            )
        }
    }
    CarteTitree(translate("examens.mesExamens"), aide = translate("examens.mesExamensAide")) {
        if (ecran.examensEtudiant.isEmpty()) TexteVide("examens.aucunExamen")
        ecran.examensEtudiant.forEach { ExamenVuEtudiant(it) }
    }
}

/** École où l'étudiant est inscrit : son numéro, qu'il peut corriger, et le départ. */
@Composable
private fun EcoleDeLEtudiant(ecole: EcoleEtudiant, viewModel: ExamensEnLigneViewModel) {
    var numero by remember(ecole.studentNumber) { mutableStateOf(ecole.studentNumber.orEmpty()) }
    var aQuitter by remember { mutableStateOf(false) }
    if (aQuitter) ConfirmDialog(
        title = translate("examens.quitterEcole"),
        message = translate("examens.quitterEcole.confirmer", ecole.name),
        confirmText = translate("examens.quitterEcole"),
        onConfirm = {
            aQuitter = false
            viewModel.quitterEcole(ecole.workspaceId)
        },
        onDismiss = { aQuitter = false },
        isDestructive = true
    )
    Column(Modifier.fillMaxWidth()) {
        Text(ecole.name, fontWeight = FontWeight.Medium)
        ecole.closingAt?.let {
            TextePetit(translate("examens.ecoleFerme", dateHeureIsoLisible(it)), VetNutriColors.HorsLimites)
        }
        FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 4.dp) {
            ChampCourt(numero, { numero = it }, "examens.numeroEtudiant", 220.dp)
            TextButton(onClick = { viewModel.definirNumero(ecole.workspaceId, numero) }) {
                Text(translate("general.save"))
            }
            TextButton(onClick = { aQuitter = true }) {
                Text(translate("examens.quitterEcole"), color = VetNutriColors.HorsLimites)
            }
        }
    }
}

@Composable
private fun EtatExamenPuce(status: String, open: Boolean, opensAt: String) {
    val (cle, couleur) = when {
        open -> "examens.etat.ouvert" to VetNutriColors.Conforme
        // Dates ISO en UTC : l'ordre du texte est celui du temps
        status == EtatExamen.PUBLIE && opensAt > Clock.System.now().toString() ->
            "examens.etat.aVenir" to VetNutriColors.Avertissement
        status == EtatExamen.BROUILLON -> "examens.etat.brouillon" to couleurDiscrete()
        else -> "examens.etat.clos" to VetNutriColors.HorsLimites
    }
    Text(translate(cle), color = couleur, fontSize = 12.sp, fontWeight = FontWeight.Bold)
}

@Composable
private fun ExamenVuEtudiant(examen: ExamenEtudiant) {
    CarteExamen(examen.title, examen.status, examen.open, examen.opensAt) {
        TextePetit(
            translate("examens.ecoleEtCodes", examen.schoolName, examen.examCode, examen.exerciseCode),
            couleurDiscrete()
        )
        PeriodeExamen(examen.opensAt, examen.closesAt)
        if (examen.instructions.isNotBlank()) Text(examen.instructions, fontSize = 13.sp)
        else if (examen.instructionsHidden) TextePetit(translate("examens.consignesAVenir"), couleurDiscrete())
        val remise = examen.submission
        if (remise == null) TextePetit(translate("examens.pasDeCopie"), VetNutriColors.Avertissement)
        else TextePetit(
            translate(
                "examens.copieRendueLe",
                dateHeureIsoLisible(remise.submittedAt), remise.attempt.toString(), remise.animalName
            ),
            VetNutriColors.Conforme
        )
        val resultat = examen.result
        if (resultat != null) NoteVue(resultat)
        else if (remise != null && !examen.gradesPublished) {
            TextePetit(translate("examens.notePasPubliee"), couleurDiscrete())
        }
    }
}

/** Note publiée : total, points par critère, commentaire. */
@Composable
private fun NoteVue(r: NotePubliee) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(noteSur(r.score, r.maxScore), fontWeight = FontWeight.Bold, color = VetNutriColors.PrimaryVariant)
        r.detail.forEach { d ->
            TextePetit(
                "• ${d.label}${deuxPoints()} ${pts(d.points)} / ${pts(d.maxPoints)}",
                if (d.ok) VetNutriColors.Conforme else couleurDiscrete()
            )
        }
        r.comment?.let { TextePetit(it) }
        if (r.outdated) TextePetit(
            translate("examens.noteAncienneRemise", r.gradedAttempt.toString()), VetNutriColors.Avertissement
        )
    }
}

@Composable
private fun OngletEnseignant(
    viewModel: ExamensEnLigneViewModel,
    ecran: EcranExamens,
    onOuvrirNotation: (String, String) -> Unit
) {
    var nouvelleEcole by remember { mutableStateOf("") }
    val ecoles = ecran.ecolesEnseignantes
    val ecole = ecoles.firstOrNull { it.id == ecran.ecoleId }
    CarteTitree(translate("examens.ecole"), aide = translate("examens.ecoleAide")) {
        if (ecoles.isEmpty()) TexteVide("examens.aucuneEcoleEnseignant")
        else DropdownField(
            label = translate("examens.ecole"),
            selectedValue = ecole,
            options = ecoles,
            onValueChange = { viewModel.choisirEcole(it.id) },
            valueToString = { it.name },
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 4.dp) {
            ChampCourt(nouvelleEcole, { nouvelleEcole = it }, "examens.nomNouvelleEcole", 280.dp)
            OutlinedButton(
                onClick = {
                    viewModel.creerEcole(nouvelleEcole)
                    nouvelleEcole = ""
                },
                enabled = nouvelleEcole.isNotBlank() && !ecran.chargement
            ) { Text(translate("examens.creerEcole")) }
        }
    }
    if (ecole == null) return

    CarteTitree(
        translate("examens.etudiants", ecran.etudiants.size.toString()), aide = translate("examens.etudiantsAide")
    ) {
        BoutonPrincipal(
            translate("examens.creerCle"),
            onClick = { viewModel.creerCleEtudiants(JOURS_CLE_ETUDIANTS, INSCRIPTIONS_CLE_ETUDIANTS) },
            enabled = !ecran.chargement
        )
        ecran.cleEtudiants?.let { cle ->
            TextePetit(translate("examens.cleCreee"), VetNutriColors.Avertissement)
            SelectionContainer { Text(cle, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
        }
        ecran.etudiants.forEach { e ->
            Text(
                "${e.displayName} · ${e.studentNumber ?: "—"} · ${e.email}",
                fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
    ExamensDeLEcole(viewModel, ecran, onOuvrirNotation)
}

/** Examens de l'école choisie, avec le formulaire de création ou de modification. */
@Composable
private fun ExamensDeLEcole(
    viewModel: ExamensEnLigneViewModel,
    ecran: EcranExamens,
    onOuvrirNotation: (String, String) -> Unit
) {
    var edition by remember(ecran.ecoleId) { mutableStateOf<ExamenEnLigne?>(null) }
    var creation by remember(ecran.ecoleId) { mutableStateOf(false) }
    fun fermerFormulaire() {
        creation = false
        edition = null
    }
    CarteTitree(translate("examens.examensEcole"), aide = translate("examens.examensEcoleAide")) {
        if (creation || edition != null) {
            FormulaireExamen(edition, ecran.groupes, onAnnuler = { fermerFormulaire() }) { saisie ->
                viewModel.enregistrerExamen(edition?.id, saisie)
                fermerFormulaire()
            }
        } else BoutonPrincipal(translate("examens.nouvelExamen"), onClick = { creation = true })
        if (ecran.examens.isEmpty()) TexteVide("examens.aucunExamenEcole")
        ecran.examens.forEach { examen ->
            key(examen.id) {
                ExamenVuEnseignant(
                    viewModel, ecran, examen,
                    onModifier = {
                        edition = examen
                        creation = false
                    },
                    onOuvrirNotation = onOuvrirNotation
                )
            }
        }
    }
}

@Composable
private fun ExamenVuEnseignant(
    viewModel: ExamensEnLigneViewModel,
    ecran: EcranExamens,
    examen: ExamenEnLigne,
    onModifier: () -> Unit,
    onOuvrirNotation: (String, String) -> Unit
) {
    CarteExamen(examen.title, examen.status, examen.open, examen.opensAt) {
        TextePetit(translate("examens.codes", examen.examCode, examen.exerciseCode), couleurDiscrete())
        PeriodeExamen(examen.opensAt, examen.closesAt)
        if (examen.groupRestricted) {
            val noms = ecran.groupes.filter { it.id in examen.groupIds }.joinToString(", ") { it.name }
            if (noms.isEmpty()) TextePetit(translate("examens.groupes.disparus"), VetNutriColors.HorsLimites)
            else TextePetit(translate("examens.groupes.reserve", noms), MaterialTheme.colors.onSurface)
        }
        TextePetit(
            translate("examens.bilan", examen.submissions.toString(), examen.results.toString()) + " · " +
                translate(if (examen.gradesPublished) "examens.notesVisibles" else "examens.notesMasquees")
        )
        var epreuve by remember { mutableStateOf(false) }
        ActionsDeLExamen(viewModel, ecran, examen, onModifier, onOuvrirNotation, epreuve) { epreuve = !epreuve }
        if (epreuve) {
            val session = remember(examen.id) { viewModel.session(examen) }
            if (session != null) PanneauSession(rememberViewModel(session) { session }, examen)
        }
        if (ecran.examenOuvert == examen.id) {
            if (ecran.copies.isEmpty()) TextePetit(translate("examens.aucuneCopie"), couleurDiscrete())
            ecran.copies.forEach { c ->
                Text(
                    listOfNotNull(
                        c.displayName ?: "—",
                        c.studentNumber ?: "—",
                        c.caseNumber?.let { translate("epreuve.cas.numero", it.toString()) },
                        c.animalName,
                        translate("examens.remiseN", c.attempt.toString(), dateHeureIsoLisible(c.submittedAt)),
                        c.result?.let { noteSur(it.score, it.maxScore) }
                    ).joinToString(" · "),
                    fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ActionsDeLExamen(
    viewModel: ExamensEnLigneViewModel,
    ecran: EcranExamens,
    examen: ExamenEnLigne,
    onModifier: () -> Unit,
    onOuvrirNotation: (String, String) -> Unit,
    epreuveOuverte: Boolean,
    onEpreuve: () -> Unit
) {
    var confirmerSuppression by remember { mutableStateOf(false) }
    FlowRow(mainAxisSpacing = 4.dp, crossAxisSpacing = 2.dp) {
        ActionExamen("general.edit", onClick = onModifier)
        val (cle, suivant) = when (examen.status) {
            EtatExamen.BROUILLON -> "commun.publier" to EtatExamen.PUBLIE
            EtatExamen.PUBLIE -> "examens.clore" to EtatExamen.CLOS
            else -> "examens.rouvrir" to EtatExamen.PUBLIE
        }
        ActionExamen(cle) { viewModel.changerEtat(examen, suivant) }
        ActionExamen(if (ecran.examenOuvert == examen.id) "examens.masquerCopies" else "examens.voirCopies") {
            viewModel.basculerCopies(examen.id)
        }
        if (examen.submissions > 0) {
            ActionExamen("examens.archive", !ecran.chargement) { viewModel.telechargerCopies(examen) }
        }
        if (viewModel.epreuvesPossibles)
            ActionExamen(if (epreuveOuverte) "epreuve.session.masquer" else "epreuve.session", onClick = onEpreuve)
        ActionExamen("examens.ouvrirNotation") { onOuvrirNotation(examen.examCode, examen.exerciseCode) }
        // Publication après la clôture seulement (refusée par le serveur avant)
        if (examen.gradesPublished) {
            ActionExamen("examens.depublierNotes") { viewModel.publierNotes(examen, false) }
        } else if (examen.results > 0 && !examen.open) {
            ActionExamen("examens.publierNotes") { viewModel.publierNotes(examen, true) }
        }
        if (examen.submissions == 0) {
            ActionExamen("general.delete", couleur = VetNutriColors.HorsLimites) { confirmerSuppression = true }
        }
    }
    if (confirmerSuppression) {
        ConfirmDialog(
            title = translate("general.delete"),
            message = translate("examens.confirmerSuppression", examen.title),
            confirmText = translate("general.delete"),
            isDestructive = true,
            onConfirm = {
                confirmerSuppression = false
                viewModel.supprimerExamen(examen)
            },
            onDismiss = { confirmerSuppression = false }
        )
    }
}

/** Date et heure locales d'un examen ; en rouge tant que la saisie ne se lit pas ([iso] null). */
@Composable
private fun ChampDate(valeur: String, onValeur: (String) -> Unit, iso: String?, cle: String, exemple: String) =
    ChampTexte(
        value = valeur, onValueChange = onValeur, singleLine = true, isError = valeur.isNotBlank() && iso == null,
        label = { Text(translate(cle)) }, placeholder = { Text(exemple) }, modifier = Modifier.width(280.dp)
    )

/** Création ([existant] null) ou modification d'un examen. */
@Composable
private fun FormulaireExamen(
    existant: ExamenEnLigne?,
    groupes: List<GroupeEtudiants>,
    onAnnuler: () -> Unit,
    onValider: (SaisieExamen) -> Unit
) {
    var examCode by remember(existant) { mutableStateOf(existant?.examCode.orEmpty()) }
    var exerciseCode by remember(existant) { mutableStateOf(existant?.exerciseCode.orEmpty()) }
    var titre by remember(existant) { mutableStateOf(existant?.title.orEmpty()) }
    var consignes by remember(existant) { mutableStateOf(existant?.instructions.orEmpty()) }
    var ouverture by remember(existant) {
        mutableStateOf(existant?.let { DatesExamens.versLocal(it.opensAt) }.orEmpty())
    }
    var cloture by remember(existant) {
        mutableStateOf(existant?.let { DatesExamens.versLocal(it.closesAt) }.orEmpty())
    }
    var etat by remember(existant) { mutableStateOf(existant?.status ?: EtatExamen.BROUILLON) }
    var reserve by remember(existant) { mutableStateOf(existant?.groupRestricted ?: false) }
    var choisis by remember(existant) { mutableStateOf(existant?.groupIds.orEmpty().toSet()) }
    val isoOuverture = DatesExamens.versIso(ouverture)
    val isoCloture = DatesExamens.versIso(cloture)
    val valide = listOf(examCode, exerciseCode, titre).all { it.isNotBlank() } &&
        isoOuverture != null && isoCloture != null && isoCloture > isoOuverture &&
        (!reserve || choisis.isNotEmpty())

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            translate(if (existant == null) "examens.nouvelExamen" else "examens.modifierExamen"),
            fontWeight = FontWeight.Bold
        )
        ChampTexte(
            value = titre, onValueChange = { titre = it }, singleLine = true,
            label = { Text(translate("examens.champ.titre")) }, modifier = Modifier.fillMaxWidth()
        )
        FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 4.dp) {
            ChampCourt(examCode, { examCode = it }, "examens.champ.examCode", 220.dp)
            ChampCourt(exerciseCode, { exerciseCode = it }, "examens.champ.exerciseCode", 220.dp)
        }
        ChampTexte(
            value = consignes, onValueChange = { consignes = it },
            label = { Text(translate("examens.champ.consignes")) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp)
        )
        FlowRow(mainAxisSpacing = 8.dp, crossAxisSpacing = 4.dp) {
            ChampDate(ouverture, { ouverture = it }, isoOuverture, "examens.champ.ouverture", "2026-12-14 08:00")
            ChampDate(cloture, { cloture = it }, isoCloture, "examens.champ.cloture", "2026-12-14 12:00")
        }
        DropdownField(
            label = translate("examens.champ.etat"),
            selectedValue = etat,
            options = EtatExamen.TOUS,
            onValueChange = { etat = it },
            valueToString = { translate("examens.etat.$it") },
            modifier = Modifier.width(240.dp)
        )
        if (groupes.isNotEmpty() || reserve) {
            LigneACocher(translate("examens.groupes.reserver"), reserve, { reserve = it })
            if (reserve) {
                FlowRow(mainAxisSpacing = 8.dp) {
                    groupes.forEach { g ->
                        LigneACocher(
                            "${g.name} (${g.students})", g.id in choisis,
                            { choisis = if (it) choisis + g.id else choisis - g.id }
                        )
                    }
                }
                if (choisis.isEmpty()) TextePetit(translate("examens.groupes.choisir"), VetNutriColors.Avertissement)
            }
        }
        Text(translate("examens.formulaireAide"), fontSize = 11.sp, color = couleurDiscrete())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BoutonPrincipal(
                translate("general.save"),
                onClick = {
                    if (isoOuverture != null && isoCloture != null) onValider(
                        SaisieExamen(
                            examCode.trim(), exerciseCode.trim(), titre.trim(), consignes.trim(),
                            isoOuverture, isoCloture, etat, existant?.rowVersion,
                            groupesAEnvoyer(existant, reserve, choisis)
                        )
                    )
                },
                enabled = valide
            )
            OutlinedButton(onClick = onAnnuler) { Text(translate("general.cancel")) }
        }
    }
}

/**
 * « Rendre ma copie » : choix de l'examen ouvert (écoles de l'étudiant), de la consultation et du
 * numéro d'étudiant ; la copie figée (animal, consultation, rations) part dans l'examen.
 */
@Composable
fun DialogueRendreCopie(
    viewModel: ExamensEnLigneViewModel,
    animal: AnimalEv,
    consultationInitiale: String?,
    exporterAnimal: suspend () -> String,
    onDismiss: () -> Unit
) {
    val ecran by viewModel.ecran.collectAsState()
    LaunchedEffect(Unit) { viewModel.chargerEtudiant() }
    val ouverts = ecran.examensOuverts
    var examenId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(ouverts) { if (ouverts.none { it.id == examenId }) examenId = ouverts.firstOrNull()?.id }
    val examen = ouverts.firstOrNull { it.id == examenId }
    val consultations = remember(animal) {
        animal.consultations.sortedByDescending { it.date?.toString().orEmpty() }
    }
    var consultationId by remember { mutableStateOf(consultationInitiale ?: consultations.firstOrNull()?.uuid) }
    var numero by remember(examen?.schoolId) {
        mutableStateOf(ecran.ecoles.firstOrNull { it.workspaceId == examen?.schoolId }?.studentNumber.orEmpty())
    }
    // Une copie déjà rendue est remplacée : demandé une seconde fois
    var confirmer by remember { mutableStateOf(false) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(translate("examens.rendreCopie")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    ecran.disponible == false -> Text(translate("examens.indisponible"))
                    ecran.chargement && ouverts.isEmpty() ->
                        CircularProgressIndicator(color = VetNutriColors.Primary)
                    ouverts.isEmpty() -> Text(
                        translate("examens.aucunExamenOuvert"), color = VetNutriColors.Avertissement
                    )
                    else -> {
                        DropdownField(
                            label = translate("examens.examen"),
                            selectedValue = examen,
                            options = ouverts,
                            onValueChange = { examenId = it.id },
                            valueToString = { "${it.title} (${it.schoolName})" },
                            modifier = Modifier.fillMaxWidth()
                        )
                        examen?.let { RappelDeLExamen(it) }
                        DropdownField(
                            label = translate("examens.consultation"),
                            selectedValue = consultations.firstOrNull { it.uuid == consultationId },
                            options = consultations,
                            onValueChange = { consultationId = it.uuid },
                            valueToString = { c ->
                                listOfNotNull(c.date?.toString(), c.objectConsult.takeIf { it.isNotBlank() })
                                    .joinToString(" · ").ifBlank { c.uuid.take(8) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        ChampTexte(
                            value = numero, onValueChange = { numero = it }, singleLine = true,
                            label = { Text(translate("examens.numeroEtudiant")) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(translate("examens.copieFigee"), fontSize = 11.sp, color = couleurDiscrete())
                    }
                }
                ecran.remiseFaite?.takeIf { it.id == examenId }?.let {
                    val numeroDeRemise = (it.submission?.attempt ?: 1).toString()
                    Text(
                        translate("examens.copieRendue", it.title, numeroDeRemise),
                        color = VetNutriColors.Conforme, fontSize = 13.sp
                    )
                }
                ecran.erreur?.let { Text(it, color = VetNutriColors.HorsLimites, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            BoutonPrincipal(
                translate(if (confirmer) "examens.confirmerRemplacement" else "examens.rendre"),
                onClick = {
                    if (examen?.submission != null && !confirmer) confirmer = true
                    else {
                        confirmer = false
                        examen?.let { viewModel.rendreCopie(it.id, consultationId, numero, exporterAnimal) }
                    }
                },
                enabled = examen != null && consultationId != null && !ecran.chargement
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(translate("general.close")) } }
    )
}

/** Clôture, consignes et copie déjà rendue de l'examen choisi. */
@Composable
private fun RappelDeLExamen(examen: ExamenEtudiant) {
    TextePetit(translate("examens.cloture", dateHeureIsoLisible(examen.closesAt)), couleurDiscrete())
    if (examen.instructions.isNotBlank()) TextePetit(examen.instructions)
    examen.submission?.let { r ->
        val rendueLe = dateHeureIsoLisible(r.submittedAt)
        TextePetit(translate("examens.remplaceraCopie", r.attempt.toString(), rendueLe), VetNutriColors.Avertissement)
    }
}
