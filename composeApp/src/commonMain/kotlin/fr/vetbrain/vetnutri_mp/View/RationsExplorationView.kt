package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Data.ScenarioExploration
import fr.vetbrain.vetnutri_mp.Data.ValeurNutritionnelle
import fr.vetbrain.vetnutri_mp.Data.formaterQuantite
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.View.AnalNut.AnalyseNutritionnelleCard
import fr.vetbrain.vetnutri_mp.View.AnalNut.ContexteBesoins
import fr.vetbrain.vetnutri_mp.View.AnalNut.MultiNutrientAdjustmentView
import fr.vetbrain.vetnutri_mp.View.AnalNut.NutrientDetailDialog
import fr.vetbrain.vetnutri_mp.View.AnalNut.SectionAlimentsRation
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchComponent
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchConfig
import fr.vetbrain.vetnutri_mp.View.Components.FoodSearchLayout
import fr.vetbrain.vetnutri_mp.ViewModel.MultiRationViewModel
import kotlinx.coroutines.launch

/** Aliments et apports des rations d'une exploration, à corriger avant de les enregistrer ; sans animal. */
@Composable
internal fun RationsExplorationView(
    viewModel: MultiRationViewModel,
    scenarios: List<ScenarioExploration>,
    modifier: Modifier = Modifier
) {
    var selection by remember { mutableStateOf(scenarios.first().id) }
    val scenario = scenarios.firstOrNull { it.id == selection } ?: scenarios.first()
    val ration = scenario.ration
    var ajout by remember(selection) { mutableStateOf(false) }
    var ajoutEnCours by remember { mutableStateOf(false) }
    var ajustement by remember(selection) { mutableStateOf(false) }
    var detail by remember(selection, ration) { mutableStateOf<ValeurNutritionnelle?>(null) }
    var message by remember { mutableStateOf("") }
    var confirmerRetour by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val enregistrement by viewModel.enregistrementCorrections.collectAsState()
    val erreur by viewModel.erreur.collectAsState()
    val preferences by viewModel.preferences.collectAsState()
    val besoins = ContexteBesoins(
        reference = scenario.reference,
        poidsAnimal = scenario.poids,
        poidsMetabolique = scenario.poidsMetabolique,
        besoinStandard = scenario.besoinStandard,
        besoinCible = scenario.besoinTotal
    )

    // Un même clic peut enregistrer deux quantités (la saisie en cours, puis le bouton d'une autre ligne) :
    // la seconde part du résultat de la première, pas de la ration affichée
    val courants = remember(ration) { mutableStateOf<List<AlimentRation>>(ration.alimentMutableList) }
    fun modifierAliments(aliments: List<AlimentRation>) {
        courants.value = aliments
        viewModel.modifierRationExploration(scenario.id, aliments)
    }

    /** Ajoute 1 g de la version complète de l'aliment. */
    suspend fun ajouter(aliment: AlimentEv) {
        try {
            val complet = viewModel.alimentComplet(aliment.uuid)
            if (complet == null) {
                message = translate("explorationRations.alimentIndisponible")
                return
            }
            modifierAliments(
                courants.value + AlimentRation(
                    aliment = complet, quantite = 1.0, refRation = ration.uuid, refAlimUnif = complet.uuid
                )
            )
            ajout = false
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            message = translate("explorationRations.ajoutImpossible", e.messageLisible())
        }
    }

    Column(modifier.fillMaxSize()) {
        TopBarSimple(
            title = translate("explorationRations.titre"),
            onNavigateBack = { if (!enregistrement) confirmerRetour = true }
        ) {
            BoutonPrincipal(
                texte = translate(
                    if (enregistrement) "explorationRations.enregistrement" else "explorationRations.enregistrer"
                ),
                enabled = !enregistrement,
                onClick = viewModel::enregistrerCorrections
            )
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ResumeScenario(scenario, scenarios) { selection = it.id }
            erreur?.let { Text(it, color = MaterialTheme.colors.error) }
            if (message.isNotEmpty()) Text(message)
            key(selection) {
                SectionAlimentsRation(
                    ration = ration,
                    besoins = besoins,
                    equations = viewModel.equations,
                    onAddAliment = { ajout = true },
                    onMultiNutrientAdjustment = { ajustement = true },
                    onUpdateAliments = { _, aliments -> modifierAliments(aliments) },
                    onUpdateQuantite = { id, quantite ->
                        modifierAliments(
                            courants.value.map { if (it.uuid == id) it.copy(quantite = quantite) else it }
                        )
                    },
                    onRemoveAliment = { id -> modifierAliments(courants.value.filterNot { it.uuid == id }) },
                    showSnackbar = { message = it },
                    isCompact = true,
                    isReadOnly = enregistrement,
                    annoncerAjustement = true
                )
            }
            TexteDiscret(translate("explorationRations.analyseAide"))
            // La page défile déjà : le mode compact borne la hauteur de la liste de la carte
            AnalyseNutritionnelleCard(
                ration = ration,
                besoins = besoins,
                onNutrimentClick = { detail = it },
                modifier = Modifier.fillMaxWidth(),
                equations = viewModel.equations
            )
        }
    }
    if (confirmerRetour) AlertDialog(
        onDismissRequest = { confirmerRetour = false },
        title = { Text(translate("explorationRations.fermerTitre")) },
        text = { Text(translate("explorationRations.fermerTexte")) },
        confirmButton = {
            TextButton(onClick = viewModel::fermerRations) { Text(translate("general.close")) }
        },
        dismissButton = {
            TextButton(onClick = { confirmerRetour = false }) { Text(translate("explorationRations.continuer")) }
        }
    )
    if (ajustement) MultiNutrientAdjustmentView(
        ration = ration,
        besoins = besoins,
        equations = viewModel.equations,
        onConfirm = { resultat ->
            if (resultat.success) resultat.adjustedAliments?.let(::modifierAliments)
            message = resultat.message
            ajustement = false
        },
        onDismiss = { ajustement = false }
    )
    detail?.let { valeur ->
        val expression = preferences?.getPreferencesEspece(scenario.reference.espece)?.getTypeExpressionBesoinEnum()
        NutrientDetailDialog(
            valeur = valeur,
            ration = ration,
            besoins = besoins.copy(expression = expression ?: TypeExpressionBesoin.DEFAULT),
            equations = viewModel.equations,
            onDismiss = { detail = null }
        )
    }
    if (ajout) {
        val aliments by viewModel.aliments.collectAsState(initial = emptyList())
        ChoixAliment(aliments, scenario.reference.espece, ajoutEnCours, onFermer = { ajout = false }) { aliment ->
            if (!ajoutEnCours) scope.launch {
                ajoutEnCours = true
                try {
                    ajouter(aliment)
                } finally {
                    ajoutEnCours = false
                }
            }
        }
    }
}

/** Profil et besoins du scénario affiché ; plusieurs scénarios : un menu passe de l'un à l'autre. */
@Composable
private fun ResumeScenario(
    scenario: ScenarioExploration,
    scenarios: List<ScenarioExploration>,
    onChoisir: (ScenarioExploration) -> Unit
) {
    fun profil(s: ScenarioExploration) =
        "${s.reference.nom} — ${formaterQuantite(s.poids)} kg — K ${formaterQuantite(s.k)}"

    fun kcal(energie: Double?) = energie?.let(::formaterQuantite) ?: "—"

    Card(Modifier.fillMaxWidth(), elevation = 0.dp, border = BorderStroke(1.dp, VetNutriColors.Filet)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (scenarios.size > 1) DropdownField(
                label = translate("explorationRations.ration"),
                selectedValue = scenario,
                options = scenarios,
                onValueChange = onChoisir,
                valueToString = { "${it.id} — ${profil(it)}" },
                modifier = Modifier.fillMaxWidth()
            ) else Text(profil(scenario), style = MaterialTheme.typography.h6)
            Text(translate("explorationRations.besoins", kcal(scenario.besoinStandard), kcal(scenario.besoinTotal)))
            TexteDiscret(translate("explorationRations.enregistrerAide"))
        }
    }
}

/** Recherche d'un aliment, filtrée d'abord sur l'[espece] ; [enCours] : l'aliment choisi est en cours de lecture. */
@Composable
private fun ChoixAliment(
    aliments: List<AlimentEv>,
    espece: Espece,
    enCours: Boolean,
    onFermer: () -> Unit,
    onChoisir: (AlimentEv) -> Unit
) {
    var filtres by remember { mutableStateOf(FoodSearchFilters(selectedEspece = espece)) }
    Dialog(onDismissRequest = onFermer, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.85f).fillMaxHeight(0.85f)) {
            Column(Modifier.padding(16.dp)) {
                Text(translate("explorationRations.ajouterAliment"))
                FoodSearchComponent(
                    foods = aliments,
                    filters = filtres,
                    onFiltersChange = { filtres = it },
                    config = FoodSearchConfig(
                        layout = FoodSearchLayout.VERTICAL, isLoading = enCours, onFoodSelected = onChoisir
                    ),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
                TextButton(onClick = onFermer) { Text(translate("general.close")) }
            }
        }
    }
}
