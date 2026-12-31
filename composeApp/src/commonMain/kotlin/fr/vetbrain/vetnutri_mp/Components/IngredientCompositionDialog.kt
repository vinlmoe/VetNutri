package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.determinerCategorieNutriment
import fr.vetbrain.vetnutri_mp.Data.obtenirTitreCategorie
import fr.vetbrain.vetnutri_mp.Data.ordreNutrimentParType
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils

/** Composition d'un aliment, pour 100 g ou 1000 kcal : teneurs, ingrédients, lien de sa fiche et bibliographie. */
@Composable
fun IngredientCompositionDialog(aliment: AlimentEv, referenceEv: ReferenceEv?, onDismiss: () -> Unit) {
    var pour1000Kcal by remember { mutableStateOf(false) }
    val energie = remember(aliment, referenceEv) {
        aliment.getNutrient(NutrientMain.ENERGIE, referenceEv)?.takeIf { it > 0.0 }
    }
    val teneursParCategorie = remember(aliment, referenceEv) {
        aliment.valMap.keys
            .sortedBy(::ordreNutrimentParType)
            .mapNotNull { nutriment -> aliment.getNutrient(nutriment, referenceEv)?.let { nutriment to it } }
            .groupBy { (nutriment, _) -> determinerCategorieNutriment(nutriment) }
    }
    val ingredients = aliment.ingredients.orEmpty()

    AppAlertDialog(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(0.9f),
        onDismissRequest = onDismiss,
        title = { TitreComposition(aliment.nom ?: translate("commun.alimentSansNom"), onDismiss) },
        text = {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                    BoutonBascule(translate("compositionDialog.per100g"), !pour1000Kcal) { pour1000Kcal = false }
                    BoutonBascule(
                        translate("compositionDialog.per1000kcal"), pour1000Kcal, enabled = energie != null
                    ) { pour1000Kcal = true }
                }
                if (energie == null) Text(
                    translate("compositionDialog.energyUnavailable"),
                    style = MaterialTheme.typography.caption,
                    color = VetNutriColors.Error,
                    modifier = Modifier.padding(top = AppSizes.paddingXSmall)
                )
                // Au-dessus de la liste : la fiche d'origine s'ouvre sans la faire défiler
                BoutonOuvrirReference(ingredients, libelle = translate("food_edit.ouvrir_fiche"))
                Spacer(Modifier.height(AppSizes.paddingSmall))
                Divider()

                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)
                ) {
                    teneursParCategorie.forEach { (categorie, teneurs) ->
                        item { TitreSection(obtenirTitreCategorie(categorie)) }
                        items(teneurs) { (nutriment, pour100g) ->
                            LigneTeneur(nutriment, pour100g, energie.takeIf { pour1000Kcal })
                        }
                    }
                    if (ingredients.isNotBlank()) {
                        item { TitreSection(translate("recipe.detail.ingredients"), souligne = true) }
                        item { TexteAvecLiens(ingredients, style = MaterialTheme.typography.body2) }
                    }
                    item { TitreSection(translate("compositionDialog.bibliographyTitle"), souligne = true) }
                    if (aliment.biblioRefs.isEmpty()) item {
                        TexteDiscret(
                            translate("compositionDialog.noBibliography"), MaterialTheme.typography.body2,
                            Modifier.padding(vertical = AppSizes.paddingSmall)
                        )
                    }
                    items(aliment.biblioRefs) { CarteReference(it) }
                }
            }
        },
        confirmButton = {}
    )
}

@Composable
private fun TitreComposition(nom: String, onFermer: () -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            nom,
            style = MaterialTheme.typography.h6,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onFermer) {
            Icon(
                Icons.Filled.Close, contentDescription = translate(LocalizationKeys.General.CLOSE),
                tint = VetNutriColors.Primary
            )
        }
    }

/** Un des deux boutons « pour 100 g » et « pour 1000 kcal » ; [choisi] : rempli. */
@Composable
private fun RowScope.BoutonBascule(texte: String, choisi: Boolean, enabled: Boolean = true, onClick: () -> Unit) =
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.weight(1f),
        colors = ButtonDefaults.buttonColors(if (choisi) VetNutriColors.Primary else MaterialTheme.colors.surface)
    ) { Text(texte, color = if (choisi) VetNutriColors.OnPrimary else MaterialTheme.colors.onSurface) }

@Composable
private fun TitreSection(titre: String, souligne: Boolean = false) {
    Text(
        titre,
        style = MaterialTheme.typography.subtitle1,
        fontWeight = FontWeight.Bold,
        color = VetNutriColors.Primary,
        modifier = Modifier.padding(top = AppSizes.paddingSmall)
    )
    if (souligne) Divider()
}

/** Teneur [pour100g] d'un nutriment, ou pour 1000 kcal si [energie] (kcal pour 100 g) est donnée. */
@Composable
private fun LigneTeneur(nutriment: Nutrient, pour100g: Double, energie: Double?) {
    val valeur = if (energie == null) pour100g else pour100g / energie * 1000.0
    val unite = uniteLisible(nutriment.unite) + if (energie == null) "" else "/1000kcal"
    Row(
        Modifier.fillMaxWidth().padding(vertical = AppSizes.paddingXXSmall),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(nutriment.translateEnum(), style = MaterialTheme.typography.body2)
        Text(
            "${GraphFormattingUtils.formatSmartDecimal(valeur)} $unite",
            style = MaterialTheme.typography.body2,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun CarteReference(reference: BiblioRef) =
    Card(Modifier.fillMaxWidth().padding(vertical = AppSizes.paddingXXSmall), elevation = AppSizes.elevationSmall) {
        Column(Modifier.padding(AppSizes.paddingSmall)) {
            Text("${reference.firstAuthor} (${reference.year})", style = MaterialTheme.typography.subtitle2)
            if (reference.completeRef.isNotBlank()) {
                TexteReference(reference, style = MaterialTheme.typography.caption, color = couleurDiscrete())
            }
        }
    }
