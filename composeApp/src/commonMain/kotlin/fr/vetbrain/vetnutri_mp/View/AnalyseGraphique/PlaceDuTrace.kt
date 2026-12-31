package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt

/**
 * Place du tracé dans le cadre d'un graphique, entouré des titres et des libellés de ses axes. KoalaPlot coupe ce qui
 * dépasse du tracé : une étiquette se pose donc par-dessus le cadre, à l'endroit que donne [etiquette].
 */
internal class PlaceDuTrace {
    private var cadre: LayoutCoordinates? = null
    private var trace: LayoutCoordinates? = null

    /** Tracé, en pixels dans le cadre ; vide avant la première mise en page. */
    private var zone by mutableStateOf(Rect.Zero)

    /** À poser sur le cadre du graphique. */
    val surCadre: Modifier = Modifier.onGloballyPositioned {
        cadre = it
        mesurer()
    }

    /** À poser sur un élément du contenu du graphique, qui remplit alors le tracé. */
    val surTrace: Modifier = Modifier.fillMaxSize().onGloballyPositioned {
        trace = it
        mesurer()
    }

    // Le cadre et le tracé sont placés dans un ordre que Compose ne garantit pas
    private fun mesurer() {
        val exterieur = cadre?.takeIf { it.isAttached } ?: return
        val interieur = trace?.takeIf { it.isAttached } ?: return
        zone = exterieur.localBoundingBoxOf(interieur, clipBounds = false)
    }

    /**
     * Centre le contenu, quelle que soit sa largeur, sur l'abscisse [x], son bord haut [remontee] au-dessus de
     * l'ordonnée [y] sans sortir du cadre. [x] et [y] : parts (0 à 1) de l'étendue de leur axe, à partir de l'origine.
     */
    fun etiquette(x: Float, y: Float, remontee: Dp): Modifier = Modifier.layout { mesurable, _ ->
        val contenu = mesurable.measure(Constraints())
        layout(0, 0) {
            if (zone.isEmpty) return@layout
            val centre = zone.left + zone.width * x
            val haut = zone.bottom - zone.height * y - remontee.toPx()
            contenu.place(centre.roundToInt() - contenu.width / 2, haut.roundToInt().coerceAtLeast(0))
        }
    }
}
