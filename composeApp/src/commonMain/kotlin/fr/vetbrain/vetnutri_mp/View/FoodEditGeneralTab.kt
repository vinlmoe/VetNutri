package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BoutonOuvrirReference
import fr.vetbrain.vetnutri_mp.Components.ChampChoix
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.MultiSelectionCard
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.FoodEdit
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.DataB

/** Identité de l'aliment, classement, ingrédients, espèces et indications. */
@Composable
internal fun OngletGeneral(saisie: SaisieAliment) = Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp)
) {
    CarteFiche(FoodEdit.TAB_GENERAL) { Identite(saisie) }
    CarteFiche(FoodEdit.FIELD_TYPE_CLASS) {
        ChampChoix(
            valeur = saisie.type,
            options = remember { FoodKind.valuesExcept() },
            texte = { it?.translateEnum().orEmpty() },
            libelle = translate(FoodEdit.HINT_SELECT_TYPE),
            onChoix = { saisie.type = it },
            modifier = Modifier.fillMaxWidth()
        )
        ChampChoix(
            valeur = saisie.groupe,
            options = remember { GroupAlim.valuesExcept() },
            texte = { it?.translateEnum().orEmpty() },
            libelle = translate(FoodEdit.HINT_SELECT_GROUP),
            onChoix = { saisie.groupe = it },
            modifier = Modifier.fillMaxWidth()
        )
    }
    CarteFiche(FoodEdit.FIELD_INGREDIENTS) {
        ChampFiche(
            saisie.ingredients,
            { saisie.ingredients = it },
            FoodEdit.FIELD_INGREDIENTS_LIST,
            Modifier.fillMaxWidth().height(120.dp),
            uneLigne = false
        )
        // La fiche dont viennent les teneurs, quand la composition en donne l'adresse
        BoutonOuvrirReference(saisie.ingredients, libelle = translate("food_edit.ouvrir_fiche"))
    }
    MultiSelectionCard(
        titre = translate(FoodEdit.FIELD_COMPATIBLE_SPECIES),
        elementsDisponibles = Espece.connues,
        elementsSelectionnes = saisie.especes,
        onSelectionChange = { saisie.especes = it },
        getLabel = { it.translateEnum() },
        getIdentifiant = { it.name },
        couleurArrierePlan = VetNutriColors.Secondary
    )
    MultiSelectionCard(
        titre = translate(FoodEdit.FIELD_INDICATIONS),
        elementsDisponibles = remember { AlimIndic.valuesExcept() },
        elementsSelectionnes = saisie.indications,
        onSelectionChange = { saisie.indications = it },
        getLabel = { it.translateEnum() },
        getIdentifiant = { it.name },
        couleurArrierePlan = VetNutriColors.Primary
    )
}

@Composable
private fun Identite(saisie: SaisieAliment) {
    val pleineLargeur = Modifier.fillMaxWidth()
    ChampFiche(saisie.nom, { saisie.nom = it }, FoodEdit.FIELD_NAME, pleineLargeur)
    ChampFiche(saisie.marque, { saisie.marque = it }, FoodEdit.FIELD_BRAND, pleineLargeur)
    ChampFiche(saisie.gamme, { saisie.gamme = it }, FoodEdit.FIELD_GAMME, pleineLargeur)
    DropdownField(
        label = translate(FoodEdit.FIELD_DATABASE),
        selectedValue = saisie.base,
        // Une base inconnue de l'application reste proposée, pour ne pas la perdre
        options = remember(saisie.base) {
            (listOf("") + DataB.getAllMappings().keys.sorted() + saisie.base).distinct()
        },
        onValueChange = { saisie.base = it },
        valueToString = { if (it.isBlank()) translate(General.SELECT_PLACEHOLDER) else DataB.getDisplayName(it) },
        modifier = pleineLargeur,
        fontSize = 14.sp,
        labelFontSize = 12.sp,
        borderWidth = 1.dp
    )
    Row(pleineLargeur, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChampFiche(saisie.prix, { saisie.prix = it }, FoodEdit.FIELD_PRICE, Modifier.weight(1f))
        ChampFiche(
            saisie.categoriePrix,
            { saisie.categoriePrix = it },
            FoodEdit.FIELD_PRICE_CATEGORY,
            Modifier.weight(1f)
        )
    }
    Row(pleineLargeur, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChampFiche(saisie.quantite, { saisie.quantite = it }, FoodEdit.FIELD_QUANTITY, Modifier.weight(1f))
        ChampChoix(
            valeur = saisie.contenant,
            options = ContEnum.entries,
            texte = { it.translateEnum() },
            libelle = translate(FoodEdit.FIELD_CONT),
            onChoix = { saisie.contenant = it },
            modifier = Modifier.weight(1f),
            action = translate(FoodEdit.HINT_SELECT_CONT)
        )
    }
    LigneACocher(saisie.constant, { saisie.constant = it }, pleineLargeur) {
        Text(translate(FoodEdit.FIELD_CONSISTENT))
    }
    LigneACocher(saisie.obsolete, { saisie.obsolete = it }, pleineLargeur) {
        Text(translate(FoodEdit.FIELD_DEPRECATED))
    }
}

/** Partie titrée de la fiche. */
@Composable
internal fun CarteFiche(cleTitre: String, contenu: @Composable ColumnScope.() -> Unit) =
    Card(Modifier.fillMaxWidth(), elevation = 4.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(translate(cleTitre), style = MaterialTheme.typography.h6)
            contenu()
        }
    }

@Composable
private fun ChampFiche(
    valeur: String,
    onValeur: (String) -> Unit,
    cleLibelle: String,
    modifier: Modifier,
    uneLigne: Boolean = true
) = ChampTexte(
    value = valeur,
    onValueChange = onValeur,
    modifier = modifier,
    label = { Text(translate(cleLibelle)) },
    singleLine = uneLigne,
    colors = TextFieldDefaults.outlinedTextFieldColors(
        focusedBorderColor = VetNutriColors.Primary,
        unfocusedBorderColor = Color.Gray
    )
)
