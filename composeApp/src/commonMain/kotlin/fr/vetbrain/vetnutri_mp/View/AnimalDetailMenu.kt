package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.SnackbarDuration
import androidx.compose.material.SnackbarHostState
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.EventNote
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QuestionAnswer
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AnonymizationDialog
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.ShareLinkDialog
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Cas.CasEnvoye
import fr.vetbrain.vetnutri_mp.Data.PREFIXE_COPIE_EN_LIGNE
import fr.vetbrain.vetnutri_mp.LocalModeEnLigne
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Animal
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalDetail
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Settings
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Service.ShareLink
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rememberShareLauncher
import fr.vetbrain.vetnutri_mp.ViewModel.AccesPublicsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailSection
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CasViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ExamensEnLigneViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import kotlinx.coroutines.launch

/** Ce que l'on peut faire de la fiche affichée, selon le compte, l'examen et le cas ouvert. */
internal class DroitsFiche(
    /** Copie d'examen consultée depuis la notation, ou cas reçu pour avis. */
    val lectureSeule: Boolean,
    /** Cas reçu ouvert en lecture seule : Retour ramène aux cas. */
    val casRecu: Boolean,
    /** Fiche lue sans compte. */
    val visiteur: Boolean,
    /** Copie d'un étudiant sans compte : il la modifie. */
    val epreuve: Boolean,
    /** L'identité de l'animal se modifie ; dans une épreuve, elle est donnée, sauf si la fiche est à remplir. */
    val identite: Boolean,
    /** Session d'examen en cours. */
    val examen: Boolean,
    /** Exports, documents et partage. */
    val export: Boolean,
    val rendreCopie: Boolean,
    val envoyerCas: Boolean,
    val accesPublic: Boolean
)

/** Droits sur [animal], montré par [cas] si un cas est ouvert dans la fiche. */
@Composable
internal fun droitsDeLaFiche(
    animal: AnimalEv,
    lectureSeule: Boolean,
    cas: CasEnvoye?,
    visiteur: Boolean,
    epreuve: Boolean,
    identiteASaisir: Boolean,
    examen: Boolean,
    casViewModel: CasViewModel?,
    accesPublicsViewModel: AccesPublicsViewModel?
): DroitsFiche {
    val synchronisation = LocalSynchronisation.current
    val connecte = synchronisation?.etat?.collectAsState()?.value?.sessionOuverte == true
    // « Rendre ma copie » : seulement pour un compte inscrit comme étudiant dans une école
    val etudiant by produceState(false, synchronisation, connecte) {
        value = connecte && lireOuNull("DroitsFiche", "Écoles de l'étudiant non lues") {
            synchronisation.examens()?.ecolesEtudiant()?.isNotEmpty()
        } == true
    }
    LaunchedEffect(accesPublicsViewModel, connecte) { accesPublicsViewModel?.charger() }
    val acces = accesPublicsViewModel?.ecran?.collectAsState()?.value
    val casRecu = cas != null && lectureSeule
    val envoi = connecte && !lectureSeule
    return DroitsFiche(
        lectureSeule = lectureSeule,
        casRecu = casRecu,
        visiteur = visiteur,
        epreuve = epreuve,
        identite = !epreuve || identiteASaisir,
        examen = examen,
        // Un cas reçu peut interdire de sortir la fiche (choix de son auteur)
        export = !visiteur && !(casRecu && cas.readOnly),
        rendreCopie = envoi && etudiant && !animal.uuid.startsWith(PREFIXE_COPIE_EN_LIGNE),
        envoyerCas = envoi && casViewModel != null,
        accesPublic = envoi && acces?.peutCreer == true
    )
}

/** Façon de donner la fiche à quelqu'un : un bouton du menu, une fenêtre de [DialogueDEnvoi]. */
internal enum class Envoi { PARTAGE, COPIE, CAS, ACCES_PUBLIC }

/** Section [AnimalDetailSection.QUESTIONS] de la fiche : son nom dans le menu et son contenu. */
class OngletQuestions(val titre: String, val icone: ImageVector, val contenu: @Composable (Modifier) -> Unit)

/** Sections de la fiche, sorties possibles, retour et paramètres ; [onDocuments] null : pas d'outil Documents. */
@Composable
internal fun MenuDeLaFiche(
    animal: AnimalEv,
    section: AnimalDetailSection,
    droits: DroitsFiche,
    questions: OngletQuestions?,
    onSection: (AnimalDetailSection) -> Unit,
    onExport: () -> Unit,
    onDocuments: (() -> Unit)?,
    onEnvoi: (Envoi) -> Unit,
    onRetour: () -> Unit,
    onParametres: () -> Unit
) {
    Column(
        modifier = Modifier.width(250.dp)
            .fillMaxHeight()
            .verticalScroll(rememberScrollState())
            .padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
    ) {
        EnTeteDuMenu(animal, droits.examen)
        Divider()
        SECTIONS_COMMUNES.forEach {
            if (it != AnimalDetailSection.EXPORT || !droits.visiteur || droits.epreuve)
                LigneDeMenu(translate(it.libelle), it.icone, choisie = it == section) { onSection(it) }
        }
        if (questions != null)
            LigneDeMenu(questions.titre, questions.icone, choisie = section == AnimalDetailSection.QUESTIONS) {
                onSection(AnimalDetailSection.QUESTIONS)
            }
        Spacer(Modifier.weight(1f))

        if (droits.export)
            BoutonDeMenu(AnimalDetail.EXPORT_ANIMAL, Icons.Default.Download, Ton.PRINCIPAL, onExport, ecart = 0.dp)
        if (onDocuments != null)
            BoutonDeMenu("documents.outil.ouvrir", Icons.Default.Description, Ton.CONTOUR, onDocuments)
        // jsonbin : indisponible dans la version web
        if (droits.export && !LocalModeEnLigne.current)
            BoutonDeMenu(AnimalDetail.SHARE_ONLINE, Icons.Default.Share, Ton.SECONDAIRE, { onEnvoi(Envoi.PARTAGE) })
        if (droits.rendreCopie)
            BoutonDeMenu("examens.rendreCopie", Icons.Default.School, Ton.CONTOUR, { onEnvoi(Envoi.COPIE) })
        if (droits.envoyerCas)
            BoutonDeMenu("cas.envoyer", Icons.Default.RateReview, Ton.PRINCIPAL, { onEnvoi(Envoi.CAS) })
        if (droits.accesPublic)
            BoutonDeMenu("tp.publier.titre", Icons.Default.School, Ton.CONTOUR, { onEnvoi(Envoi.ACCES_PUBLIC) })
        // Épreuve : « Rendre ma copie » est dans le bandeau, au-dessus de la fiche
        if (droits.epreuve) return@Column
        val retour = when {
            droits.visiteur -> "commun.retour"
            droits.casRecu -> "cas.retour"
            droits.lectureSeule -> "lectureSeule.retourNotation"
            else -> "commun.retour"
        }
        BoutonDeMenu(retour, Icons.AutoMirrored.Filled.ArrowBack, Ton.SECONDAIRE, onRetour)
        if (!droits.visiteur) {
            Spacer(Modifier.height(AppSizes.paddingSmall))
            LigneDeMenu(translate(Settings.TITLE), Icons.Default.Settings, choisie = false, onParametres)
        }
    }
}

private val SECTIONS_COMMUNES = AnimalDetailSection.entries - AnimalDetailSection.QUESTIONS

private val AnimalDetailSection.libelle: String
    get() = when (this) {
        AnimalDetailSection.IDENTIFICATION -> AnimalDetail.IDENTIFICATION
        AnimalDetailSection.CONSULTATIONS -> AnimalDetail.CONSULTATIONS
        AnimalDetailSection.RATIONS -> AnimalDetail.RATIONS
        AnimalDetailSection.GRAPHIQUE -> AnimalDetail.GRAPH
        AnimalDetailSection.GRAPHIQUE_ALIMENTS -> AnimalDetail.FOOD_GRAPH
        AnimalDetailSection.EXPORT -> AnimalDetail.EXPORT
        AnimalDetailSection.QUESTIONS -> "epreuve.questions"
    }

private val AnimalDetailSection.icone: ImageVector
    get() = when (this) {
        AnimalDetailSection.IDENTIFICATION -> Icons.Default.Person
        AnimalDetailSection.CONSULTATIONS -> Icons.AutoMirrored.Filled.EventNote
        AnimalDetailSection.RATIONS -> Icons.AutoMirrored.Filled.List
        AnimalDetailSection.GRAPHIQUE -> Icons.AutoMirrored.Filled.ShowChart
        AnimalDetailSection.GRAPHIQUE_ALIMENTS -> Icons.Default.BarChart
        AnimalDetailSection.EXPORT -> Icons.Default.Description
        AnimalDetailSection.QUESTIONS -> Icons.Default.QuestionAnswer
    }

/** Nom de l'animal, numéro de l'exercice pendant un [examen], espèce et identifiant. */
@Composable
private fun EnTeteDuMenu(animal: AnimalEv, examen: Boolean) {
    Column(Modifier.fillMaxWidth()) {
        Text(animal.nom, style = MaterialTheme.typography.h5)
        if (examen && !animal.examExerciseId.isNullOrBlank()) Text(
            text = "${translate(Animal.EXAM_EXERCISE_ID)}${deuxPoints()} ${animal.examExerciseId}",
            style = MaterialTheme.typography.body2,
            color = VetNutriColors.Primary
        )
        val identifiant = animal.id?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        Text(
            text = animal.getEspece().translateEnum() + identifiant,
            style = MaterialTheme.typography.subtitle1,
            color = Color.Gray
        )
    }
}

/** Ligne du menu, colorée quand sa section est affichée. */
@Composable
private fun LigneDeMenu(titre: String, icone: ImageVector, choisie: Boolean, onClick: () -> Unit) {
    val couleur = if (choisie) VetNutriColors.Primary else Color.Gray
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = AppSizes.paddingSmall),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icone, contentDescription = null, tint = couleur)
        Spacer(Modifier.width(AppSizes.paddingMedium))
        Text(titre, style = MaterialTheme.typography.body1, color = couleur)
    }
}

private enum class Ton { PRINCIPAL, SECONDAIRE, CONTOUR }

/** Bouton du bas du menu, [ecart] sous le précédent ; [cle] est son texte. */
@Composable
private fun BoutonDeMenu(
    cle: String,
    icone: ImageVector,
    ton: Ton,
    onClick: () -> Unit,
    ecart: Dp = AppSizes.paddingSmall
) {
    val modifier = Modifier.fillMaxWidth()
    val contenu = @Composable {
        Icon(icone, contentDescription = null)
        Spacer(Modifier.width(AppSizes.paddingSmall))
        Text(translate(cle))
    }
    if (ecart > 0.dp) Spacer(Modifier.height(ecart))
    if (ton == Ton.CONTOUR) OutlinedButton(onClick, modifier) { contenu() }
    else Button(
        onClick = onClick,
        modifier = modifier,
        colors =
            if (ton == Ton.PRINCIPAL) ButtonDefaults.buttonColors(VetNutriColors.Primary, VetNutriColors.OnPrimary)
            else ButtonDefaults.buttonColors(VetNutriColors.Secondary, VetNutriColors.OnSecondary)
    ) { contenu() }
}

/** Fenêtre de l'[envoi] choisi dans le menu, puis lien obtenu par le partage en ligne. */
@Composable
internal fun DialogueDEnvoi(
    envoi: Envoi?,
    animal: AnimalEv,
    export: ExportDeFiche,
    viewModel: AnimalDetailViewModel,
    casViewModel: CasViewModel?,
    accesPublicsViewModel: AccesPublicsViewModel?,
    messages: SnackbarHostState,
    onFermer: () -> Unit
) {
    val portee = rememberCoroutineScope()
    val synchronisation = LocalSynchronisation.current
    val partager = rememberShareLauncher()
    var lien by remember { mutableStateOf<ShareLink?>(null) }
    val exportAJour: suspend () -> String = { export.jsonAJour(animal, afficher = true) }

    when (envoi) {
        Envoi.PARTAGE -> AnonymizationDialog(
            onConfirm = { anonymiser, chiffrer ->
                onFermer()
                portee.launch {
                    export.enLigne(animal, anonymiser, chiffrer).fold(
                        onSuccess = {
                            lien = it
                            messages.showSnackbar(translate(AnimalDetail.SHARE_SUCCESS))
                        },
                        onFailure = {
                            val message = translate(AnimalDetail.SHARE_ERROR) + it.messageLisible()
                            messages.showSnackbar(message, duration = SnackbarDuration.Long)
                        }
                    )
                }
            },
            onDismiss = onFermer
        )
        Envoi.CAS -> if (casViewModel != null) DialogueEnvoyerCas(casViewModel, animal, exportAJour, onFermer)
        Envoi.ACCES_PUBLIC ->
            if (accesPublicsViewModel != null)
                DialogueAccesPublic(accesPublicsViewModel, animal, exportAJour, onFermer)
        Envoi.COPIE -> if (synchronisation != null) {
            val consultation by viewModel.selectedConsultation.collectAsState()
            DialogueRendreCopie(
                viewModel = rememberViewModel(synchronisation, animal.uuid) {
                    ExamensEnLigneViewModel({ synchronisation.examens() })
                },
                animal = animal,
                consultationInitiale = consultation?.uuid,
                exporterAnimal = { export.json(animal) },
                onDismiss = onFermer
            )
        }
        null -> Unit
    }
    lien?.let { ShareLinkDialog(it, onDismiss = { lien = null }, onShare = { partager(it.qrCodeData ?: it.binId) }) }
}
