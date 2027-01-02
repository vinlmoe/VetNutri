package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Scaffold
import androidx.compose.material.Slider
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BandeauAttention
import fr.vetbrain.vetnutri_mp.Components.BandeauEspeceInconnue
import fr.vetbrain.vetnutri_mp.Components.BoutonListe
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.OngletsTexte
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.texteSeuilsNonReconnus
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.StadePhysio
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.NewReference
import fr.vetbrain.vetnutri_mp.Localization.nomAvecStatut
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.ViewModel.NewReferenceEvViewModel

/** Onglets de l'éditeur, dans l'ordre affiché. */
private val ONGLETS_REFERENTIEL = listOf(
    NewReference.TAB_INFO, NewReference.TAB_NUTRIENTS, NewReference.TAB_EQUATIONS, NewReference.TAB_COMPLEMENTARY,
    NewReference.TAB_COEFFICIENTS
)

/** Édite le référentiel [referenceId], ou en crée un s'il est null. Quitter l'écran l'enregistre. */
@Composable
fun NewReferenceEvEditView(viewModel: NewReferenceEvViewModel, referenceId: String?, onNavigateBack: () -> Unit) {
    val reference by viewModel.currentReference.collectAsState()
    val existant by viewModel.isEditMode.collectAsState()
    val erreur by viewModel.errorMessage.collectAsState()
    val enregistre by viewModel.operationSuccess.collectAsState()
    var onglet by remember { mutableStateOf(0) }
    var confirmerAbandon by remember { mutableStateOf(false) }

    LaunchedEffect(referenceId) {
        if (referenceId.isNullOrEmpty()) viewModel.initForNew() else viewModel.initForEdit(referenceId)
    }
    LaunchedEffect(enregistre) {
        if (enregistre) {
            onNavigateBack()
            viewModel.resetOperationSuccess()
        }
    }

    // Compte associé : référentiel de la base partagée ou d'un groupe en lecture seule ; le ViewModel refuse alors
    // lui aussi toute écriture
    val ficheSync = rememberFicheSync("REFERENCE_EV", referenceId)
    val lectureSeule = ficheEnLectureSeule(ficheSync)
    LaunchedEffect(lectureSeule) { viewModel.setLectureSeule(lectureSeule) }

    if (confirmerAbandon) ConfirmDialog(
        title = translate("consultation.edit.abandon"),
        message = translate("new_reference.abandonSansNom"),
        confirmText = translate("consultation.edit.abandon"),
        isDestructive = true,
        onConfirm = {
            confirmerAbandon = false
            onNavigateBack()
        },
        onDismiss = { confirmerAbandon = false }
    )

    Scaffold(
        topBar = {
            TopBarSimple(
                title = translate(if (existant) NewReference.TITLE_EDIT else NewReference.TITLE_NEW),
                onNavigateBack = {
                    // L'écran reste si l'enregistrement échoue
                    when {
                        lectureSeule || !viewModel.hasUnsavedChanges() -> onNavigateBack()
                        reference.nom.isBlank() -> confirmerAbandon = true
                        else -> viewModel.saveReferenceSilently(onSaved = onNavigateBack)
                    }
                }
            )
        }
    ) { marges ->
        Column(Modifier.fillMaxSize().padding(marges)) {
            val margesBandeau = Modifier.padding(horizontal = AppSizes.paddingMedium, vertical = 4.dp)
            BandeauFicheSynchronisee(ficheSync)
            OngletsTexte(ONGLETS_REFERENTIEL.map { translate(it) }, onglet, { onglet = it })
            if (reference.espece == Espece.INCONNUE) BandeauEspeceInconnue(reference.especeCode, margesBandeau)
            reference.texteSeuilsNonReconnus()?.let { BandeauAttention(it, margesBandeau) }
            erreur?.let {
                Text(
                    it, color = MaterialTheme.colors.error, style = MaterialTheme.typography.caption,
                    modifier = Modifier.padding(horizontal = AppSizes.paddingMedium, vertical = AppSizes.paddingSmall)
                )
            }
            Box(Modifier.fillMaxSize().padding(AppSizes.paddingMedium)) {
                when (onglet) {
                    0 -> ReferenceEvInfoTab(viewModel, reference, lectureSeule)
                    1 -> ReferenceEvNutrientsTab(viewModel, reference, lectureSeule)
                    2 -> ReferenceEvEquationsTab(viewModel, reference, lectureSeule)
                    3 -> ReferenceEvComplementaryTab(viewModel, reference, lectureSeule)
                    4 -> ReferenceEvCoefficientsTab(viewModel, reference, lectureSeule)
                }
            }
        }
    }
}

/** Nom, description, espèce, stade, besoin complémentaire et cohérence, puis « Enregistrer ». */
@Composable
private fun ReferenceEvInfoTab(viewModel: NewReferenceEvViewModel, reference: ReferenceEv, lectureSeule: Boolean) {
    val sousChamp = Modifier.fillMaxWidth().padding(bottom = AppSizes.paddingSmall)
    // Défilable : sur une fenêtre basse ou un téléphone, le bouton d'enregistrement sortait de l'écran
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSizes.paddingMedium)) {
        ChampTexte(
            value = reference.nom,
            onValueChange = { viewModel.updateReference { nom = it } },
            label = { Text(translate(NewReference.FIELD_NAME)) },
            modifier = sousChamp,
            singleLine = true
        )
        ChampTexte(
            value = reference.description,
            onValueChange = { viewModel.updateReference { description = it } },
            label = { Text(translate(NewReference.FIELD_DESCRIPTION)) },
            modifier = sousChamp,
            minLines = 3
        )
        SousTitre(translate("animal.species"))
        BoutonListe(
            libelle = reference.espece.nomAvecStatut(),
            options = Espece.parStatut,
            texte = { it.nomAvecStatut() },
            onChoix = { viewModel.updateReference { espece = it } },
            modifier = Modifier.fillMaxWidth(),
            modifierMenu = Modifier.fillMaxWidth(0.9f)
        )
        SousTitre(translate(NewReference.FIELD_PHYSIO_STAGE))
        BoutonListe(
            libelle = reference.stadePhysio.translateEnum(),
            options = StadePhysio.entries,
            texte = { it.translateEnum() },
            onChoix = { viewModel.updateReference { stadePhysio = it } },
            modifier = Modifier.fillMaxWidth(),
            modifierMenu = Modifier.fillMaxWidth(0.9f)
        )
        LigneACocher(
            coche = reference.maladie,
            onCoche = { viewModel.updateReference { maladie = it } },
            modifier = Modifier.fillMaxWidth().padding(top = AppSizes.paddingSmall, bottom = 4.dp)
        ) { Text(translate(NewReference.FIELD_IS_COMPLEMENTARY)) }
        if (reference.maladie) ChampTexte(
            value = reference.nomMaladie,
            onValueChange = { viewModel.updateReference { nomMaladie = it } },
            label = { Text(translate(NewReference.FIELD_COMPLEMENTARY_NEED)) },
            modifier = sousChamp,
            singleLine = true
        )
        ChampTexte(
            value = reference.nomEnergie,
            onValueChange = { viewModel.updateReference { nomEnergie = it } },
            label = { Text(translate(NewReference.FIELD_ENERGY_NAME)) },
            modifier = sousChamp,
            singleLine = true
        )
        SousTitre(translate(NewReference.FIELD_CONSISTENCY, reference.consistent.toString()))
        Slider(
            value = reference.consistent.toFloat(),
            onValueChange = { viewModel.updateReference { consistent = it.toInt() } },
            valueRange = 1f..10f,
            steps = 9,
            modifier = Modifier.fillMaxWidth()
        )
        BoutonPrincipal(
            translate(General.SAVE),
            modifier = Modifier.fillMaxWidth().padding(top = AppSizes.paddingMedium),
            enabled = !lectureSeule,
            onClick = viewModel::saveReference
        )
    }
}

@Composable
private fun SousTitre(texte: String) = Text(
    texte,
    style = MaterialTheme.typography.subtitle1,
    modifier = Modifier.padding(top = AppSizes.paddingSmall, bottom = 4.dp)
)

/** Onglets d'un second niveau, dans une carte. */
@Composable
internal fun CarteOnglets(titres: List<String>, choisi: Int, onChoix: (Int) -> Unit) {
    Card(Modifier.fillMaxWidth(), elevation = AppSizes.cardElevationNormal) {
        OngletsTexte(titres, choisi, onChoix, Modifier.padding(AppSizes.paddingMedium).padding(top = 8.dp))
    }
}

/** Pourquoi un onglet se réduit pour un besoin complémentaire (maladie), qui s'ajoute à un autre référentiel. */
@Composable
internal fun CarteBesoinComplementaire(explication: String, styleTitre: TextStyle) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = AppSizes.cardElevationSmall,
        backgroundColor = MaterialTheme.colors.secondary.copy(alpha = 0.1f)
    ) {
        Column(Modifier.padding(AppSizes.paddingMedium)) {
            Text(
                translate(NewReference.MALADIE_WARNING_TITLE),
                style = styleTitre, fontWeight = FontWeight.Bold, color = MaterialTheme.colors.secondary,
                modifier = Modifier.padding(bottom = AppSizes.paddingSmall)
            )
            Text(
                explication,
                style = MaterialTheme.typography.body2,
                color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
            )
        }
    }
}
