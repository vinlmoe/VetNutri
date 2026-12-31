package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.CouleurSelection

private val LARGEUR_REPERE = 28.dp
private val LARGEUR_OEIL = 32.dp

/**
 * Légende des graphiques : aliments, rations et sommes. Un clic choisit la ligne, un second la laisse ; l'œil la masque
 * des graphiques. [defilante] : la liste défile seule, sinon avec la page qui la contient.
 */
@Composable
internal fun ListeAlimentsAnalyse(
    aliments: List<AlimentAnalyseData>,
    selection: String?,
    masques: Set<String>,
    onSelection: (String?) -> Unit,
    onMasques: (Set<String>) -> Unit,
    defilante: Boolean
) = Card(Modifier.fillMaxWidth(), elevation = AppSizes.elevationMedium) {
    @Composable
    fun Ligne(donnees: AlimentAnalyseData) {
        val id = donnees.aliment.uuid
        val masque = id in masques
        LigneAliment(
            donnees,
            choisi = id == selection,
            masque = masque,
            onChoisir = { onSelection(id.takeUnless { it == selection }) },
            onMasquer = { onMasques(if (masque) masques - id else masques + id) }
        )
    }

    Column(Modifier.padding(AppSizes.paddingMedium)) {
        val avecRations = aliments.any { it.rationActual != null }
        Text(
            translate(if (avecRations) "graphAliments.foodsAndRations" else "animalList.foodList"),
            style = MaterialTheme.typography.h6,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        Spacer(Modifier.height(AppSizes.paddingSmall))
        if (aliments.isEmpty()) {
            TexteDiscret(translate("chart.noFoodToAnalyze"), style = MaterialTheme.typography.body1)
            return@Column
        }
        Row(Modifier.fillMaxWidth()) {
            val style = MaterialTheme.typography.caption.copy(fontWeight = FontWeight.Bold)
            Text(translate("auto.view.analysegraphiquealimentsview.n"), Modifier.width(LARGEUR_REPERE), style = style)
            Text(translate("ration.name"), Modifier.weight(1f), style = style)
            Spacer(Modifier.width(LARGEUR_OEIL))
        }
        Divider(Modifier.padding(vertical = AppSizes.paddingSmall))
        val espace = Arrangement.spacedBy(AppSizes.paddingSmall / 2)
        if (defilante) LazyColumn(Modifier.fillMaxHeight(), verticalArrangement = espace) {
            items(aliments) { Ligne(it) }
        } else Column(verticalArrangement = espace) { aliments.forEach { Ligne(it) } }
    }
}

@Composable
private fun LigneAliment(
    donnees: AlimentAnalyseData,
    choisi: Boolean,
    masque: Boolean,
    onChoisir: () -> Unit,
    onMasquer: () -> Unit
) = Row(
    modifier = Modifier.fillMaxWidth()
        .clickable(onClick = onChoisir)
        .background(if (choisi) CouleurSelection.copy(alpha = 0.1f) else Color.Transparent)
        .padding(AppSizes.paddingSmall),
    verticalAlignment = Alignment.CenterVertically
) {
    val couleur = donnees.rationColor ?: VetNutriColors.Primary
    val caption = MaterialTheme.typography.caption
    Text(
        donnees.graphLabel,
        Modifier.width(LARGEUR_REPERE),
        style = caption,
        fontWeight = FontWeight.Bold,
        color = couleur
    )
    // Marque sous le nom, et non à côté : la liste est étroite et leurs mots se coupaient
    Column(Modifier.weight(1f)) {
        Text(
            when {
                donnees.isRationSum -> donnees.nomSansRepere.ifEmpty { translate("graphAliments.sum") }
                else -> donnees.aliment.nom ?: translate("commun.sansNom")
            },
            style = caption,
            fontWeight = FontWeight.Medium,
            color = donnees.rationColor ?: MaterialTheme.colors.onSurface
        )
        val detail = when (donnees.rationActual) {
            true -> translate("graphAliments.current")
            false -> translate("graphAliments.proposed")
            null -> donnees.aliment.brand.orEmpty()
        }
        if (detail.isNotBlank()) TexteDiscret(detail)
    }
    val action = translate(
        when {
            donnees.isRationSum -> if (masque) "graphAliments.show.sum" else "graphAliments.hide.sum"
            donnees.rationActual != null -> if (masque) "graphAliments.show.ration" else "graphAliments.hide.ration"
            else -> if (masque) "graphAliments.show.food" else "graphAliments.hide.food"
        }
    )
    IconButtonWithTooltip(
        if (masque) Icons.Default.VisibilityOff else Icons.Default.Visibility,
        contentDescription = action,
        tooltip = action,
        onClick = onMasquer,
        tint = if (masque) MaterialTheme.colors.onSurface.copy(alpha = 0.5f) else couleur,
        modifier = Modifier.size(LARGEUR_OEIL),
        iconModifier = Modifier.size(20.dp)
    )
}
