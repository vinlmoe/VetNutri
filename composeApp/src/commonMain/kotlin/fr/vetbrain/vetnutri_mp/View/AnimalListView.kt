package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.FloatingActionButton
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Scaffold
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.ActionMenu
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampChoix
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.EtatVide
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.MenuActions
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ExamSession
import fr.vetbrain.vetnutri_mp.Data.especesTroupeau
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Animal
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalList
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.traduireRace
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Service.ShareLink
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.orUserError
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalListViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch

/**
 * Liste des animaux : recherche, filtres et tri, accès aux aliments et aux données de calcul, import rapide d'un
 * partage ou, pendant un examen, export de la copie.
 */
@Composable
fun AnimalListView(
    viewModel: AnimalListViewModel,
    onAddAnimal: () -> Unit,
    onSelectAnimal: (AnimalEv) -> Unit,
    onShowFoodList: () -> Unit,
    onShowCalculationTabs: (() -> Unit)?,
    examSession: ExamSession? = null,
    modifier: Modifier = Modifier,
    /** Import rapide d'un partage (jsonbin) proposé ; la version web ne le propose pas. */
    importRapide: Boolean = true
) {
    val portee = rememberCoroutineScope()
    var exportEnCours by remember { mutableStateOf(false) }
    var export by remember { mutableStateOf<Result<ShareLink>?>(null) }
    var importOuvert by remember { mutableStateOf(false) }
    var filtresOuverts by remember { mutableStateOf(false) }
    // Animal importé seul : sa fiche s'ouvre une fois le bilan de l'import refermé
    var animalAOuvrir by remember { mutableStateOf<String?>(null) }
    var remplacement by remember { mutableStateOf<DemandeRemplacement?>(null) }

    LaunchedEffect(Unit) { viewModel.loadAnimals() }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = onAddAnimal, backgroundColor = VetNutriColors.Primary) {
                Icon(
                    imageVector = AppIcons.Add,
                    contentDescription = translate(AnimalList.ADD_ANIMAL_DESC),
                    tint = VetNutriColors.OnPrimary
                )
            }
        }
    ) { marges ->
        Column(
            modifier = modifier.fillMaxSize().padding(marges).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(8.dp))
            // À la ligne plutôt que de couper un mot (petit écran, échelle agrandie)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BoutonPrincipal(translate(AnimalList.FOOD_LIST), Modifier.weight(1f), onClick = onShowFoodList)
                if (onShowCalculationTabs != null) BoutonPrincipal(
                    texte = translate(AnimalList.CALCULATION_DATA),
                    modifier = Modifier.weight(1f),
                    onClick = onShowCalculationTabs
                )
                if (examSession != null) Button(
                    onClick = {
                        exportEnCours = true
                        portee.launch {
                            val resultat = viewModel.exportExamAnimalsToJsonBin(examSession)
                            exportEnCours = false
                            export = resultat
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        backgroundColor = VetNutriColors.Secondary,
                        contentColor = Color.White
                    )
                ) { Text(translate(AnimalList.EXPORT_EXAM)) }
                else if (importRapide) BoutonPrincipal(translate(AnimalList.QUICK_IMPORT), Modifier.weight(1f)) {
                    importOuvert = true
                }
            }
            Spacer(Modifier.height(16.dp))
            FiltresDeLaListe(viewModel, onTriEtFiltres = { filtresOuverts = true })
            Spacer(Modifier.height(16.dp))
            Animaux(viewModel, enExamen = examSession != null, onAddAnimal, onSelectAnimal)
        }
    }

    if (exportEnCours) DialogueExportEnCours()
    export?.let { resultat -> DialogueResultatExport(resultat, onFermer = { export = null }) }
    if (importOuvert) DialogueImportRapide(onFermer = { importOuvert = false }) { lien ->
        portee.launch {
            val resultat = viewModel.importFromJsonBin(lien) { noms ->
                val demande = DemandeRemplacement(noms).also { remplacement = it }
                demande.reponse.await().also { remplacement = null }
            }
            resultat?.let(viewModel::setImportResult)
            animalAOuvrir = (resultat as? AnimalListViewModel.ImportResult.Success)?.animalIds?.singleOrNull()
            viewModel.loadAnimals()
            importOuvert = false
        }
    }
    DialoguesDImport(viewModel) { valide ->
        val id = animalAOuvrir.takeIf { valide }
        animalAOuvrir = null
        if (id != null) portee.launch {
            viewModel.getAnimalById(id).orUserError(translate("erreur.raison.animalImporte"))?.let(onSelectAnimal)
        }
    }
    remplacement?.let { demande ->
        ConfirmDialog(
            title = translate(AnimalList.IMPORT_REPLACE_TITLE),
            message = translate(AnimalList.IMPORT_REPLACE_MESSAGE, demande.animaux.joinToString()),
            confirmText = translate(AnimalList.IMPORT_REPLACE_CONFIRM),
            onConfirm = { demande.reponse.complete(true) },
            onDismiss = { demande.reponse.complete(false) },
            isDestructive = true
        )
    }
    if (filtresOuverts)
        DialogueTriEtFiltres(viewModel, enExamen = examSession != null, onFermer = { filtresOuverts = false })
}

/** Question en attente pendant un import : remplacer ces [animaux], déjà dans la base ? */
private class DemandeRemplacement(val animaux: List<String>) {
    val reponse = CompletableDeferred<Boolean>()
}

/** Recherche, espèce et bouton du tri : sur une ligne, ou la recherche au-dessus en écran étroit. */
@Composable
private fun FiltresDeLaListe(viewModel: AnimalListViewModel, onTriEtFiltres: () -> Unit) {
    val recherche by viewModel.searchQuery.collectAsState()
    val espece by viewModel.selectedEspece.collectAsState()
    val inclus by viewModel.keywordIncludeIds.collectAsState()
    val exclus by viewModel.keywordExcludeIds.collectAsState()
    val tri by viewModel.sortOrder.collectAsState()
    val dossiersExamen by viewModel.showExamDossiers.collectAsState()
    val filtre = inclus.isNotEmpty() || exclus.isNotEmpty() || dossiersExamen ||
        tri != AnimalListViewModel.AnimalSortOrder.NAME_ASC

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val etroit = maxWidth < 560.dp

        @Composable
        fun champEspece(modifier: Modifier) = ChampChoix(
            valeur = espece,
            options = viewModel.availableEspeces,
            texte = {
                it?.translateEnum() ?: if (etroit) translate(Animal.SPECIES) else Espece.CH.translateEnum()
            },
            libelle = null,
            onChoix = { viewModel.setSelectedEspece(it) },
            modifier = modifier,
            action = translate(Animal.SPECIES)
        )

        if (etroit) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChampRechercheAnimaux(recherche, translate(General.SEARCH), { viewModel.setSearchQuery(it) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                champEspece(Modifier.weight(1f))
                BoutonTriEtFiltres(filtre, onTriEtFiltres, Modifier.weight(1f), avecTexte = true)
            }
        } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val champs = listOf(Animal.NAME, Animal.OWNER, Animal.BREED).joinToString { translate(it) }
            ChampRechercheAnimaux(
                recherche, "${translate(General.SEARCH)} (ID, $champs)", { viewModel.setSearchQuery(it) },
                Modifier.weight(2f)
            )
            champEspece(Modifier.weight(1f))
            BoutonTriEtFiltres(filtre, onTriEtFiltres, Modifier.width(52.dp), avecTexte = false)
        }
    }
}

@Composable
private fun ChampRechercheAnimaux(
    recherche: String,
    indication: String,
    onRecherche: (String) -> Unit,
    modifier: Modifier = Modifier
) = ChampTexte(
    value = recherche,
    onValueChange = onRecherche,
    modifier = modifier.fillMaxWidth(),
    placeholder = { Text(indication, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
    trailingIcon = {
        if (recherche.isNotEmpty()) {
            val effacer = translate("commun.effacer")
            IconButtonWithTooltip(Icons.Default.Clear, effacer, effacer, onClick = { onRecherche("") })
        }
    },
    singleLine = true
)

/** Ouvre le tri et les filtres ; un point signale qu'ils changent la liste ([actifs]). À la hauteur des champs. */
@Composable
private fun BoutonTriEtFiltres(actifs: Boolean, onClick: () -> Unit, modifier: Modifier, avecTexte: Boolean) {
    val libelle = translate(AnimalList.SORT_AND_FILTERS)
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(56.dp),
        contentPadding = if (avecTexte) ButtonDefaults.ContentPadding else PaddingValues(0.dp)
    ) {
        Icon(Icons.Default.Tune, contentDescription = libelle.takeIf { !avecTexte })
        if (avecTexte) {
            Spacer(Modifier.width(AppSizes.paddingSmall))
            Text(libelle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (actifs) {
            Spacer(Modifier.width(if (avecTexte) AppSizes.paddingSmall else 6.dp))
            Box(Modifier.size(8.dp).background(VetNutriColors.Primary, shape = MaterialTheme.shapes.small))
        }
    }
}

/** Fiches trouvées, ou pourquoi il n'y en a pas. */
@Composable
private fun Animaux(
    viewModel: AnimalListViewModel,
    enExamen: Boolean,
    onAjouter: () -> Unit,
    onOuvrir: (AnimalEv) -> Unit
) {
    val animaux by viewModel.animals.collectAsState()
    val chargee by viewModel.listeChargee.collectAsState()
    val dossiersExamen by viewModel.showExamDossiers.collectAsState()
    if (animaux.isNotEmpty()) {
        LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(animaux, key = { it.uuid }, contentType = { "animal" }) { animal ->
                CarteAnimal(
                    animal = animal,
                    enExamen = enExamen,
                    dossiersExamen = dossiersExamen,
                    onOuvrir = { onOuvrir(animal) },
                    onSupprimer = { viewModel.deleteAnimal(animal) }
                )
            }
        }
        return
    }
    val recherche by viewModel.searchQuery.collectAsState()
    val espece by viewModel.selectedEspece.collectAsState()
    val inclus by viewModel.keywordIncludeIds.collectAsState()
    val exclus by viewModel.keywordExcludeIds.collectAsState()
    when {
        // Première lecture en cours : rien n'est encore vide
        !chargee -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = VetNutriColors.Primary)
        }
        dossiersExamen -> EtatVide(translate(AnimalList.NO_EXAM_DOSSIERS_FOUND))
        recherche.isEmpty() && espece == null && inclus.isEmpty() && exclus.isEmpty() -> EtatVide(
            titre = translate(AnimalList.NO_ANIMAL_FOUND),
            explication = translate("animalList.noAnimalHint"),
            libelleAction = translate(AnimalList.ADD_ANIMAL_DESC),
            onAction = onAjouter
        )
        else -> EtatVide(translate(AnimalList.NO_FILTER_RESULTS))
    }
}

/** Animal dans la liste : toute la carte ouvre la fiche ; la suppression est dans le menu, loin de ce geste. */
@Composable
private fun CarteAnimal(
    animal: AnimalEv,
    enExamen: Boolean,
    dossiersExamen: Boolean,
    onOuvrir: () -> Unit,
    onSupprimer: () -> Unit
) {
    var suppressionDemandee by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth(), elevation = 4.dp) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .clickable(
                    onClickLabel = translate(AnimalList.VIEW_DETAILS_TOOLTIP),
                    role = Role.Button,
                    onClick = onOuvrir
                )
                .padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) { ResumeAnimal(animal, enExamen, dossiersExamen) }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = translate(AnimalList.DETAILS_DESC),
                tint = VetNutriColors.Primary
            )
            val supprimer = ActionMenu(
                translate(General.DELETE), Icons.Default.Delete, { suppressionDemandee = true }, danger = true
            )
            MenuActions(listOf(supprimer))
        }
    }

    if (suppressionDemandee) ConfirmDialog(
        title = translate(Animal.DELETE_ANIMAL),
        message = translate(Animal.DELETE_ANIMAL_CONFIRM),
        onConfirm = {
            onSupprimer()
            suppressionDemandee = false
        },
        onDismiss = { suppressionDemandee = false }
    )
}

/** Nom, espèce (celles des individus pour un troupeau), race, propriétaire et rattachement à un examen. */
@Composable
private fun ResumeAnimal(animal: AnimalEv, enExamen: Boolean, dossiersExamen: Boolean) {
    @Composable
    fun ligne(texte: String, couleur: Color = Color.Unspecified) =
        Text(texte, style = MaterialTheme.typography.body2, color = couleur)

    @Composable
    fun champ(cle: String, valeur: String?, couleur: Color = Color.Unspecified) {
        if (!valeur.isNullOrBlank()) ligne("${translate(cle)}${deuxPoints()} $valeur", couleur)
    }

    Text(animal.nom, style = MaterialTheme.typography.h6)
    if (animal.estTroupeau) ligne(
        translate(
            "troupeau.resumeListe",
            texteNbAnimaux(animal.effectifTroupeau), animal.typesTroupeau.orEmpty().size.toString()
        ),
        VetNutriColors.Primary
    )
    animal.id?.takeIf { it.isNotBlank() }?.let { ligne(translate(AnimalList.ID_VALUE, it)) }
    val especes = if (animal.estTroupeau) animal.especesTroupeau() else listOf(animal.getEspece())
    ligne("${translate(Animal.SPECIES)}${deuxPoints()} ${especes.joinToString { it.translateEnum() }}")
    champ(Animal.BREED, traduireRace(animal.race, animal.getEspece()))
    champ(Animal.OWNER, animal.ownerName)
    if (enExamen || dossiersExamen) champ(
        Animal.EXAM_EXERCISE_ID,
        animal.examExerciseId,
        if (dossiersExamen) VetNutriColors.Secondary else VetNutriColors.Primary
    )
    if (dossiersExamen) animal.examStudentId?.takeIf { it.isNotBlank() }?.let {
        ligne(translate(AnimalList.STUDENT_ID_VALUE, it), VetNutriColors.Secondary)
    }
}
