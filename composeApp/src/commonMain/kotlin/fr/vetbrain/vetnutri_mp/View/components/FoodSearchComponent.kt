package fr.vetbrain.vetnutri_mp.View.Components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.IndexAliments
import fr.vetbrain.vetnutri_mp.Utils.TeneursParAliment
import fr.vetbrain.vetnutri_mp.Utils.nutrimentsRequis
import kotlinx.coroutines.withContext

/** Lit en base les teneurs en ces nutriments des aliments dont on donne les uuid. */
typealias ChargeurDeTeneurs = suspend (List<String>, List<Nutrient>) -> TeneursParAliment

/**
 * Ce que [FoodSearchComponent] propose : choisir un aliment ([onFoodSelected], le choisi est [selectedFood]), l'ouvrir
 * ([onFoodOpened]) ou agir dessus ([onFoodAction], une icône par clé de [availableActions]).
 */
data class FoodSearchConfig(
    val layout: FoodSearchLayout = FoodSearchLayout.VERTICAL,
    val onFoodSelected: ((AlimentEv) -> Unit)? = null,
    /** Clic sur une ligne quand on ne choisit pas un aliment (liste des aliments : ouvrir la fiche). */
    val onFoodOpened: ((AlimentEv) -> Unit)? = null,
    val onFoodAction: ((AlimentEv, String) -> Unit)? = null,
    val availableActions: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val selectedFood: AlimentEv? = null,
    val referenceEv: ReferenceEv? = null,
    val equations: EquationSource? = null,
    val onLoadNutrients: ChargeurDeTeneurs? = null
)

/** Disposition de [FoodSearchComponent]. */
enum class FoodSearchLayout {
    /** Recherche, filtres et résultats empilés. */
    VERTICAL,

    /** Filtres complets et résultats à gauche ; à droite, si l'écran est assez large, la fiche de l'aliment choisi. */
    HORIZONTAL
}

/** Recherche d'aliments : filtres et résultats de [foods], commune aux écrans qui en listent ou en choisissent. */
@Composable
fun FoodSearchComponent(
    foods: List<AlimentEv>,
    filters: FoodSearchFilters,
    onFiltersChange: (FoodSearchFilters) -> Unit,
    config: FoodSearchConfig = FoodSearchConfig(),
    modifier: Modifier = Modifier
) {
    val trouves = rememberAlimentsTrouves(foods, filters, config.referenceEv, config.onLoadNutrients)
    when (config.layout) {
        FoodSearchLayout.VERTICAL ->
            Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                BarreRechercheAliments(filters, onFiltersChange, Modifier.fillMaxWidth())
                FiltresAliments(foods, filters, onFiltersChange)
                FoodSearchResults(trouves, config, Modifier.fillMaxWidth())
            }
        FoodSearchLayout.HORIZONTAL ->
            DeuxColonnes(foods, trouves, filters, onFiltersChange, config, modifier)
    }
}

@Composable
private fun DeuxColonnes(
    foods: List<AlimentEv>,
    trouves: List<AlimentEv>?,
    filters: FoodSearchFilters,
    onFiltersChange: (FoodSearchFilters) -> Unit,
    config: FoodSearchConfig,
    modifier: Modifier
) = BoxWithConstraints(modifier) {
    // Téléphone : la liste seule, deux colonnes ne laisseraient ni l'une ni l'autre lisible
    val compact = maxWidth < AppSizes.breakpointCompact
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
        Column(
            modifier = Modifier.weight(0.6f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            CarteFiltresAliments(foods, filters, onFiltersChange, repliable = compact)
            FoodSearchResults(trouves, config, Modifier.fillMaxWidth().weight(1f))
        }
        if (config.onFoodSelected != null && !compact) {
            PanneauAlimentChoisi(config, Modifier.weight(0.4f).fillMaxHeight())
        }
    }
}

/**
 * Aliments répondant aux [filtres], triés ; null tant que la première recherche n'est pas finie. L'indexation, le
 * filtre et le tri se font hors du fil de l'interface ; le résultat précédent reste affiché pendant le suivant.
 */
@Composable
internal fun rememberAlimentsTrouves(
    aliments: List<AlimentEv>,
    filtres: FoodSearchFilters,
    referenceEv: ReferenceEv? = null,
    chargerTeneurs: ChargeurDeTeneurs? = null
): List<AlimentEv>? {
    val chargeur by rememberUpdatedState(chargerTeneurs)
    val requis = filtres.nutrimentsRequis
    val index by produceState<IndexAliments?>(null, aliments) {
        value = withContext(AppDispatchers.Default) { IndexAliments(aliments) }
    }
    val teneurs by produceState<TeneursParAliment>(emptyMap(), index, requis) {
        val uuids = index?.uuids.orEmpty()
        value = if (requis.isEmpty() || uuids.isEmpty()) emptyMap() else chargeur?.invoke(uuids, requis).orEmpty()
    }
    val trouves by produceState<List<AlimentEv>?>(null, index, filtres, teneurs, referenceEv) {
        index?.let { value = withContext(AppDispatchers.Default) { it.chercher(filtres, teneurs, referenceEv) } }
    }
    return trouves
}
