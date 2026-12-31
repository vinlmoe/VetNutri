package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.FloatingActionButton
import androidx.compose.material.Icon
import androidx.compose.material.Scaffold
import androidx.compose.material.SnackbarDuration
import androidx.compose.material.SnackbarHost
import androidx.compose.material.SnackbarHostState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.OngletsTexte
import fr.vetbrain.vetnutri_mp.Components.TopBar
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.LignesFiche
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.FoodEdit
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.FicheAliment
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.FoodEditViewModel
import kotlinx.coroutines.launch

private enum class OngletAliment(val titre: String) {
    GENERAL(FoodEdit.TAB_GENERAL),
    NUTRITION(FoodEdit.TAB_NUTRITION),
    BIBLIO("food_edit.tab_biblio")
}

/**
 * Fiche d'un aliment à créer ou à corriger. Sans [onNavigateToSettings], l'écran est ouvert par-dessus un autre et
 * n'a pas accès aux paramètres.
 */
@Composable
fun FoodEditView(
    viewModel: FoodEditViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToSettings: (() -> Unit)?,
    onFoodSaved: (AlimentEv) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val aliment by viewModel.alimentState.collectAsState()
    val publications by viewModel.selectedBiblioRefs.collectAsState()
    val publicationsDisponibles by viewModel.availableBiblioRefs.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val saisie = remember { SaisieAliment() }
    val personnalise = remember(viewModel) { SaisieNutrimentPersonnalise(viewModel, saisie.teneurs) }
    var onglet by remember { mutableStateOf(OngletAliment.GENERAL) }

    LaunchedEffect(aliment) { saisie.charger(aliment) }

    fun signaler(message: String) {
        scope.launch { snackbar.showSnackbar(message, translate(General.OK), SnackbarDuration.Short) }
    }

    fun signalerEchec(cause: Exception) {
        cause.rethrowIfCancellation()
        AppLog.e("FoodEditView", "Aliment non enregistré", cause)
        signaler(translate("commun.erreurEnregistrementDetail", cause.messageLisible()))
    }

    /** Aliment saisi ; null, avec un message, si la saisie est à corriger. */
    fun alimentSaisi(pourRevision: Boolean = false): AlimentEv? {
        val erreur = saisie.controler() ?: return saisie.alimentSaisi(aliment, pourRevision)
        if (erreur == FoodEdit.ERROR_NUTRIENTS_INVALID) onglet = OngletAliment.NUTRITION
        signaler(translate(erreur))
        return null
    }

    fun enregistrer() {
        scope.launch {
            try {
                val saisi = alimentSaisi() ?: return@launch
                viewModel.saveAliment(saisi)
                onFoodSaved(saisi)
                onNavigateBack()
            } catch (e: Exception) {
                signalerEchec(e)
            }
        }
    }

    /**
     * Demande de révision d'un aliment partagé : lignes de la fiche ouverte et de la fiche saisie, converties de la
     * même façon pour que seules les corrections ressortent.
     */
    fun revisionSaisie(): Pair<LignesFiche, LignesFiche>? = try {
        alimentSaisi(pourRevision = true)?.let {
            FicheAliment.lignes(aliment) to FicheAliment.lignes(it.copy(biblioRefs = publications))
        }
    } catch (e: Exception) {
        signalerEchec(e)
        null
    }

    // Compte associé : fiche de la base partagée ou d'un groupe en lecture seule
    val ficheSync = rememberFicheSync("FOOD", aliment.uuid)
    val lectureSeule = ficheEnLectureSeule(ficheSync)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopBar(
                title = translate(if (aliment.nom.isNullOrBlank()) FoodEdit.TITLE_ADD else FoodEdit.TITLE_EDIT),
                onBackClick = onNavigateBack,
                onSettingsClick = onNavigateToSettings
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (!lectureSeule) FloatingActionButton(
                onClick = ::enregistrer,
                backgroundColor = VetNutriColors.Primary,
                contentColor = VetNutriColors.OnPrimary
            ) { Icon(Icons.Default.Check, contentDescription = translate(General.SAVE)) }
        }
    ) { marges ->
        Column(Modifier.padding(marges).fillMaxSize()) {
            BandeauFicheSynchronisee(ficheSync, revisionSaisie = ::revisionSaisie)
            OngletsTexte(
                titres = OngletAliment.entries.map { translate(it.titre) },
                choisi = onglet.ordinal,
                onChoix = { onglet = OngletAliment.entries[it] }
            )
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)) {
                when (onglet) {
                    OngletAliment.GENERAL -> OngletGeneral(saisie)
                    OngletAliment.NUTRITION -> OngletNutrition(saisie, viewModel.getAllNutrients(), personnalise)
                    OngletAliment.BIBLIO -> OngletBiblio(
                        choisies = publications,
                        disponibles = publicationsDisponibles,
                        onAjouter = viewModel::addBiblioRef,
                        onRetirer = viewModel::removeBiblioRef
                    )
                }
            }
        }
    }
}
