package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enNombre

/**
 * Teneurs d'une catégorie de nutriments à saisir, sur deux colonnes dès 600 dp. Chaque frappe met à jour
 * [valeursNutriments] et [erreursNutriments] (texte illisible ou valeur négative).
 */
@Composable
fun NutrientSection(
    titre: String,
    nutriments: List<Nutrient>,
    valeursNutriments: SnapshotStateMap<Nutrient, String>,
    erreursNutriments: SnapshotStateMap<Nutrient, Boolean>,
    couleurArrierePlan: Color,
    modifier: Modifier = Modifier
) = BoxWithConstraints(modifier) {
    val colonnes = if (maxWidth >= 600.dp) 2 else 1
    Card(modifier.fillMaxWidth(), backgroundColor = couleurArrierePlan, elevation = 4.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(titre, style = MaterialTheme.typography.h6, color = MaterialTheme.colors.onSurface)
            Divider(color = MaterialTheme.colors.onSurface.copy(alpha = 0.2f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                val parColonne = (nutriments.size + colonnes - 1) / colonnes
                repeat(colonnes) { colonne ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        nutriments.drop(colonne * parColonne).take(parColonne).forEach { nutriment ->
                            LigneNutriment(
                                nutriment,
                                valeur = valeursNutriments[nutriment].orEmpty(),
                                aErreur = erreursNutriments[nutriment] == true
                            ) { saisie ->
                                valeursNutriments[nutriment] = saisie
                                if (saisie.isBlank()) erreursNutriments.remove(nutriment)
                                else erreursNutriments[nutriment] =
                                    saisie.enNombre().let { it == null || it < 0 }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Nom du nutriment, champ de sa teneur et son unité. */
@Composable
private fun LigneNutriment(nutriment: Nutrient, valeur: String, aErreur: Boolean, onSaisie: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(nomTraduitNutriment(nutriment), modifier = Modifier.weight(1f))
        ChampTexte(
            value = valeur,
            onValueChange = onSaisie,
            singleLine = true,
            isError = aErreur,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            trailingIcon = { Text(uniteLisible(nutriment.unite), style = MaterialTheme.typography.caption) },
            modifier = Modifier.width(120.dp),
            colors = TextFieldDefaults.outlinedTextFieldColors(
                backgroundColor = Color.White.copy(alpha = 0.8f),
                focusedBorderColor = VetNutriColors.Primary,
                unfocusedBorderColor = Color.Gray,
                errorBorderColor = Color.Red
            )
        )
    }
}
