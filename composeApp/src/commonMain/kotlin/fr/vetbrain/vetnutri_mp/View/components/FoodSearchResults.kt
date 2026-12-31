package fr.vetbrain.vetnutri_mp.View.Components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.TexteAvecLiens
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Résultats d'une recherche d'aliments ; [foods] est null tant que la première n'est pas finie. */
@Composable
internal fun FoodSearchResults(foods: List<AlimentEv>?, config: FoodSearchConfig, modifier: Modifier = Modifier) {
    // Hors des branches : la position de défilement survit à un rechargement
    val defilement = rememberLazyListState()
    when {
        config.isLoading -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        foods == null -> Box(modifier.fillMaxSize())
        foods.isEmpty() -> Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(translate("auto.view.components.foodsearchcomponent.aucun_aliment_trouve_avec_ces_criteres"))
        }
        // Largeur mesurée une fois pour la liste : une sous-composition par ligne ralentissait le défilement
        else -> BoxWithConstraints(modifier) {
            val nbActions = if (config.onFoodAction == null) 0 else config.availableActions.size
            val largeurActions =
                if (nbActions == 0) 0.dp else 48.dp * nbActions + AppSizes.paddingXSmall + AppSizes.paddingSmall
            val deuxColonnes = maxWidth - largeurActions - AppSizes.paddingSmall * 2 >= 360.dp
            LazyColumn(
                state = defilement,
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                items(foods, key = { it.uuid }, contentType = { "aliment" }) { LigneAliment(it, config, deuxColonnes) }
            }
        }
    }
}

/** Identité et caractéristiques de l'aliment, côte à côte si la largeur le permet, puis ses actions. */
@Composable
private fun LigneAliment(aliment: AlimentEv, config: FoodSearchConfig, deuxColonnes: Boolean) {
    val choisi = config.selectedFood?.uuid == aliment.uuid
    // Une ligne sans action n'a pas l'air d'un bouton
    val auClic = config.onFoodSelected ?: config.onFoodOpened
    val clic = if (auClic == null) Modifier else Modifier.clickable { auClic(aliment) }
    Card(
        modifier = Modifier.fillMaxWidth().then(clic),
        elevation = if (choisi) AppSizes.elevationMedium else AppSizes.elevationSmall,
        backgroundColor = if (choisi) VetNutriColors.Primary.copy(alpha = 0.1f) else MaterialTheme.colors.surface
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            Box(Modifier.weight(1f).padding(AppSizes.paddingSmall)) {
                if (deuxColonnes) {
                    Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
                        IdentiteAliment(aliment, choisi, Modifier.weight(0.55f))
                        CaracteristiquesAliment(aliment, Modifier.weight(0.45f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)) {
                        IdentiteAliment(aliment, choisi, Modifier.fillMaxWidth())
                        CaracteristiquesAliment(aliment, Modifier.fillMaxWidth())
                    }
                }
            }
            config.onFoodAction?.takeIf { config.availableActions.isNotEmpty() }?.let { agir ->
                Row(Modifier.padding(end = AppSizes.paddingXSmall)) {
                    config.availableActions.forEach { cle -> BoutonAction(cle, onClick = { agir(aliment, cle) }) }
                }
            }
        }
    }
}

@Composable
private fun IdentiteAliment(aliment: AlimentEv, choisi: Boolean, modifier: Modifier) = Column(modifier) {
    val encre = MaterialTheme.colors.onSurface
    Text(
        aliment.nom ?: translate("commun.sansNom"),
        style = MaterialTheme.typography.subtitle1,
        fontWeight = if (choisi) FontWeight.Bold else FontWeight.Normal
    )
    aliment.brand?.ifEmpty { null }?.let {
        Text(it, style = MaterialTheme.typography.body2, color = encre.copy(alpha = 0.7f))
    }
    aliment.gamme?.ifEmpty { null }?.let {
        Text(translate("aliment.gamme", it), style = MaterialTheme.typography.caption, color = encre.copy(alpha = 0.6f))
    }
}

/** Type, groupe, et au plus trois espèces et trois indications. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CaracteristiquesAliment(aliment: AlimentEv, modifier: Modifier) = Column(modifier) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        listOfNotNull(
            aliment.typeAliment?.takeIf { it != FoodKind.ALL }?.translateEnum(),
            aliment.group?.takeIf { it != GroupAlim.ALL }?.translateEnum()
        ).forEach { Text(it, style = MaterialTheme.typography.caption, color = VetNutriColors.Primary) }
    }
    listOf(aliment.nomsDesEspeces(), aliment.nomsDesIndications()).forEach { noms ->
        if (noms.isNotEmpty()) Text(
            noms.take(3).joinToString(", "),
            style = MaterialTheme.typography.caption,
            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
        )
    }
}

/** Espèces nommées par la fiche, sans « toutes ». */
internal fun AlimentEv.nomsDesEspeces(): List<String> =
    getEspecesList().filter { it != Espece.CH }.map { it.translateEnum() }

/** Indications précises de la fiche, sans « toutes » ni « autre ». */
internal fun AlimentEv.nomsDesIndications(): List<String> =
    indicat.filter { it != AlimIndic.ALL && it != AlimIndic.AUTRE }.map { it.translateEnum() }

/** Bouton d'une action de la liste ; [cle] est sa clé de traduction. */
@Composable
private fun BoutonAction(cle: String, onClick: () -> Unit) {
    val icone = when (cle) {
        General.EDIT -> Icons.Default.Edit
        General.DELETE -> Icons.Default.Delete
        General.ADD -> Icons.Default.Add
        else -> Icons.Default.MoreVert
    }
    val couleur = when (cle) {
        General.EDIT, General.ADD -> VetNutriColors.Primary
        General.DELETE -> MaterialTheme.colors.error
        else -> couleurDiscrete()
    }
    val libelle = translate(cle)
    IconButtonWithTooltip(icone, contentDescription = libelle, tooltip = libelle, onClick = onClick, tint = couleur)
}

/** Fiche de l'aliment choisi : identité, destination, ingrédients et répartition des nutriments. */
@Composable
internal fun PanneauAlimentChoisi(config: FoodSearchConfig, modifier: Modifier) =
    Card(modifier, elevation = AppSizes.elevationSmall) {
        val aliment = config.selectedFood
        if (aliment == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    translate("auto.view.components.foodsearchcomponent.salectionnez_un_aliment_pour_voir_ses_datails"),
                    style = MaterialTheme.typography.body1,
                    color = couleurDiscrete()
                )
            }
            return@Card
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            item {
                Text(
                    aliment.nom ?: translate("commun.sansNom"),
                    style = MaterialTheme.typography.h6,
                    fontWeight = FontWeight.Bold
                )
            }
            items(aliment.details()) { (libelle, valeur) -> LigneDetail(libelle, valeur) }
            item { Divider() }
            if (aliment.valMap.isNotEmpty()) item {
                Text(
                    translate("recipe.add_food.nutritional_composition"),
                    style = MaterialTheme.typography.subtitle1,
                    fontWeight = FontWeight.Bold
                )
            }
            item {
                NutrientPieChart(
                    aliment = aliment,
                    referenceEv = config.referenceEv,
                    equations = config.equations,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

/** Libellé et valeur de chaque renseignement que porte la fiche. */
internal fun AlimentEv.details(): List<Pair<String, String>> = listOf(
    "recipe.detail.brand" to brand,
    "recipe.detail.range" to gamme,
    "recipe.detail.type" to typeAliment?.translateEnum(),
    "recipe.detail.group" to group?.translateEnum(),
    "recipe.detail.species" to nomsDesEspeces().joinToString(", "),
    "recipe.detail.indications" to nomsDesIndications().joinToString(", "),
    "recipe.detail.ingredients" to ingredients
).mapNotNull { (cle, valeur) -> valeur?.ifEmpty { null }?.let { translate(cle) to it } }

/** Libellé, puis valeur dont les liens s'ouvrent. */
@Composable
internal fun LigneDetail(libelle: String, valeur: String) = Row(Modifier.fillMaxWidth()) {
    Text(libelle + deuxPoints(), style = MaterialTheme.typography.body2, modifier = Modifier.weight(1f))
    TexteAvecLiens(
        texte = valeur,
        style = MaterialTheme.typography.body2.copy(fontWeight = FontWeight.Medium),
        modifier = Modifier.weight(1f)
    )
}
