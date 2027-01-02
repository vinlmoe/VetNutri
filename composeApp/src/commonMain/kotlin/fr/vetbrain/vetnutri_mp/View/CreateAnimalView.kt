package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.FloatingActionButton
import androidx.compose.material.Icon
import androidx.compose.material.Scaffold
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import fr.vetbrain.vetnutri_mp.Components.BandeauxStatutEspeces
import fr.vetbrain.vetnutri_mp.Components.ChampChoix
import fr.vetbrain.vetnutri_mp.Components.ChampRace
import fr.vetbrain.vetnutri_mp.Components.ChampSexe
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DialogueDate
import fr.vetbrain.vetnutri_mp.Components.ErreurDeChamp
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ExamSession
import fr.vetbrain.vetnutri_mp.Data.manques
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Animal
import fr.vetbrain.vetnutri_mp.Localization.nomAvecStatut
import fr.vetbrain.vetnutri_mp.Localization.traduireRace
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.aujourdhui
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.ViewModel.CreateAnimalViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ESPECE_DE_DEPART

/**
 * Création d'un animal ou d'un troupeau ; [onAnimalCreated] une fois la fiche enregistrée. Pendant un examen, le numéro
 * de l'exercice est exigé et la fiche rattachée à l'étudiant.
 */
@Composable
fun CreateAnimalView(
    viewModel: CreateAnimalViewModel,
    onAnimalCreated: (AnimalEv) -> Unit,
    examSession: ExamSession? = null,
    modifier: Modifier = Modifier
) {
    val animal by viewModel.animal.collectAsState()
    val enregistre by viewModel.saveSuccess.collectAsState()
    val nomManquant by viewModel.nomManquant.collectAsState()
    val groupesIncomplets by viewModel.groupesIncomplets.collectAsState()
    var exerciceManquant by remember { mutableStateOf(false) }
    // Ordre des champs au clavier (Entrée passe au suivant)
    val focusExercice = remember { FocusRequester() }
    val focusNom = remember { FocusRequester() }
    val focusProprietaire = remember { FocusRequester() }
    val focusDate = remember { FocusRequester() }

    LaunchedEffect(enregistre) {
        if (enregistre) {
            viewModel.resetSaveStatus()
            onAnimalCreated(animal)
            viewModel.resetAnimal()
        }
    }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    exerciceManquant = examSession != null && animal.examExerciseId.isNullOrBlank()
                    if (!exerciceManquant) {
                        if (examSession != null) viewModel.updateAnimal(animal.rattacheA(examSession))
                        viewModel.saveAnimal()
                    }
                },
                backgroundColor = VetNutriColors.Primary
            ) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = translate(Animal.SAVE_ANIMAL_DESC),
                    tint = VetNutriColors.OnPrimary
                )
            }
        }
    ) { marges ->
        Column(
            modifier = modifier.fillMaxSize()
                .padding(marges)
                .padding(AppSizes.paddingMedium)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            SelecteurIndividuTroupeau(
                estTroupeau = animal.estTroupeau,
                onChange = { troupeau ->
                    // L'espèce de départ n'est pas un choix : le groupe doit dire la sienne
                    val groupes = animal.typesTroupeau
                        ?: typesTroupeauParDefaut(animal.getEspece().takeIf { it != ESPECE_DE_DEPART })
                    viewModel.updateAnimal(animal.copy(typesTroupeau = groupes.takeIf { troupeau }))
                },
                modifier = Modifier.fillMaxWidth()
            )
            ChampEnchaine(
                cle = Animal.ID,
                valeur = animal.id.orEmpty(),
                onValeur = { viewModel.updateAnimal(animal.copy(id = it)) },
                suivant = if (examSession != null) focusExercice else focusNom
            )
            if (examSession != null) ChampEnchaine(
                cle = Animal.EXAM_EXERCISE_ID,
                valeur = animal.examExerciseId.orEmpty(),
                onValeur = {
                    exerciceManquant = false
                    viewModel.updateAnimal(animal.copy(examExerciseId = it))
                },
                suivant = focusNom,
                focus = focusExercice,
                erreur = "error.invalidValue".takeIf { exerciceManquant }
            )
            ChampEnchaine(
                cle = Animal.NAME,
                valeur = animal.nom,
                onValeur = { viewModel.updateAnimal(animal.copy(nom = it)) },
                suivant = focusProprietaire,
                focus = focusNom,
                erreur = Animal.NAME_REQUIRED.takeIf { nomManquant }
            )
            ChampEnchaine(
                cle = Animal.OWNER,
                valeur = animal.ownerName,
                onValeur = { viewModel.updateAnimal(animal.copy(ownerName = it)) },
                suivant = focusDate,
                focus = focusProprietaire
            )
            // Troupeau : groupes d'individus (espèce, race, sexe) à la place des champs de l'individu
            val types = animal.typesTroupeau
            if (types == null) ChampsDeLIndividu(viewModel, animal, focusDate)
            else EditeurTypesTroupeau(
                types = types,
                onChange = { viewModel.updateAnimal(animal.copy(typesTroupeau = it.toMutableList())) },
                modifier = Modifier.fillMaxWidth(),
                manques = { if (groupesIncomplets) it.manques() else emptySet() }
            )
            ChampTexte(
                value = animal.summary,
                onValueChange = { viewModel.updateAnimal(animal.copy(summary = it)) },
                label = { Text(translate(Animal.SUMMARY)) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
        }
    }
}

/** Fiche de l'étudiant de la session d'examen. */
private fun AnimalEv.rattacheA(session: ExamSession): AnimalEv = copy(
    exam = true,
    examStudentId = session.studentId.trim(),
    examStudentNumber = session.studentNumber.trim(),
    examExerciseId = examExerciseId?.trim()
)

/** Champ d'une ligne où Entrée passe au champ [suivant] ; [erreur] : clé du message affiché dessous. */
@Composable
private fun ChampEnchaine(
    cle: String,
    valeur: String,
    onValeur: (String) -> Unit,
    suivant: FocusRequester,
    focus: FocusRequester? = null,
    erreur: String? = null
) {
    ChampTexte(
        value = valeur,
        onValueChange = onValeur,
        label = { Text(translate(cle)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        keyboardActions = KeyboardActions(onNext = { suivant.requestFocus() }),
        modifier = Modifier.fillMaxWidth().then(focus?.let { Modifier.focusRequester(it) } ?: Modifier),
        isError = erreur != null
    )
    ErreurDeChamp(erreur?.let { translate(it) })
}

/** Espèce, race, date de naissance et sexe : sans objet pour un troupeau. */
@Composable
private fun ChampsDeLIndividu(viewModel: CreateAnimalViewModel, animal: AnimalEv, focusDate: FocusRequester) {
    val texteDate by viewModel.texteDateNaissance.collectAsState()
    val dateInvalide by viewModel.dateInvalide.collectAsState()
    var calendrierOuvert by remember { mutableStateOf(false) }
    val racesConnues by produceState(emptyList<String>(), animal.specieId) {
        value = lireOuNull("CreateAnimalView", "Races déjà saisies illisibles") {
            viewModel.getRacesBySpecies(animal.specieId)
        }.orEmpty()
    }

    ChampEspece(animal.getEspece()) { viewModel.updateAnimal(animal.copy(specieId = it.label)) }

    // Dans la langue de l'interface à l'ouverture, puis telle que saisie (pas de traduction pendant la frappe)
    var race by remember(animal.uuid, animal.versionEnLigne) {
        mutableStateOf(traduireRace(animal.race, animal.getEspece()))
    }
    ChampRace(
        value = race,
        onValueChange = {
            race = it
            viewModel.updateAnimal(animal.copy(race = it))
        },
        espece = animal.getEspece(),
        racesConnues = racesConnues,
        label = translate(Animal.BREED),
        modifier = Modifier.fillMaxWidth()
    )
    ChampTexte(
        value = texteDate,
        onValueChange = { viewModel.saisirDateNaissance(it) },
        label = { Text(translate(Animal.BIRTH_DATE_OPTIONAL)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        modifier = Modifier.fillMaxWidth().focusRequester(focusDate),
        isError = dateInvalide
    )
    if (dateInvalide) ErreurDeChamp(translate(Animal.INVALID_DATE_FORMAT))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { calendrierOuvert = true }) { Text(translate("general.selectDate")) }
        TextButton(onClick = { viewModel.saisirDateNaissance(aujourdhui().enTexte()) }) {
            Text(translate("general.today"))
        }
    }
    if (calendrierOuvert) DialogueDate(
        initiale = null,
        onFermer = { calendrierOuvert = false },
        libelleValider = translate("general.confirm")
    ) { viewModel.saisirDateNaissance(it.enTexte()) }
    ChampSexe(
        sexe = animal.sexe(),
        onSexe = { viewModel.updateAnimal(animal.copy(sexId = it?.id ?: Sex.ID_NON_PRECISE)) },
        modifier = Modifier.fillMaxWidth()
    )
}

/** Espèce d'un animal, parmi celles que l'application connaît, et son avertissement si elle est en test. */
@Composable
internal fun ChampEspece(espece: Espece, onEspece: (Espece) -> Unit) = Column(Modifier.fillMaxWidth()) {
    ChampChoix(
        valeur = espece,
        options = Espece.parStatut,
        texte = { it.nomAvecStatut() },
        libelle = translate(Animal.SPECIES),
        onChoix = onEspece,
        modifier = Modifier.fillMaxWidth()
    )
    BandeauxStatutEspeces(listOf(espece))
}
