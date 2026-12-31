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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampChoix
import fr.vetbrain.vetnutri_mp.Components.ChampListe
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.MenuListe
import fr.vetbrain.vetnutri_mp.Components.NutrientSection
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.MainNutrientEnum
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.FoodEdit
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible

/** Catégorie de nutriments à saisir : clé du titre et fond de sa carte. */
private class SectionTeneurs(val categorie: MainNutrientEnum, val titre: String, couleur: Long) {
    val fond = Color(couleur)
}

private val SECTIONS_TENEURS = listOf(
    SectionTeneurs(MainNutrientEnum.BASE, FoodEdit.SECTION_MAIN_NUTRIENTS, 0xFFE8F5E9),
    SectionTeneurs(MainNutrientEnum.LIPID, FoodEdit.SECTION_LIPIDS, 0xFFFFF8E1),
    SectionTeneurs(MainNutrientEnum.MACRO, FoodEdit.SECTION_MACRONUTRIENTS, 0xFFE0F2F1),
    SectionTeneurs(MainNutrientEnum.MIN, FoodEdit.SECTION_MINERALS, 0xFFF3E5F5),
    SectionTeneurs(MainNutrientEnum.VITAM, FoodEdit.SECTION_VITAMINS, 0xFFFFEBEE),
    SectionTeneurs(MainNutrientEnum.AMA, FoodEdit.SECTION_AMINO_ACIDS, 0xFFE1F5FE),
    SectionTeneurs(MainNutrientEnum.OTHER, FoodEdit.SECTION_OTHER_NUTRIENTS, 0xFFF1F8E9)
)

private val UNITES_PERSONNALISEES = UnitEnum.entries.map { it.displayName }.filter { it.isNotBlank() }.distinct()

/** Teneurs par catégorie, nutriments de l'utilisateur et énergie mesurée par espèce. */
@Composable
internal fun OngletNutrition(
    saisie: SaisieAliment,
    nutriments: List<Nutrient>,
    personnalise: SaisieNutrimentPersonnalise
) {
    val parCategorie by remember(nutriments) { derivedStateOf { nutriments.groupBy { it.getMNE() } } }
    val existants by remember(nutriments) { derivedStateOf { nutriments.filterIsInstance<CustomNutrient>() } }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SECTIONS_TENEURS.forEach { section ->
            parCategorie[section.categorie]?.let {
                NutrientSection(
                    titre = translate(section.titre),
                    nutriments = it,
                    valeursNutriments = saisie.teneurs,
                    erreursNutriments = saisie.teneursFausses,
                    couleurArrierePlan = section.fond
                )
            }
        }
        CarteFiche("food_edit.custom_nutrients.title") { NutrimentPersonnalise(personnalise, existants) }
        if (saisie.especes.isNotEmpty()) EnergieParEspece(saisie)
    }
}

@Composable
private fun NutrimentPersonnalise(saisie: SaisieNutrimentPersonnalise, existants: List<CustomNutrient>) {
    val pleineLargeur = Modifier.fillMaxWidth()
    ChampTexte(
        value = saisie.nom,
        onValueChange = { saisie.nom = it },
        label = { Text(translate("food_edit.custom_nutrients.name_label")) },
        singleLine = true,
        modifier = pleineLargeur
    )
    ChampChoix(
        valeur = saisie.unite,
        options = UNITES_PERSONNALISEES,
        texte = { uniteLisible(it) },
        libelle = translate("food_edit.custom_nutrients.unit_label"),
        onChoix = { saisie.unite = it },
        modifier = pleineLargeur
    )
    BoutonPrincipal(translate(General.ADD), enabled = saisie.nom.isNotBlank(), onClick = saisie::ajouter)
    saisie.erreur?.let { Text(it, color = MaterialTheme.colors.error, style = MaterialTheme.typography.caption) }
    if (existants.isEmpty()) return

    val choisi = saisie.choisi != null
    ChoixNutrimentPersonnalise(saisie, existants)
    BoutonPrincipal(onClick = saisie::utiliser, enabled = choisi) {
        Icon(Icons.Default.Add, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(translate("food_edit.custom_nutrients.use_button"))
    }
    Row(pleineLargeur, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = saisie::modifier, enabled = choisi) { Text(translate(General.EDIT)) }
        OutlinedButton(
            onClick = saisie::supprimer,
            enabled = choisi,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colors.error)
        ) { Text(translate(General.DELETE)) }
    }
}

@Composable
private fun ChoixNutrimentPersonnalise(saisie: SaisieNutrimentPersonnalise, existants: List<CustomNutrient>) {
    var ouvert by remember { mutableStateOf(false) }
    val libelle = translate("food_edit.custom_nutrients.select_existing")
    Box {
        ChampListe(
            valeur = saisie.choisi?.nameToString().orEmpty(),
            libelle = libelle,
            action = libelle,
            onOuvrir = { ouvert = true },
            modifier = Modifier.fillMaxWidth()
        )
        MenuListe(ouvert, onFermer = { ouvert = false }) {
            existants.forEach { nutriment ->
                DropdownMenuItem(
                    onClick = {
                        saisie.choisir(nutriment)
                        ouvert = false
                    }
                ) { Text("${nutriment.nameToString()} (${uniteLisible(nutriment.unite)})") }
            }
        }
    }
}

/** Énergie mesurée chez chaque espèce de l'aliment : elle remplace l'énergie calculée. */
@Composable
private fun EnergieParEspece(saisie: SaisieAliment) =
    Card(Modifier.fillMaxWidth(), backgroundColor = Color(0xFFFFF8E1), elevation = 2.dp) {
        Column(Modifier.padding(12.dp)) {
            Text(
                translate("food_edit.energy_per_species.title"),
                style = MaterialTheme.typography.subtitle1,
                color = MaterialTheme.colors.primary
            )
            Text(
                translate("food_edit.energy_per_species.description"),
                style = MaterialTheme.typography.caption,
                color = Color.Gray
            )
            Spacer(Modifier.height(8.dp))
            saisie.especes.forEach { espece ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(espece.translateEnum(), Modifier.width(100.dp), style = MaterialTheme.typography.body2)
                    ChampTexte(
                        value = saisie.energies[espece.name].orEmpty(),
                        onValueChange = { saisie.energies[espece.name] = it },
                        label = { Text(translate("food_edit.energy_per_species.unit_label")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
