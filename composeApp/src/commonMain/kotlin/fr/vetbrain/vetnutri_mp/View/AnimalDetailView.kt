package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Divider
import androidx.compose.material.DrawerValue
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ModalDrawer
import androidx.compose.material.SnackbarDuration
import androidx.compose.material.SnackbarHost
import androidx.compose.material.SnackbarHostState
import androidx.compose.material.SnackbarResult
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import fr.vetbrain.vetnutri_mp.Cas.CasEnvoye
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.RetourSysteme
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.auteursDuCas
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalDetail
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.AccesPublicsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailSection
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CasViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.EcranCas
import fr.vetbrain.vetnutri_mp.ViewModel.PrevisionPoidsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val LARGEUR_COMMENTAIRES = 360.dp

/** À partir de cette largeur, les commentaires d'un cas s'ouvrent d'office à côté de la fiche. */
private val LARGEUR_AVEC_COMMENTAIRES = 960.dp

/** Cas ouvert dans la fiche de son animal. */
private class CasOuvert(val viewModel: CasViewModel, val ecran: EcranCas, val cas: CasEnvoye)

/**
 * Fiche d'un animal : identité, consultations, rations, graphiques et documents. Un cas envoyé ou reçu pour avis
 * ([casViewModel]) y ajoute son bandeau et ses commentaires ; [visiteur] : fiche lue sans compte, sans export ni
 * Paramètres ; avec [epreuve], copie d'un étudiant sans compte, qu'il modifie puis rend par [onNavigateBack] ;
 * [identiteASaisir] : la fiche est vide, il saisit aussi l'identité de l'animal.
 * [consultationOuverte] : la section Consultations montre d'abord la consultation, pas la liste.
 */
@Composable
fun AnimalDetailView(
    viewModel: AnimalDetailViewModel,
    settingsViewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
    isExamMode: Boolean = false,
    previsionPoidsViewModel: PrevisionPoidsViewModel? = null,
    casViewModel: CasViewModel? = null,
    accesPublicsViewModel: AccesPublicsViewModel? = null,
    visiteur: Boolean = false,
    epreuve: Boolean = false,
    identiteASaisir: Boolean = false,
    consultationOuverte: Boolean = false,
    questions: OngletQuestions? = null
) {
    val animal = viewModel.animal.collectAsState().value ?: return
    val lectureSeule by viewModel.lectureSeule.collectAsState()
    val synchronisation = LocalSynchronisation.current
    val export = remember(viewModel, settingsViewModel, synchronisation) {
        ExportDeFiche(viewModel, settingsViewModel, synchronisation)
    }
    val casOuvert = casViewModel?.let { cas ->
        val ecran by cas.ecran.collectAsState()
        ecran.ouvert?.takeIf { ecran.animalOuvert == animal.uuid }?.let { CasOuvert(cas, ecran, it) }
    }
    var suppressionDemandee by remember { mutableStateOf(false) }

    // Cas vivants tirés de cette fiche : elle leur est renvoyée telle qu'elle est maintenant
    fun actualiserCasVivants() {
        val fiche = viewModel.animal.value ?: return
        if (!viewModel.lectureSeule.value)
            casViewModel?.actualiserCasVivants(fiche.uuid) { export.jsonAJour(fiche, afficher = false) }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        var commentairesOuverts by remember(casOuvert?.cas?.id) {
            mutableStateOf(casOuvert != null && maxWidth >= LARGEUR_AVEC_COMMENTAIRES)
        }
        val commentaires = casOuvert?.takeIf { commentairesOuverts }
        val aCote = commentaires != null && maxWidth >= AppSizes.breakpointCompact + LARGEUR_COMMENTAIRES
        val large = maxWidth - (if (aCote) LARGEUR_COMMENTAIRES else 0.dp) > AppSizes.breakpointWideScreen

        Column(Modifier.fillMaxSize()) {
            if (lectureSeule && !visiteur) BandeauLectureSeule(casRecu = casOuvert != null)
            if (casOuvert != null) BandeauCas(
                ecran = casOuvert.ecran,
                cas = casOuvert.cas,
                panneauOuvert = commentairesOuverts,
                onPanneau = { commentairesOuverts = !commentairesOuverts },
                onActualiser = if (!casOuvert.cas.mine || lectureSeule) null else ({
                    // Cas vivant : renvoyé maintenant ; cas figé : nouvelle version dans le même fil
                    if (casOuvert.cas.live) actualiserCasVivants()
                    else viewModel.animal.value?.let { fiche ->
                        casOuvert.viewModel.mettreAJourCas(casOuvert.cas, fiche.uuid) {
                            export.jsonAJour(fiche, afficher = false)
                        }
                    }
                })
            )
            Row(Modifier.weight(1f)) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    // Qui a fait chaque consultation, joint au cas par son auteur
                    val contenu = casOuvert?.cas?.content
                    val auteurs = remember(contenu) { auteursDuCas(contenu) }
                    CompositionLocalProvider(LocalAuteursDuCas provides auteurs) {
                        Fiche(
                            viewModel = viewModel,
                            animal = animal,
                            export = export,
                            droits = droitsDeLaFiche(
                                animal, lectureSeule, casOuvert?.cas, visiteur, epreuve, identiteASaisir, isExamMode,
                                casViewModel, accesPublicsViewModel
                            ),
                            questions = questions,
                            large = large,
                            consultationDAbord = consultationOuverte,
                            previsionPoidsViewModel = previsionPoidsViewModel,
                            casViewModel = casViewModel,
                            accesPublicsViewModel = accesPublicsViewModel,
                            // Une consultation en cours de saisie s'enregistre d'elle-même quand son éditeur est
                            // quitté : l'enregistrer d'ici remettrait celle de l'ouverture
                            onRetour = {
                                actualiserCasVivants()
                                onNavigateBack()
                            },
                            onParametres = onOpenSettings,
                            onSupprimer = { suppressionDemandee = true }
                        )
                    }
                }
                if (aCote)
                    Surface(Modifier.width(LARGEUR_COMMENTAIRES).fillMaxHeight(), elevation = 2.dp) {
                        Commentaires(commentaires, viewModel, animal)
                    }
            }
        }
        if (commentaires != null && !aCote) Dialog(onDismissRequest = { commentairesOuverts = false }) {
            Surface(Modifier.fillMaxWidth().fillMaxHeight(0.9f), shape = MaterialTheme.shapes.medium) {
                Column {
                    Box(Modifier.weight(1f)) { Commentaires(commentaires, viewModel, animal) }
                    TextButton(onClick = { commentairesOuverts = false }, modifier = Modifier.align(Alignment.End)) {
                        Text(translate("general.close"))
                    }
                }
            }
        }
    }

    if (suppressionDemandee) ConfirmDialog(
        title = translate(General.CONFIRM_DELETE),
        message = translate(AnimalDetail.DELETE_CONFIRM_MESSAGE),
        onConfirm = {
            if (viewModel.deleteAnimal()) onNavigateBack()
            suppressionDemandee = false
        },
        onDismiss = { suppressionDemandee = false }
    )
}

/** Commentaires du cas [ouvert], sur la consultation et la ration affichées. */
@Composable
private fun Commentaires(ouvert: CasOuvert, viewModel: AnimalDetailViewModel, animal: AnimalEv) {
    val consultation by viewModel.selectedConsultation.collectAsState()
    val ration by viewModel.selectedRation.collectAsState()
    PanneauCommentairesCas(
        ecran = ouvert.ecran,
        cas = ouvert.cas,
        viewModel = ouvert.viewModel,
        animal = animal,
        consultation = consultation,
        ration = ration,
        onAfficher = { visee, rationId -> viewModel.selectConsultation(visee, rationId) },
        modifier = Modifier.fillMaxSize()
    )
}

/**
 * Bandeau d'une fiche en lecture seule : copie d'examen (le Retour du menu ramène à la notation) ou cas reçu pour
 * avis ([casRecu] : il ramène aux cas).
 */
@Composable
private fun BandeauLectureSeule(casRecu: Boolean) {
    val couleur = VetNutriColors.Avertissement
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(couleur.copy(alpha = 0.10f))
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Lock, contentDescription = null, tint = couleur, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = translate(if (casRecu) "cas.lectureSeule" else "lectureSeule.bandeau"),
            color = couleur,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * Menu et section affichée : le menu est à côté sur un écran [large], sinon dans un tiroir ouvert par un bouton de
 * l'en-tête.
 */
@Composable
private fun Fiche(
    viewModel: AnimalDetailViewModel,
    animal: AnimalEv,
    export: ExportDeFiche,
    droits: DroitsFiche,
    questions: OngletQuestions?,
    large: Boolean,
    consultationDAbord: Boolean,
    previsionPoidsViewModel: PrevisionPoidsViewModel?,
    casViewModel: CasViewModel?,
    accesPublicsViewModel: AccesPublicsViewModel?,
    onRetour: () -> Unit,
    onParametres: () -> Unit,
    onSupprimer: () -> Unit
) {
    // Comme « Retour » du menu, sauf si une partie de la fiche est ouverte par-dessus
    RetourSysteme(onRetour)

    val portee = rememberCoroutineScope()
    val section by viewModel.currentSection.collectAsState()
    val consultation by viewModel.selectedConsultation.collectAsState()
    val ration by viewModel.selectedRation.collectAsState()
    val ordonnance = rememberEtatOrdonnance(viewModel, droits.examen)
    val tiroir = rememberDrawerState(DrawerValue.Closed)
    val messages = remember { SnackbarHostState() }
    val afficherMessage = messagesDeLaFiche(viewModel, messages, section)
    var envoi by remember { mutableStateOf<Envoi?>(null) }
    var identiteModifiee by remember { mutableStateOf(false) }
    var consultationOuverte by remember { mutableStateOf(consultationDAbord) }
    val outilDocuments =
        LocalOutilDocuments.current?.takeIf { droits.export && animal.consultations.isNotEmpty() }

    fun fermerTiroir() {
        if (!large) portee.launch { tiroir.close() }
    }

    val menu = @Composable {
        MenuDeLaFiche(
            animal = animal,
            section = section,
            droits = droits,
            questions = questions,
            onSection = {
                viewModel.navigateTo(it)
                fermerTiroir()
            },
            onExport = { portee.launch { export.enFichier(animal, messages) } },
            onDocuments = outilDocuments?.let {
                {
                    it.montrerAnimal(
                        animal.uuid, consultation?.uuid, ration?.uuid,
                        enTableau = section == AnimalDetailSection.RATIONS
                    )
                    fermerTiroir()
                }
            },
            onEnvoi = { envoi = it },
            onRetour = onRetour,
            onParametres = {
                onParametres()
                fermerTiroir()
            }
        )
    }
    val contenu: @Composable BoxScope.() -> Unit = {
        when (section) {
            AnimalDetailSection.IDENTIFICATION -> Identite(
                viewModel, animal, droits.lectureSeule || !droits.identite, identiteModifiee, { identiteModifiee = it },
                onSupprimer.takeIf { !droits.epreuve }, enregistrerEnQuittant = droits.epreuve
            )
            AnimalDetailSection.CONSULTATIONS -> ConsultationsView(
                viewModel = viewModel,
                showConsultationDetail = consultationOuverte,
                onShowConsultationDetail = { consultationOuverte = it },
                modifier = Modifier.fillMaxSize()
            )
            AnimalDetailSection.RATIONS -> RationsView(
                viewModel = viewModel,
                showSnackbar = afficherMessage,
                isExamMode = droits.examen
            )
            AnimalDetailSection.GRAPHIQUE -> AnalyseGraphiqueView(
                viewModel = viewModel,
                modifier = Modifier.fillMaxSize(),
                previsionPoidsViewModel = previsionPoidsViewModel,
                versDocuments = droits.export
            )
            AnimalDetailSection.GRAPHIQUE_ALIMENTS -> GraphiqueAliments(viewModel, droits.export)
            AnimalDetailSection.EXPORT ->
                SectionOrdonnance(ordonnance, viewModel, animal, droits.examen, afficherMessage)
            AnimalDetailSection.QUESTIONS -> questions?.contenu?.invoke(Modifier.fillMaxSize())
        }
        // En dernier : au-dessus du contenu, en bas
        SnackbarHost(messages, Modifier.align(Alignment.BottomCenter))
    }

    // Liseré rouge pendant un examen
    val cadre = if (droits.examen) Modifier.border(1.dp, Color.Red).padding(2.dp) else Modifier
    Box(Modifier.fillMaxSize().then(cadre)) {
        if (large) Row(Modifier.fillMaxSize()) {
            menu()
            Box(Modifier.weight(1f).fillMaxHeight(), content = contenu)
        } else {
            if (tiroir.isOpen) RetourSysteme(::fermerTiroir)
            ModalDrawer(drawerState = tiroir, drawerContent = { menu() }) {
                Column(Modifier.fillMaxSize()) {
                    EnTeteEtroit(animal.nom, onMenu = { portee.launch { tiroir.open() } })
                    Box(Modifier.weight(1f).fillMaxWidth(), content = contenu)
                }
            }
        }
    }
    DialogueDEnvoi(
        envoi = envoi,
        animal = animal,
        export = export,
        viewModel = viewModel,
        casViewModel = casViewModel,
        accesPublicsViewModel = accesPublicsViewModel,
        messages = messages,
        onFermer = { envoi = null }
    )
}

/**
 * Affichage d'un message, qui remplace le précédent. Le message qui propose d'annuler une modification de ration
 * n'est pas remplacé ; il disparaît quand on quitte les rations.
 */
@Composable
private fun messagesDeLaFiche(
    viewModel: AnimalDetailViewModel,
    messages: SnackbarHostState,
    section: AnimalDetailSection
): (String) -> Unit {
    val portee = rememberCoroutineScope()
    var enCours by remember { mutableStateOf<Job?>(null) }
    val annulation by viewModel.annulationRation.collectAsState()
    LaunchedEffect(annulation, section) {
        val modification = annulation ?: return@LaunchedEffect
        if (section != AnimalDetailSection.RATIONS) {
            viewModel.oublierAnnulation(modification)
            return@LaunchedEffect
        }
        enCours?.cancel()
        val resultat = messages.showSnackbar(
            message = modification.alimentRetire?.let { translate("rations.alimentRetire", it) }
                ?: modification.recetteAjoutee?.let { translate("rations.recetteAjoutee", it) }
                ?: translate("rations.quantitesAjustees"),
            actionLabel = translate(General.CANCEL),
            duration = SnackbarDuration.Long
        )
        if (resultat == SnackbarResult.ActionPerformed) viewModel.annulerModification(modification)
        else viewModel.oublierAnnulation(modification)
    }
    return { message ->
        enCours?.cancel()
        enCours = portee.launch { messages.showSnackbar(message) }
    }
}

/** Identité de l'animal, ou son formulaire. */
@Composable
private fun Identite(
    viewModel: AnimalDetailViewModel,
    animal: AnimalEv,
    lectureSeule: Boolean,
    modification: Boolean,
    onModification: (Boolean) -> Unit,
    onSupprimer: (() -> Unit)?,
    enregistrerEnQuittant: Boolean
) {
    val modifier = Modifier.fillMaxSize().padding(AppSizes.paddingMedium)
    if (!modification || lectureSeule) {
        AnimalIdentificationView(animal, { onModification(true) }, onSupprimer, modifier, lectureSeule)
        return
    }
    RetourSysteme { onModification(false) }
    AnimalEditView(
        animal = animal,
        onSave = {
            viewModel.updateAnimal(it)
            onModification(false)
        },
        onCancel = { onModification(false) },
        modifier = modifier,
        onQuitter = if (enregistrerEnQuittant) viewModel::updateAnimal else null
    )
}

/** En-tête d'un écran étroit : bouton du menu et nom de l'animal au centre. */
@Composable
private fun EnTeteEtroit(nom: String, onMenu: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(AppSizes.paddingMedium),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val libelle = translate(AnimalDetail.MENU)
        IconButtonWithTooltip(Icons.Default.Menu, libelle, libelle, onMenu, tint = VetNutriColors.Primary)
        Text(nom, style = MaterialTheme.typography.h6, color = VetNutriColors.Primary)
        // Équilibre le bouton
        Spacer(Modifier.size(AppSizes.iconSizeLarge))
    }
    Divider(color = MaterialTheme.colors.onSurface.copy(alpha = 0.12f), thickness = AppSizes.dividerHeight)
}
