package fr.vetbrain.vetnutri_mp.View.SettingsComponents

import androidx.compose.runtime.Composable
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Settings
import fr.vetbrain.vetnutri_mp.Localization.translate

/**
 * Confirmation de la suppression de tous les éléments [entityName] ; [avertissement] complète le message (suppression
 * propagée à un espace synchronisé…).
 */
@Composable
fun DatabaseClearConfirmationDialog(
    entityName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    avertissement: String? = null
) = ConfirmDialog(
    title = translate(Settings.CLEAR_CONFIRMATION_TITLE),
    message = listOfNotNull(translate(Settings.CLEAR_CONFIRMATION_MESSAGE, entityName), avertissement)
        .joinToString("\n\n"),
    confirmText = translate(Settings.CLEAR_CONFIRMATION_CONFIRM),
    isDestructive = true,
    onConfirm = onConfirm,
    onDismiss = onDismiss
)
