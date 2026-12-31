package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.FloatingActionButton
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Scaffold
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Cas.nomOuInconnu
import fr.vetbrain.vetnutri_mp.Components.ActionMenu
import fr.vetbrain.vetnutri_mp.Components.CenteredMessage
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.MenuActions
import fr.vetbrain.vetnutri_mp.Components.RetourSysteme
import fr.vetbrain.vetnutri_mp.Compte.AuteurLigne
import fr.vetbrain.vetnutri_mp.Compte.AuteursConsultation
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.PREFIXE_COPIE_EN_LIGNE
import fr.vetbrain.vetnutri_mp.Data.dernierPoidsConnu
import fr.vetbrain.vetnutri_mp.Data.identifiantDansLeCas
import fr.vetbrain.vetnutri_mp.Data.manques
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalDetail
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Consultation
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.AuteursConsultationsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import kotlinx.datetime.LocalDate

/**
 * Auteurs des consultations joints au cas ouvert dans la fiche ([fr.vetbrain.vetnutri_mp.Data.auteursDuCas]),
 * par identifiant de la fiche de l'auteur : la fiche de lecture d'un cas les montre.
 */
val LocalAuteursDuCas = compositionLocalOf<Map<String, AuteursConsultation>> { emptyMap() }

/** Consultations de l'animal : liste et détail (côte à côte si la place le permet), ou éditeur en plein écran. */
@Composable
fun ConsultationsView(
    viewModel: AnimalDetailViewModel,
    showConsultationDetail: Boolean,
    onShowConsultationDetail: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val animal by viewModel.animal.collectAsState()
    val selectedConsultation by viewModel.selectedConsultation.collectAsState()
    val edition by viewModel.showFullScreenEdit.collectAsState()
    val selection = selectedConsultation
    if (edition && selection != null) EditeurDeConsultation(viewModel, animal, selection)
    else ListeEtDetail(viewModel, animal, selection, showConsultationDetail, onShowConsultationDetail, modifier)
}

@Composable
private fun EditeurDeConsultation(viewModel: AnimalDetailViewModel, animal: AnimalEv?, consultation: ConsultationEv) {
    val references by viewModel.availableReferences.collectAsState()
    val motsCles by viewModel.availableKeywords.collectAsState()
    val consultationSuivie by viewModel.consultationSuivie.collectAsState()
    val consultations = animal?.consultations.orEmpty()
    ConsultationFullScreenEditView(
        consultation = consultation,
        animalName = animal?.nom.orEmpty(),
        animalEspece = animal?.getEspece(),
        availableReferences = references,
        availableKeywords = motsCles,
        onBackPressed = { viewModel.saveFromFullScreen(it) },
        onCancel = {
            // Abandonne un éventuel brouillon et garde une consultation sélectionnée
            viewModel.cancelConsultationEditing()
            viewModel.closeFullScreenEdit()
        },
        onLoadReferences = { viewModel.chargerReferencesDisponibles() },
        onLoadKeywords = { viewModel.chargerMotsClesConsultation() },
        onCreateKeyword = { viewModel.ajouterMotCleConsultation(it) },
        typesTroupeau = animal?.typesTroupeau,
        nouvelle = consultations.none { it.uuid == consultation.uuid },
        suivi = consultationSuivie == consultation.uuid,
        poidsPrecedent = remember(consultations, consultation) { dernierPoidsConnu(consultations, consultation) }
    )
}

/** Liste et détail côte à côte ; sur un téléphone, le détail ouvert remplace la liste. */
@Composable
private fun ListeEtDetail(
    viewModel: AnimalDetailViewModel,
    animal: AnimalEv?,
    selection: ConsultationEv?,
    detailOuvert: Boolean,
    onOuvrirDetail: (Boolean) -> Unit,
    modifier: Modifier
) {
    val lectureSeule by viewModel.lectureSeule.collectAsState()
    LaunchedEffect(Unit) { viewModel.chargerReferencesDisponibles() }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val etroit = maxWidth < AppSizes.breakpointCompact
        val detailSeul = etroit && detailOuvert && selection != null
        if (detailSeul) RetourSysteme { onOuvrirDetail(false) }

        @Composable
        fun liste(modifier: Modifier) =
            ListeConsultations(viewModel, animal, selection, lectureSeule, { onOuvrirDetail(true) }, modifier)

        @Composable
        fun detail(modifier: Modifier) {
            if (detailOuvert) Box(modifier.fillMaxHeight()) {
                selection?.let { DetailDeConsultation(viewModel, animal, it) { onOuvrirDetail(false) } }
            } else CenteredMessage(
                message = translate(Consultation.SELECT_DETAIL_HINT),
                modifier = modifier.fillMaxHeight(),
                icone = Icons.Default.Info
            )
        }

        Scaffold(
            floatingActionButton = {
                if (!detailSeul && !lectureSeule) FloatingActionButton(
                    onClick = { viewModel.createNewConsultationFullScreen() },
                    backgroundColor = VetNutriColors.Primary
                ) {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = translate(Consultation.ADD),
                        tint = VetNutriColors.OnPrimary
                    )
                }
            }
        ) { marges ->
            val cadre = Modifier.fillMaxSize().padding(marges)
            when {
                detailSeul -> Box(cadre) { detail(Modifier.fillMaxWidth()) }
                etroit -> Box(cadre) { liste(Modifier.fillMaxWidth()) }
                else -> Row(cadre) {
                    liste(Modifier.weight(0.4f))
                    Divider(
                        modifier = Modifier.fillMaxHeight().width(AppSizes.dividerWidth),
                        color = MaterialTheme.colors.onSurface.copy(alpha = 0.12f)
                    )
                    detail(Modifier.weight(0.6f))
                }
            }
        }
    }
}

/** Détail de la consultation [consultation] : par groupe pour un troupeau, sinon celui de l'individu. */
@Composable
private fun DetailDeConsultation(
    viewModel: AnimalDetailViewModel,
    animal: AnimalEv?,
    consultation: ConsultationEv,
    onFermer: () -> Unit
) {
    val references by viewModel.availableReferences.collectAsState()
    val types = animal?.typesTroupeau
    if (types == null) AppConsultationDetailView(consultation, references, viewModel, onFermer)
    else DetailConsultationTroupeau(
        consultation = consultation,
        types = types,
        references = references,
        onEdit = { viewModel.editConsultationFullScreen(consultation) },
        onDismiss = onFermer
    )
}

/** Consultations de la plus récente à la plus ancienne (sans date : comme au 1er janvier 2000). */
@Composable
private fun ListeConsultations(
    viewModel: AnimalDetailViewModel,
    animal: AnimalEv?,
    selection: ConsultationEv?,
    lectureSeule: Boolean,
    onOuvrir: () -> Unit,
    modifier: Modifier
) {
    val auteurs = auteursConnus(animal)
    var aSupprimer by remember { mutableStateOf<ConsultationEv?>(null) }

    Column(
        modifier = modifier.fillMaxHeight().padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
    ) {
        Divider(color = MaterialTheme.colors.onSurface.copy(alpha = 0.12f), thickness = AppSizes.dividerHeight)
        Text(translate(Consultation.TITLE), style = MaterialTheme.typography.h6, color = VetNutriColors.Primary)
        when {
            animal == null -> Unit
            animal.consultations.isEmpty() -> CenteredMessage(translate(Consultation.NONE), Modifier.weight(1f))
            else -> {
                val references by viewModel.availableReferences.collectAsState()
                val triees = remember(animal) {
                    animal.consultations.sortedByDescending { it.date ?: LocalDate(2000, 1, 1) }
                }
                // Ce qui manque à chaque consultation pour calculer les besoins
                val manques = remember(triees, references, animal.typesTroupeau, lectureSeule) {
                    if (lectureSeule) return@remember emptyMap<String, List<String>>()
                    val connues = references.takeIf { it.isNotEmpty() }
                    triees.associate { c ->
                        val groupes = animal.typesTroupeau?.let { groupesIncompletsTroupeau(it, c, connues) }
                        c.uuid to c.manques(references, groupes).enTexte()
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AppSizes.cardSpacing)
                ) {
                    items(triees, key = { it.uuid }) { consultation ->
                        CarteDeConsultation(
                            consultation = consultation,
                            choisie = selection?.uuid == consultation.uuid,
                            auteurs = auteurs[consultation.uuid]?.let { libelleAuteurs(it) },
                            aCompleter = manques[consultation.uuid].orEmpty(),
                            onClick = {
                                viewModel.selectConsultation(consultation)
                                onOuvrir()
                            }
                        ) {
                            if (!lectureSeule) ActionsDeConsultation(
                                viewModel = viewModel,
                                consultation = consultation,
                                // La dernière consultation de l'animal ne se supprime pas
                                onSupprimer = if (triees.size > 1) ({ aSupprimer = consultation }) else null
                            )
                        }
                    }
                }
            }
        }
    }

    aSupprimer?.let { consultation ->
        ConfirmDialog(
            title = translate(Consultation.DELETE_CONSULTATION),
            message = translate(Consultation.DELETE_CONSULTATION_CONFIRM),
            onConfirm = {
                viewModel.deleteConsultation(consultation)
                aSupprimer = null
            },
            onDismiss = { aSupprimer = null },
            isDestructive = true
        )
    }
}

/** Crayon, puis le reste dans un menu : la suppression (impossible si [onSupprimer] est null) n'est pas à côté. */
@Composable
private fun ActionsDeConsultation(
    viewModel: AnimalDetailViewModel,
    consultation: ConsultationEv,
    onSupprimer: (() -> Unit)?
) = Column(
    modifier = Modifier.padding(top = AppSizes.paddingMedium, end = AppSizes.paddingMedium),
    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
) {
    val libelleModifier = translate(Consultation.EDIT_CONSULTATION)
    IconButtonWithTooltip(
        imageVector = AppIcons.Edit,
        contentDescription = libelleModifier,
        tooltip = libelleModifier,
        onClick = { viewModel.editConsultationFullScreen(consultation) },
        tint = VetNutriColors.Primary,
        iconModifier = Modifier.size(AppSizes.iconSizeMedium)
    )
    MenuActions(
        listOf(
            ActionMenu(
                translate("consultation.suivi"), AppIcons.Add, { viewModel.creerConsultationDeSuivi(consultation) }
            ),
            ActionMenu(
                translate(Consultation.DUPLICATE_CONSULTATION), AppIcons.ContentCopy,
                { viewModel.duplicateConsultation(consultation) }
            ),
            ActionMenu(
                translate(Consultation.DELETE_CONSULTATION), AppIcons.Delete, { onSupprimer?.invoke() },
                active = onSupprimer != null, danger = true
            )
        )
    )
}

/**
 * Consultation dans la liste. [auteurs] : « Créée par … » (compte connecté) ; [aCompleter] : ce qui manque pour
 * calculer les besoins ; [actions] à droite.
 */
@Composable
private fun CarteDeConsultation(
    consultation: ConsultationEv,
    choisie: Boolean,
    auteurs: String?,
    aCompleter: List<String>,
    onClick: () -> Unit,
    actions: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth()
            .padding(vertical = AppSizes.paddingSmall, horizontal = AppSizes.paddingXXSmall),
        elevation = if (choisie) AppSizes.cardElevationSelected else AppSizes.cardElevationNormal,
        backgroundColor =
            if (choisie) VetNutriColors.Primary.copy(alpha = 0.12f) else MaterialTheme.colors.surface,
        shape = MaterialTheme.shapes.medium,
        border =
            if (choisie) BorderStroke(AppSizes.borderWidth, VetNutriColors.Primary.copy(alpha = 0.5f))
            else BorderStroke(AppSizes.borderWidth * 0.5f, Color.LightGray.copy(alpha = 0.5f))
    ) {
        // Toute la carte est cliquable : l'effet de survol couvre la carte entière
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
            Column(
                modifier = Modifier.weight(1f).padding(AppSizes.paddingMedium),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                val styles = MaterialTheme.typography
                val petite = AppSizes.iconSizeXSmall
                LigneDeCarte(
                    icone = AppIcons.DateRange,
                    texte = consultation.date?.enTexte() ?: translate(AnimalDetail.UNKNOWN_DATE),
                    style = styles.subtitle1,
                    couleur = VetNutriColors.Primary
                )
                consultation.weight?.let { poids ->
                    val texte = translate(AnimalDetail.WEIGHT_KG_FORMAT, nombreLisible(poids))
                    LigneDeCarte(AppIcons.Weight, texte, styles.caption, Color.Gray, taille = petite)
                }
                if (aCompleter.isNotEmpty()) Text(
                    text = translate("consultation.aCompleter", aCompleter.joinToString()),
                    style = styles.caption,
                    color = VetNutriColors.OnSecondary,
                    modifier = Modifier.background(VetNutriColors.Secondary, MaterialTheme.shapes.small)
                        .padding(horizontal = AppSizes.paddingSmall, vertical = 2.dp)
                )
                auteurs?.let { Text(it, style = styles.caption, color = Color.Gray) }
                Divider(
                    modifier = Modifier.padding(vertical = AppSizes.paddingXXSmall),
                    color = Color.LightGray,
                    thickness = AppSizes.dividerHeight * 0.5f
                )
                if (consultation.objectConsult.isNotBlank()) LigneDeCarte(
                    icone = AppIcons.Info,
                    texte = consultation.objectConsult,
                    style = styles.body1,
                    couleur = VetNutriColors.Secondary,
                    couleurTexte = Color.Unspecified,
                    lignes = 2
                )
                if (consultation.observation.isNotEmpty())
                    LigneDeCarte(AppIcons.Info, consultation.observation, styles.body2, Color.Gray, lignes = 1)
                if (consultation.rations.isNotEmpty()) LigneDeCarte(
                    icone = AppIcons.Ration,
                    texte = translate(AnimalDetail.RATIONS_COUNT_FORMAT, consultation.rations.size.toString()),
                    style = styles.caption,
                    couleur = VetNutriColors.Secondary,
                    taille = petite
                )
            }
            actions()
        }
    }
}

/** Icône et texte d'une carte ; un extrait de [lignes] lignes a son icône en haut, une ligne courte au milieu. */
@Composable
private fun LigneDeCarte(
    icone: ImageVector,
    texte: String,
    style: TextStyle,
    couleur: Color,
    couleurTexte: Color = couleur,
    taille: Dp = AppSizes.iconSizeSmall,
    lignes: Int? = null
) = Row(
    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
    verticalAlignment = if (lignes == null) Alignment.CenterVertically else Alignment.Top
) {
    Icon(icone, contentDescription = null, Modifier.size(taille), tint = couleur)
    Text(
        text = texte,
        style = style,
        color = couleurTexte,
        maxLines = lignes ?: Int.MAX_VALUE,
        overflow = if (lignes == null) TextOverflow.Clip else TextOverflow.Ellipsis
    )
}

/**
 * Traçabilité : qui a créé et modifié chaque consultation, selon l'espace connecté. Pour une fiche ou une consultation
 * importée (copie d'examen, cas reçu), le serveur ne connaît que l'auteur de l'import : seuls sont donnés les auteurs
 * joints au cas ([LocalAuteursDuCas]).
 */
@Composable
private fun auteursConnus(animal: AnimalEv?): Map<String, AuteursConsultation> {
    val synchronisation = LocalSynchronisation.current
    val idAnimal = animal?.uuid.orEmpty()
    val consultations = animal?.consultations.orEmpty()
    val auteursViewModel = rememberViewModel(synchronisation, animal?.uuid) {
        AuteursConsultationsViewModel({ synchronisation?.auteurs() }, idAnimal)
    }
    LaunchedEffect(auteursViewModel, consultations.map { it.uuid to it.versionEnLigne }) {
        if (idAnimal.isNotEmpty() && !idAnimal.startsWith(PREFIXE_COPIE_EN_LIGNE)) auteursViewModel.charger()
    }
    val duServeur by auteursViewModel.auteurs.collectAsState()
    val duCas = LocalAuteursDuCas.current
    return remember(duServeur, duCas, consultations) {
        duServeur.filterKeys { !it.startsWith(PREFIXE_COPIE_EN_LIGNE) } +
            consultations.mapNotNull { c -> duCas[identifiantDansLeCas(c.uuid)]?.let { c.uuid to it } }
    }
}

/** « Créée par A le … · modifiée par B le … » ; la modification n'est dite que si elle diffère. */
private fun libelleAuteurs(auteurs: AuteursConsultation): String? {
    fun phrase(cle: String, auteur: AuteurLigne?, date: String?): String? = auteur?.let {
        translate(cle, nomOuInconnu(it.displayName?.ouNullSiVide()), dateHeureIsoLisible(date))
    }
    return listOfNotNull(
        phrase("consultation.auteur.creee", auteurs.createdBy, auteurs.createdAt),
        if (auteurs.updatedAt == auteurs.createdAt) null
        else phrase("consultation.auteur.modifiee", auteurs.updatedBy, auteurs.updatedAt)
    ).joinToString(" · ").ifEmpty { null }
}
