package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Utils.lireDate
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import androidx.compose.material3.MaterialTheme as M3MaterialTheme
import androidx.compose.material3.Text as M3Text
import androidx.compose.material3.TextButton as M3TextButton

/** Champ de date, saisie au clavier ou choisie dans un calendrier ; une saisie illisible n'est pas transmise. */
@Composable
fun AppDatePicker(
    selectedDate: LocalDate?,
    onDateSelected: (LocalDate) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    errorMessage: String? = null
) {
    var calendrier by remember { mutableStateOf(false) }
    var texte by remember(selectedDate) { mutableStateOf(selectedDate?.enTexte().orEmpty()) }

    Column(modifier) {
        ChampTexte(
            value = texte,
            onValueChange = { saisie ->
                texte = saisie
                lireDate(saisie)?.let(onDateSelected)
            },
            label = { Text(label) },
            trailingIcon = {
                IconButton(onClick = { calendrier = true }) {
                    Icon(AppIcons.DateRange, contentDescription = translate(General.DATE_PICKER))
                }
            },
            isError = isError,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            colors = TextFieldDefaults.outlinedTextFieldColors(
                focusedBorderColor = VetNutriColors.Primary,
                unfocusedBorderColor = MaterialTheme.colors.onSurface.copy(alpha = 0.12f)
            )
        )
        if (isError) ErreurDeChamp(errorMessage)
    }

    if (calendrier) DialogueDate(initiale = selectedDate, onFermer = { calendrier = false }) { date ->
        texte = date.enTexte()
        onDateSelected(date)
    }
}

private val COULEURS_CALENDRIER = lightColorScheme(
    primary = VetNutriColors.Primary,
    onPrimary = VetNutriColors.OnPrimary,
    secondary = VetNutriColors.Secondary,
    onSecondary = VetNutriColors.OnSecondary,
    error = VetNutriColors.Error,
    onError = VetNutriColors.OnError,
    background = VetNutriColors.Background,
    onBackground = VetNutriColors.OnBackground,
    surface = VetNutriColors.Background,
    onSurface = VetNutriColors.OnBackground,
    surfaceVariant = VetNutriColors.Background
)

/**
 * Calendrier dans une fenêtre, ouvert sur [initiale]. Il compte ses jours en UTC : lus dans le fuseau de l'appareil,
 * ils reculeraient d'un jour à l'ouest de Greenwich.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialogueDate(
    initiale: LocalDate?,
    onFermer: () -> Unit,
    libelleValider: String = translate(General.VALIDATE),
    onDate: (LocalDate) -> Unit
) {
    val etat = rememberDatePickerState(initiale?.atStartOfDayIn(TimeZone.UTC)?.toEpochMilliseconds())
    M3MaterialTheme(COULEURS_CALENDRIER) {
        DatePickerDialog(
            onDismissRequest = onFermer,
            confirmButton = {
                M3TextButton(
                    onClick = {
                        etat.selectedDateMillis?.let { jour ->
                            onDate(Instant.fromEpochMilliseconds(jour).toLocalDateTime(TimeZone.UTC).date)
                        }
                        onFermer()
                    }
                ) { M3Text(libelleValider) }
            },
            dismissButton = { M3TextButton(onClick = onFermer) { M3Text(translate(General.CANCEL)) } }
        ) { DatePicker(state = etat) }
    }
}
