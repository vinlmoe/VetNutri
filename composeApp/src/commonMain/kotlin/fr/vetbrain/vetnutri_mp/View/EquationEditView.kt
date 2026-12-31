package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Scaffold
import androidx.compose.material.Surface
import androidx.compose.material.Tab
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AdaptiveTabRow
import fr.vetbrain.vetnutri_mp.Components.BoutonListe
import fr.vetbrain.vetnutri_mp.Components.BoutonOuvrirReference
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampListe
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.MenuListe
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Data.BesoinsCalcules
import fr.vetbrain.vetnutri_mp.Data.Equation
import fr.vetbrain.vetnutri_mp.Data.estNutrimentAnalysisRatio
import fr.vetbrain.vetnutri_mp.Data.libelleActivite
import fr.vetbrain.vetnutri_mp.Enumer.ActivitePhysique
import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.EquationType
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Animal
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.ExpressionEvaluator
import fr.vetbrain.vetnutri_mp.Utils.VariablesEquation
import fr.vetbrain.vetnutri_mp.ViewModel.EquationViewModel

/** Édite et essaie l'équation [equationId], ou en crée une s'il est null. */
@Composable
fun EquationEditView(viewModel: EquationViewModel, equationId: String?, onNavigateBack: () -> Unit) {
    val equation by viewModel.currentEquation.collectAsState()
    val enChargement by viewModel.isLoading.collectAsState()
    val erreur by viewModel.operationMessage.collectAsState()
    val enregistree by viewModel.saveSuccessful.collectAsState()
    var onglet by remember { mutableStateOf(0) }

    LaunchedEffect(equationId) {
        viewModel.clearOperationMessage()
        if (equationId.isNullOrEmpty()) viewModel.createNewEquation() else viewModel.loadEquation(equationId)
    }
    LaunchedEffect(enregistree) {
        if (enregistree) {
            // Le ViewModel survit à l'écran : resté vrai, il refermerait aussitôt la prochaine équation ouverte
            viewModel.clearOperationMessage()
            onNavigateBack()
        }
    }

    // Compte associé : équation de la base partagée ou d'un groupe en lecture seule
    val ficheSync = rememberFicheSync("EQUATIONS", equationId)
    val lectureSeule = ficheEnLectureSeule(ficheSync)

    Scaffold(
        topBar = {
            TopBarSimple(
                translate(if (equationId == null) "equation.edition.nouvelle" else "equation.edition.modifier"),
                onNavigateBack
            )
        }
    ) { marges ->
        Box(Modifier.fillMaxSize().padding(marges)) {
            Column(Modifier.fillMaxSize()) {
                BandeauFicheSynchronisee(ficheSync)
                AdaptiveTabRow(onglet, tabCount = 2, contentColor = VetNutriColors.Primary) {
                    Tab(
                        selected = onglet == 0,
                        onClick = { onglet = 0 },
                        text = { Text(translate("auto.view.equationeditview.edition")) },
                        icon = { Icon(Icons.Default.Edit, contentDescription = null) }
                    )
                    Tab(
                        selected = onglet == 1,
                        onClick = { onglet = 1 },
                        text = { Text(translate("auto.view.equationeditview.test")) },
                        icon = { Icon(Icons.Default.PlayArrow, contentDescription = null) }
                    )
                }
                if (onglet == 0) OngletEdition(viewModel, equation, lectureSeule) else OngletEssai(equation)
            }
            if (enChargement) CircularProgressIndicator(
                Modifier.align(Alignment.Center), color = VetNutriColors.Primary
            )
            erreur?.let {
                AlertDialog(
                    onDismissRequest = viewModel::clearOperationMessage,
                    title = { Text(translate("general.error")) },
                    text = { Text(it) },
                    confirmButton = {
                        BoutonPrincipal(translate("general.ok"), onClick = viewModel::clearOperationMessage)
                    }
                )
            }
        }
    }
}

/** Champs de l'équation, sa publication, les référentiels où l'associer, et « Enregistrer ». */
@Composable
private fun OngletEdition(viewModel: EquationViewModel, equation: Equation, lectureSeule: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSizes.paddingMedium),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
    ) {
        ChampTexte(
            value = equation.name,
            onValueChange = viewModel::updateName,
            label = { Text(translate("auto.view.equationeditview.nom_de_l_equation")) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        ChampTexte(
            value = equation.description,
            onValueChange = viewModel::updateDescription,
            label = { Text(translate("new_reference.field.description")) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3
        )
        DropdownField(
            label = translate("auto.view.equationeditview.type_d_equation"),
            selectedValue = equation.kind.toEquationType(),
            options = EquationType.entries,
            onValueChange = { viewModel.updateKind(it.toEquationKind()) },
            valueToString = { it.translateEnum() }
        )
        DropdownField(
            label = translate(Animal.SPECIES),
            selectedValue = equation.specie ?: Espece.CH,
            options = Espece.connues,
            onValueChange = viewModel::updateSpecie,
            valueToString = { if (it == Espece.CH) translate("enum.Espece.ALL") else it.translateEnum() }
        )
        NutrimentVise(viewModel, equation)
        ScriptEquation(viewModel, equation)
        PublicationEquation(viewModel, equation)
        if (equation.kind == EquationKind.COMPLEMENTARY_NUTRIENT) ReferentielsAssocies(viewModel, equation)
        BoutonPrincipal(
            translate("auto.view.settingsview.enregistrer"),
            modifier = Modifier.align(Alignment.End).padding(AppSizes.paddingSmall),
            enabled = !lectureSeule
        ) { viewModel.saveCurrentEquation() }
    }
}

/** Nutriment sur lequel porte l'équation, l'unité attendue, et pourquoi un seuil calculé serait ignoré. */
@Composable
private fun NutrimentVise(viewModel: EquationViewModel, equation: Equation) {
    if (viewModel.isNutrientRequired()) {
        val nutriments = remember { listOf(null) + viewModel.getAllNutrients() }
        DropdownField(
            label = translate("auto.view.equationeditview.nutriment_associe"),
            selectedValue = equation.nutrient?.let { choisi -> nutriments.find { it?.label == choisi.label } },
            options = nutriments,
            onValueChange = viewModel::updateNutrient,
            valueToString = { it?.translateEnum() ?: translate("equation.edition.aucunNutriment") }
        )
    }
    if (equation.kind.donneUnSeuil) Column {
        val unite = equation.nutrient?.takeUnless { estNutrimentAnalysisRatio(it) }?.ue?.symbole
        val raisonIgnoree = remember(equation) { BesoinsCalcules.raisonIgnoree(equation) }
        Text(
            translate(
                if (equation.kind == EquationKind.NEEDMAX) "equation.aide.maximum" else "equation.aide.besoin",
                unite ?: translate("equation.aide.uniteDuNutriment")
            ),
            style = MaterialTheme.typography.caption
        )
        raisonIgnoree?.let { Text(it, style = MaterialTheme.typography.caption, color = VetNutriColors.Error) }
    }
}

/** Script de l'équation, variables qu'il cite, connues puis inconnues, et liste de celles à y ajouter. */
@Composable
private fun ScriptEquation(viewModel: EquationViewModel, equation: Equation) {
    val script = equation.equationScript
    val connues by viewModel.recognizedVariables.collectAsState()
    val inconnues by viewModel.unrecognizedVariables.collectAsState()
    val citeActivite = remember(script) {
        ExpressionEvaluator.extraireVariables(script).any { VariableKind.parNom(it) == VariableKind.Activity }
    }
    val proposees = remember { VariablesEquation.proposees() }

    ChampTexte(
        value = script,
        onValueChange = viewModel::updateEquationScript,
        label = { Text(translate("auto.view.equationeditview.script_de_l_equation")) },
        modifier = Modifier.fillMaxWidth(),
        leadingIcon = { Icon(Icons.Default.Code, contentDescription = null) }
    )
    // Ce que vaut chaque choix de la liste « Activité »
    if (citeActivite) Text(
        "${nomVariable(VariableKind.Activity)} (${VariableKind.Activity.label})${deuxPoints()} " +
            ActivitePhysique.entries.joinToString { "${nombreLisible(it.valeur)} = ${libelleActivite(it)}" },
        style = MaterialTheme.typography.caption
    )
    Column {
        LigneACocher(equation.ratio, viewModel::updateRatio) {
            Text(translate("auto.view.equationeditview.equation_de_type_ratio_utiliser_les_nutriments_d"))
        }
        PastilleVariables(translate("equation.edition.reconnues", connues.joinToString()), VetNutriColors.Primary)
        if (inconnues.isNotEmpty()) PastilleVariables(
            translate("equation.edition.nonReconnues", inconnues.joinToString()), Color.Red
        )
    }
    BoutonListe(
        libelle = translate("auto.view.equationeditview.ajouter_une_variable_au_script"),
        options = proposees,
        texte = { (libelle, _) -> libelle },
        onChoix = { (_, nom) -> viewModel.updateEquationScript(if (script.isBlank()) nom else "$script + $nom") },
        modifier = Modifier.fillMaxWidth(),
        icone = Icons.Default.AddCircle
    )
}

@Composable
private fun PastilleVariables(texte: String, fond: Color) = Surface(
    shape = MaterialTheme.shapes.small,
    color = fond,
    contentColor = Color.White,
    modifier = Modifier.padding(start = 4.dp, top = 8.dp, end = 4.dp, bottom = 4.dp)
) { Text(texte, Modifier.padding(4.dp), style = MaterialTheme.typography.caption) }

/** Note et référence bibliographique de l'équation, choisie dans la liste. */
@Composable
private fun PublicationEquation(viewModel: EquationViewModel, equation: Equation) {
    val publications by viewModel.biblioRefs.collectAsState()
    var ouvert by remember { mutableStateOf(false) }
    ChampTexte(
        value = equation.bib.comments,
        onValueChange = viewModel::updateBibNote,
        label = { Text(translate("auto.view.equationeditview.note_bibliographique")) },
        modifier = Modifier.fillMaxWidth(),
        minLines = 2
    )
    Column {
        Box {
            ChampListe(
                valeur = equation.bib.completeRef,
                libelle = translate("graph.refBiblio"),
                action = translate("consultation.edit.ref.select_tooltip"),
                onOuvrir = { ouvert = true },
                modifier = Modifier.fillMaxWidth()
            )
            MenuListe(ouvert, onFermer = { ouvert = false }) {
                if (publications.isEmpty()) DropdownMenuItem(onClick = { ouvert = false }) {
                    Text(translate("reference.none_available"))
                }
                publications.forEach { publication ->
                    DropdownMenuItem(
                        onClick = {
                            viewModel.selectBiblioRef(publication)
                            ouvert = false
                        }
                    ) {
                        val debut = publication.completeRef.take(30)
                        val suite = if (publication.completeRef.length > 30) "..." else ""
                        Text("${publication.firstAuthor} (${publication.year}) - $debut$suite")
                    }
                }
            }
        }
        BoutonOuvrirReference(equation.bib.completeRef, equation.bib.bibtex)
    }
}

/**
 * Référentiels qui complètent un nutriment par cette équation. Tant qu'elle n'est pas enregistrée, les associations
 * attendent son enregistrement.
 */
@Composable
private fun ReferentielsAssocies(viewModel: EquationViewModel, equation: Equation) {
    val referentiels by viewModel.allReferences.collectAsState()
    val equations by viewModel.equations.collectAsState()
    val enAttente by viewModel.pendingReferenceUuids.collectAsState()
    val existante = remember(equations, equation.uuid) { equations.any { it.uuid == equation.uuid } }

    Column {
        Text(
            translate("auto.view.equationeditview.assigner_aux_references"),
            style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        if (!existante) NoteGrise(translate("equation.edition.associationsDifferees"))
        if (referentiels.isEmpty()) NoteGrise(translate("auto.view.equationeditview.aucune_reference_disponible"))
        referentiels.forEach { referentiel ->
            LigneACocher(
                coche = if (existante) referentiel.equationsNut.any { it.uuid == equation.uuid }
                else referentiel.uuid in enAttente,
                onCoche = {
                    if (existante) viewModel.toggleEquationForReference(equation, referentiel)
                    else viewModel.togglePendingReferenceAssociation(referentiel.uuid)
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(referentiel.nom) }
        }
    }
}

@Composable
private fun NoteGrise(texte: String) = Text(texte, style = MaterialTheme.typography.caption, color = Color.Gray)
