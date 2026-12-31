package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.FloatingActionButton
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Scaffold
import androidx.compose.material.Text
import androidx.compose.material.rememberScaffoldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

// Briques communes aux listes de fiches : équations, références bibliographiques, référentiels, conseils.

/** Écran d'une liste, son [bouton] flottant et le [message] du dernier geste, montré quelques secondes. */
@Composable
internal fun EcranCatalogue(
    bouton: @Composable () -> Unit,
    message: String? = null,
    onMessageLu: () -> Unit = {},
    contenu: @Composable ColumnScope.() -> Unit
) {
    val etat = rememberScaffoldState()
    LaunchedEffect(message) {
        message?.let {
            etat.snackbarHostState.showSnackbar(it)
            onMessageLu()
        }
    }
    Scaffold(scaffoldState = etat, floatingActionButton = bouton) { marges ->
        Column(Modifier.fillMaxSize().padding(marges).padding(AppSizes.paddingMedium), content = contenu)
    }
}

/** Bouton « + » d'une liste. */
@Composable
internal fun BoutonNouvelleFiche(description: String, onClick: () -> Unit) =
    FloatingActionButton(onClick = onClick, backgroundColor = VetNutriColors.Primary) {
        Icon(AppIcons.Add, contentDescription = description, tint = VetNutriColors.OnPrimary)
    }

/** [titre] (le nombre de fiches), puis la [carte] de chaque fiche ; à défaut, l'attente ou la phrase [vide]. */
@Composable
internal fun <T> CartesCatalogue(
    fiches: List<T>,
    cle: (T) -> String,
    titre: String,
    vide: String,
    enChargement: Boolean = false,
    carte: @Composable (T) -> Unit
) {
    if (enChargement || fiches.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (enChargement) CircularProgressIndicator(color = VetNutriColors.Primary)
            else Text(vide, style = MaterialTheme.typography.h6)
        }
        return
    }
    Text(titre, style = MaterialTheme.typography.h6)
    Spacer(Modifier.height(AppSizes.paddingSmall))
    LazyColumn(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSizes.cardSpacing)) {
        items(fiches, key = cle) { carte(it) }
    }
}

/** Boutons d'une fiche dans sa carte, sans [onDupliquer] si null ; les textes sont ceux des lecteurs d'écran. */
@Composable
internal fun ActionsFiche(
    onModifier: () -> Unit,
    onDupliquer: (() -> Unit)?,
    onSupprimer: () -> Unit,
    texteModifier: String = translate("general.edit"),
    texteDupliquer: String = translate("ration.duplicateAction"),
    texteSupprimer: String = translate("general.delete")
) = Row {
    IconButton(onClick = onModifier) {
        Icon(AppIcons.Edit, contentDescription = texteModifier, tint = VetNutriColors.Primary)
    }
    if (onDupliquer != null) IconButton(onClick = onDupliquer) {
        Icon(AppIcons.ContentCopy, contentDescription = texteDupliquer, tint = VetNutriColors.Primary)
    }
    IconButton(onClick = onSupprimer) {
        Icon(AppIcons.Delete, contentDescription = texteSupprimer, tint = VetNutriColors.Error)
    }
}

/**
 * Confirmation avant de supprimer [fiche] de [table] ; rien ne s'affiche tant qu'elle est null. Une fiche de la base
 * partagée ou d'un groupe (compte associé) n'est pas supprimée, et l'utilisateur voit pourquoi.
 */
@Composable
internal fun <T : Any> SuppressionFiche(
    table: String,
    fiche: T?,
    cle: (T) -> String,
    message: (T) -> String,
    onFermer: () -> Unit,
    onSupprimer: (T) -> Unit
) {
    // Hors du dialogue : la vérification se poursuit après sa fermeture
    val supprimerSiAutorise = rememberGardeSuppressionCatalogue()
    if (fiche == null) return
    ConfirmDialog(
        title = translate("settings.clearConfirmation.title"),
        message = message(fiche),
        confirmText = translate("general.delete"),
        isDestructive = true,
        onConfirm = {
            supprimerSiAutorise(table, cle(fiche)) { onSupprimer(fiche) }
            onFermer()
        },
        onDismiss = onFermer
    )
}
