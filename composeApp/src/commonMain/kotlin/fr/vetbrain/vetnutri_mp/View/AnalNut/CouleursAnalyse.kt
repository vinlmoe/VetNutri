package fr.vetbrain.vetnutri_mp.View.AnalNut

import androidx.compose.material.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ConformiteResult
import fr.vetbrain.vetnutri_mp.Data.EcartCible
import fr.vetbrain.vetnutri_mp.Data.NiveauBorne
import fr.vetbrain.vetnutri_mp.Data.NiveauZone
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Bleu d'un optimum : la zone qui le précède, l'apport qui ne l'atteint pas. */
private val BleuOptimum = Color(0xFF2196F3)

/** Couleur du volet des apports. */
internal val CouleurApports = Color(0xFF3558A8)

/** Couleur du volet de la composition. */
internal val CouleurComposition = Color(0xFF0F766E)

/** Couleur d'un seuil franchi, d'après sa nature. */
internal val NiveauBorne.couleur: Color
    get() = when (this) {
        NiveauBorne.MALADIE -> Color(0xFF9C27B0)
        NiveauBorne.CRITIQUE -> VetNutriColors.Error
        NiveauBorne.OPTIMAL -> BleuOptimum
    }

/** Couleur d'une zone du repère. */
internal val NiveauZone.couleur: Color
    get() = when (this) {
        NiveauZone.HORS_LIMITES -> VetNutriColors.Error
        NiveauZone.HORS_OPTIMUM -> BleuOptimum
        NiveauZone.OPTIMUM -> Color(0xFF4CAF50)
    }

/** Couleur d'une valeur, d'après son écart à la cible. */
internal val EcartCible.couleur: Color
    get() = when (this) {
        EcartCible.PROCHE -> Color(0xFF4CAF50)
        EcartCible.ACCEPTABLE -> Color(0xFFFF9800)
        EcartCible.ELOIGNE -> Color(0xFFF44336)
    }

/** Couleur d'un constituant dans les graphiques. */
internal val NutrientMain.couleur: Color get() = Color(color.removePrefix("#").toLong(16) or 0xFF000000L)

/** Plus pâle quand l'énergie explique l'alerte ([attenuee]) : la couleur dit toujours quel seuil est franchi. */
internal fun Color.siAttenuee(attenuee: Boolean): Color = if (attenuee) copy(alpha = 0.55f) else this

/** Couleur d'un apport : celle du seuil franchi, plus pâle quand l'énergie explique l'alerte ([attenuee]). */
@Composable
internal fun couleurApport(conformite: ConformiteResult?, attenuee: Boolean): Color =
    conformite?.niveau?.couleur?.siAttenuee(attenuee) ?: MaterialTheme.colors.onSurface
