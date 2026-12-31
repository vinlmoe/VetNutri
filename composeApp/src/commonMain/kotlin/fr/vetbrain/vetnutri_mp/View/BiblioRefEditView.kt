package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Scaffold
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BoutonOuvrirReference
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.LocalModeEnLigne
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.BiblioRefViewModel

/** Édite la référence bibliographique [biblioRefId], ou en crée une s'il est null. */
@Composable
fun BiblioRefEditView(viewModel: BiblioRefViewModel, biblioRefId: String?, onNavigateBack: () -> Unit) {
    val biblioRef by viewModel.currentBiblioRef.collectAsState()
    val message by viewModel.operationMessage.collectAsState()
    val enCours by viewModel.actionInProgress.collectAsState()

    LaunchedEffect(biblioRefId) {
        viewModel.initForEdit()
        if (!biblioRefId.isNullOrBlank()) viewModel.loadBiblioRefById(biblioRefId)
    }

    val existante = !biblioRef.estVide()
    // Compte associé : référence de la base partagée ou d'un groupe en lecture seule
    val ficheSync = rememberFicheSync("BIBLIO_REFS", biblioRef.uuid.takeIf { existante })
    val lectureSeule = ficheEnLectureSeule(ficheSync)

    Scaffold(
        topBar = {
            TopBarSimple(
                title = translate(if (existante) "biblioRef.edit.titleEdit" else "biblioRef.edit.titleCreate"),
                onNavigateBack = onNavigateBack
            )
        }
    ) { marges ->
        Box(Modifier.fillMaxSize().padding(marges)) {
            Column(Modifier.fillMaxSize().padding(AppSizes.paddingMedium).verticalScroll(rememberScrollState())) {
                BandeauFicheSynchronisee(ficheSync)
                Card(Modifier.fillMaxWidth(), elevation = AppSizes.cardElevationNormal) {
                    Column(
                        modifier = Modifier.padding(AppSizes.paddingMedium),
                        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingLarge)
                    ) {
                        Text(translate("biblioRef.edit.sectionInfoTitle"), style = MaterialTheme.typography.h6)
                        // Le site n'appelle que son propre serveur : CrossRef y est hors d'atteinte
                        if (!LocalModeEnLigne.current) ImportDoi(viewModel)
                        ChampsBiblioRef(viewModel)
                    }
                }
                Spacer(Modifier.height(AppSizes.paddingLarge))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium, Alignment.End)
                ) {
                    OutlinedButton(onClick = viewModel::initForEdit) { Text(translate("general.reset")) }
                    BoutonPrincipal(
                        translate(if (existante) "commun.mettreAJour" else "general.add"),
                        enabled = viewModel.isValid.value && !enCours && !lectureSeule
                    ) {
                        // Le message de réussite s'affiche dans la liste
                        viewModel.saveBiblioRef(onSaved = onNavigateBack)
                    }
                }
            }
            if (enCours) CircularProgressIndicator(
                Modifier.size(50.dp).align(Alignment.Center), color = VetNutriColors.Primary
            )
            message?.let {
                AlertDialog(
                    onDismissRequest = viewModel::clearOperationMessage,
                    title = { Text(translate("biblioRef.edit.infoDialogTitle")) },
                    text = { Text(it) },
                    confirmButton = {
                        BoutonPrincipal(translate("general.ok"), onClick = viewModel::clearOperationMessage)
                    }
                )
            }
        }
    }
}

/** Champs de la référence ouverte, et son lien. */
@Composable
private fun ChampsBiblioRef(viewModel: BiblioRefViewModel) {
    ChampTexte(
        value = viewModel.firstAuthor.value,
        onValueChange = viewModel::updateFirstAuthor,
        label = { Text(translate("biblioRef.edit.firstAuthorLabel")) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true
    )
    ChampTexte(
        value = viewModel.year.value,
        onValueChange = viewModel::updateYear,
        label = { Text(translate("biblioRef.edit.yearLabel")) },
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true
    )
    ChampTexte(
        value = viewModel.completeRef.value,
        onValueChange = viewModel::updateCompleteRef,
        label = { Text(translate("biblioRef.edit.completeRefLabel")) },
        modifier = Modifier.fillMaxWidth().height(AppSizes.inputMultilineHeight),
        maxLines = 5
    )
    // Dit aussi, pendant la saisie, si le DOI ou l'adresse est reconnu
    BoutonOuvrirReference(viewModel.completeRef.value, viewModel.bibtex.value)
    ChampTexte(
        value = viewModel.comments.value,
        onValueChange = viewModel::updateComments,
        label = { Text(translate("biblioRef.edit.commentsLabel")) },
        modifier = Modifier.fillMaxWidth().height(AppSizes.inputMultilineHeight),
        maxLines = 5
    )
}

/** Remplit la référence d'après son DOI, demandé à CrossRef. */
@Composable
private fun ImportDoi(viewModel: BiblioRefViewModel) {
    val enCours by viewModel.doiLoading.collectAsState()
    val erreur by viewModel.doiError.collectAsState()
    var doi by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        Text(translate("biblioRef.edit.importDoiTitle"), style = MaterialTheme.typography.subtitle2)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            ChampTexte(
                value = doi,
                onValueChange = {
                    doi = it
                    viewModel.clearDoiError()
                },
                placeholder = { Text(translate("auto.view.bibliorefeditview.10_xxxx_xxxx"), fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            BoutonPrincipal(onClick = { viewModel.importFromDoi(doi) }, enabled = doi.isNotBlank() && !enCours) {
                if (enCours) CircularProgressIndicator(
                    Modifier.size(AppSizes.iconSizeXSmall), color = VetNutriColors.OnPrimary, strokeWidth = 2.dp
                ) else {
                    Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(AppSizes.iconSizeXSmall))
                    Spacer(Modifier.width(4.dp))
                    Text(translate("biblioRef.edit.fillFromDoi"))
                }
            }
        }
        if (erreur.isNotBlank()) Text(
            erreur, color = MaterialTheme.colors.error, style = MaterialTheme.typography.caption
        )
        Divider()
    }
}
