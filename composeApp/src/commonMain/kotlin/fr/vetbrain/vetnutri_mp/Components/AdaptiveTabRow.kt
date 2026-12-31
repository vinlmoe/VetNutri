package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material.MaterialTheme
import androidx.compose.material.ScrollableTabRow
import androidx.compose.material.Tab
import androidx.compose.material.TabRow
import androidx.compose.material.Text
import androidx.compose.material.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/**
 * Barre d'onglets répartis sur toute la largeur, ou défilante quand les [tabCount] onglets émis par [tabs] auraient
 * moins de [minTabWidth] chacun : sur un téléphone, les libellés ne sont pas coupés en milieu de mot.
 */
@Composable
fun AdaptiveTabRow(
        selectedTabIndex: Int,
        tabCount: Int,
        modifier: Modifier = Modifier,
        backgroundColor: Color = MaterialTheme.colors.surface,
        contentColor: Color = contentColorFor(backgroundColor),
        minTabWidth: Dp = 110.dp,
        tabs: @Composable () -> Unit
) {
    BoxWithConstraints(modifier = modifier) {
        if (maxWidth < minTabWidth * tabCount) {
            ScrollableTabRow(
                    selectedTabIndex = selectedTabIndex,
                    backgroundColor = backgroundColor,
                    contentColor = contentColor,
                    edgePadding = 0.dp,
                    tabs = tabs
            )
        } else {
            TabRow(
                    selectedTabIndex = selectedTabIndex,
                    backgroundColor = backgroundColor,
                    contentColor = contentColor,
                    tabs = tabs
            )
        }
    }
}

/** [AdaptiveTabRow] dont chaque onglet n'est qu'un titre, à la couleur de l'application. */
@Composable
fun OngletsTexte(titres: List<String>, choisi: Int, onChoix: (Int) -> Unit, modifier: Modifier = Modifier) =
    AdaptiveTabRow(choisi, titres.size, modifier, contentColor = VetNutriColors.Primary) {
        titres.forEachIndexed { index, titre ->
            Tab(selected = choisi == index, onClick = { onChoix(index) }, text = { Text(titre) })
        }
    }
