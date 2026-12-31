package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.Card
import androidx.compose.material.ContentAlpha
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Data.CatalogueRaces
import fr.vetbrain.vetnutri_mp.Data.SuggestionRace
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

private const val SUGGESTIONS_MAX = 8

/**
 * Champ race avec suggestions : races du catalogue de l'espèce ([CatalogueRaces], hors ligne)
 * dans la langue de l'interface, puis [racesConnues] (races déjà saisies). La recherche trouve une
 * race par n'importe lequel de ses noms (« German shepherd » propose « Berger allemand » en
 * français) ; la saisie reste libre.
 */
@Composable
fun ChampRace(
    value: String,
    onValueChange: (String) -> Unit,
    espece: Espece?,
    label: String,
    modifier: Modifier = Modifier,
    racesConnues: List<String> = emptyList()
) {
    val langue = LocalizationManager.currentLocale
    val races = remember(espece, langue, racesConnues) { CatalogueRaces.suggestions(espece, langue, racesConnues) }
    val proposees = remember(value, races) {
        if (value.isBlank()) emptyList() else CatalogueRaces.filtrer(value, races, SUGGESTIONS_MAX)
    }
    var actif by remember { mutableStateOf(false) }
    var ouvert by remember { mutableStateOf(false) }
    LaunchedEffect(proposees, value, actif) { ouvert = actif && proposees.isNotEmpty() }

    Column(modifier) {
        ChampTexte(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
                .onPreviewKeyEvent { touche ->
                    val fermer = ouvert && touche.key == Key.Escape && touche.type == KeyEventType.KeyDown
                    if (fermer) ouvert = false
                    fermer
                }
                .onFocusChanged { actif = it.isFocused },
            colors = TextFieldDefaults.outlinedTextFieldColors(
                focusedBorderColor = VetNutriColors.Primary,
                unfocusedBorderColor = MaterialTheme.colors.onSurface.copy(alpha = ContentAlpha.disabled)
            )
        )
        if (ouvert && proposees.isNotEmpty()) ListeDeRaces(proposees) { race ->
            onValueChange(race.libelle)
            ouvert = false
        }
    }
}

/** Races proposées sous le champ. */
@Composable
private fun ListeDeRaces(races: List<SuggestionRace>, onChoix: (SuggestionRace) -> Unit) {
    Card(Modifier.fillMaxWidth().padding(top = 4.dp), elevation = 4.dp) {
        LazyColumn(Modifier.heightIn(max = 200.dp)) {
            itemsIndexed(races) { i, race ->
                Text(
                    text = race.libelle,
                    style = MaterialTheme.typography.body1,
                    modifier = Modifier.fillMaxWidth()
                        .pointerInput(race) { detectTapGestures { onChoix(race) } }
                        .padding(horizontal = AppSizes.paddingMedium, vertical = AppSizes.paddingSmall)
                )
                if (i < races.lastIndex) Divider()
            }
        }
    }
}
