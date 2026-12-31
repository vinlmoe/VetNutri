package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Data.PreferencesApplication
import fr.vetbrain.vetnutri_mp.Data.PreferencesEspece
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.LocalModeEnLigne
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Preferences
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.NutrientUtils
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.Utils.signalerEchecEnregistrement
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import kotlinx.coroutines.launch

/** Pour l'espèce [species] : expression des besoins et nutriments affichés. Chaque choix s'enregistre aussitôt. */
@Composable
fun SpeciesPreferencesView(species: Espece, settingsViewModel: SettingsViewModel, modifier: Modifier = Modifier) {
    var preferences by remember { mutableStateOf<PreferencesApplication?>(null) }
    var enregistrement by remember { mutableStateOf(false) }
    val portee = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        preferences = lireOuNull("SpeciesPreferencesView", "Préférences illisibles") {
            settingsViewModel.getLoadedPreferences()
        } ?: PreferencesApplication()
    }

    val chargees = preferences
    if (chargees == null) {
        Column(modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = VetNutriColors.Primary)
            Spacer(Modifier.height(16.dp))
            Text("${translate(Preferences.TITLE)}...")
        }
        return
    }

    val choix = chargees.getPreferencesEspece(species)
    val enregistrer: (PreferencesEspece) -> Unit = { nouveau ->
        portee.launch {
            enregistrement = true
            try {
                val completes = chargees.updatePreferencesEspece(nouveau)
                settingsViewModel.savePreferences(completes)
                preferences = completes
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                signalerEchecEnregistrement(e)
            } finally {
                enregistrement = false
            }
        }
    }

    LazyColumn(modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { CarteTitre(species) }
        item {
            CarteExpression(choix.getTypeExpressionBesoinEnum(), enregistrement) {
                enregistrer(choix.copy(typeExpressionBesoinId = it.id))
            }
        }
        items(NutrientUtils.getRelevantCategories()) { CarteCategorie(it, choix, enregistrement, enregistrer) }
        item { CarteEnregistrement() }
    }
}

@Composable
private fun CarteTitre(species: Espece) {
    Card(Modifier.fillMaxWidth(), backgroundColor = VetNutriColors.Primary.copy(alpha = 0.1f), elevation = 2.dp) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "${translate("preferences.species_title")} ${species.translateEnum()}",
                style = MaterialTheme.typography.h5, fontWeight = FontWeight.Bold, color = VetNutriColors.Primary
            )
            Spacer(Modifier.height(8.dp))
            Text(translate(Preferences.CUSTOMIZE_DESC), style = MaterialTheme.typography.body2, color = Color.Gray)
        }
    }
}

@Composable
private fun IconeTitre(icone: ImageVector, description: String) {
    Icon(icone, contentDescription = description, tint = VetNutriColors.Primary)
    Spacer(Modifier.width(8.dp))
}

/** Unité dans laquelle les besoins de l'espèce sont exprimés. */
@Composable
private fun CarteExpression(
    choisie: TypeExpressionBesoin,
    enregistrement: Boolean,
    onChoix: (TypeExpressionBesoin) -> Unit
) {
    Card(Modifier.fillMaxWidth(), backgroundColor = Color.White, elevation = 2.dp) {
        Column(Modifier.padding(16.dp)) {
            val titre = translate(Preferences.ENERGY_EXPRESSION_SECTION)
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconeTitre(Icons.Default.Info, titre)
                Text(titre, style = MaterialTheme.typography.h6, fontWeight = FontWeight.Bold)
            }
            Text(
                translate(Preferences.CURRENT_SELECTION, choisie.translateEnum()),
                style = MaterialTheme.typography.subtitle1,
                color = VetNutriColors.Primary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = 16.dp, bottom = 12.dp)
            )
            TypeExpressionBesoin.entries.forEach { type ->
                LigneRadio(
                    choisi = type == choisie,
                    onChoisir = { if (type != choisie) onChoix(type) },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !enregistrement
                ) {
                    Text(
                        type.translateEnum(),
                        style = MaterialTheme.typography.body1,
                        fontWeight = if (type == choisie) FontWeight.Bold else FontWeight.Normal,
                        color = encre(enregistrement),
                        modifier = Modifier.weight(1f)
                    )
                    if (enregistrement && type == choisie) CircularProgressIndicator(
                        Modifier.size(20.dp), color = VetNutriColors.Primary, strokeWidth = 2.dp
                    )
                }
            }
        }
    }
}

/** Nutriments de [categorie] à afficher, dans une carte qui se déplie. */
@Composable
private fun CarteCategorie(
    categorie: MainNutrientEnum,
    choix: PreferencesEspece,
    enregistrement: Boolean,
    enregistrer: (PreferencesEspece) -> Unit
) {
    var depliee by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), backgroundColor = Color.White, elevation = 2.dp) {
        Column(Modifier.padding(16.dp)) {
            val nom = NutrientUtils.getCategoryDisplayName(categorie)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconeTitre(Icons.Default.CheckCircle, nom)
                Column(Modifier.weight(1f)) {
                    Text(nom, style = MaterialTheme.typography.h6, fontWeight = FontWeight.Bold)
                    Text(
                        NutrientUtils.getCategoryDescription(categorie),
                        style = MaterialTheme.typography.body2, color = Color.Gray
                    )
                }
                IconButton(onClick = { depliee = !depliee }) {
                    Icon(
                        if (depliee) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = translate(if (depliee) General.REDUCE else General.EXPAND)
                    )
                }
            }
            if (depliee) {
                val nutriments = remember(categorie) { NutrientUtils.getNutrientsForCategory(categorie) }
                Divider(Modifier.padding(vertical = 12.dp))
                nutriments.forEach { nutriment ->
                    val affiche = choix.isNutrientSelected(categorie.name, nutriment.coef)
                    LigneNutriment(nutriment, affiche, enregistrement) {
                        enregistrer(
                            if (affiche) choix.removeNutrient(categorie, nutriment.coef)
                            else choix.addNutrient(categorie, nutriment.coef)
                        )
                    }
                }
                val affiches = nutriments.count { choix.isNutrientSelected(categorie.name, it.coef) }
                Text(
                    translate(Preferences.NUTRIENTS_SELECTED_FORMAT, "$affiches", "${nutriments.size}"),
                    style = MaterialTheme.typography.caption,
                    color = VetNutriColors.Primary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun LigneNutriment(nutriment: Nutrient, affiche: Boolean, enregistrement: Boolean, onBasculer: () -> Unit) =
    LigneACocher(affiche, { onBasculer() }, Modifier.fillMaxWidth(), enabled = !enregistrement) {
        Column(Modifier.weight(1f)) {
            Text(
                nomTraduitNutriment(nutriment),
                style = MaterialTheme.typography.body1, color = encre(enregistrement)
            )
            Text(
                translate(Preferences.UNIT_LABEL, uniteLisible(nutriment.unite)),
                style = MaterialTheme.typography.caption, color = Color.Gray
            )
        }
    }

private fun encre(enregistrement: Boolean) = if (enregistrement) Color.Gray else Color.Black

/** Dit où les préférences sont gardées : sur cet appareil, ou avec le compte sur le site. */
@Composable
private fun CarteEnregistrement() {
    Card(Modifier.fillMaxWidth(), backgroundColor = VetNutriColors.Primary.copy(alpha = 0.1f), elevation = 1.dp) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconeTitre(Icons.Default.CheckCircle, translate(Preferences.PERSISTENCE_ACTIVE))
                Text(
                    translate(Preferences.AUTO_SAVE),
                    style = MaterialTheme.typography.subtitle2,
                    fontWeight = FontWeight.Bold,
                    color = VetNutriColors.Primary
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                translate(if (LocalModeEnLigne.current) "preferences.enLigne" else Preferences.AUTO_SAVE_DESC),
                style = MaterialTheme.typography.body2, color = Color.Gray
            )
        }
    }
}
