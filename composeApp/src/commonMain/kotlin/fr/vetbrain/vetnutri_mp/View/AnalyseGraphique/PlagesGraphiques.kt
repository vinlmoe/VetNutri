package fr.vetbrain.vetnutri_mp.View.AnalyseGraphique

import kotlin.math.round

/** Marge laissée à chaque bout d'un axe, en part de la valeur extrême. */
private const val MARGE_NUAGE = 0.05f

/** Bornes arrondies au centième, pour des libellés lisibles ; jamais confondues : KoalaPlot refuse un axe vide. */
internal fun arrondirPlage(plage: ClosedFloatingPointRange<Float>): ClosedFloatingPointRange<Float> {
    fun centieme(valeur: Float) = round(valeur * 100f) / 100f
    val debut = centieme(plage.start)
    return debut..maxOf(centieme(plage.endInclusive), debut + 0.01f)
}

/**
 * Étendue d'un axe de nuage de points : les [valeurs] et leur marge, sans passer sous zéro. Au-delà de [plafond],
 * l'axe ne s'étire plus.
 */
internal fun plageNuage(valeurs: List<Float>, plafond: Float = Float.MAX_VALUE): ClosedFloatingPointRange<Float> {
    val minimum = valeurs.min().coerceAtLeast(0f)
    val maximum = valeurs.max()
    if (maximum <= 0f) return 0f..1f
    return arrondirPlage((minimum - minimum * MARGE_NUAGE)..(minOf(maximum, plafond) + maximum * MARGE_NUAGE))
}

/** [plageNuage] élargie de 10 % autour d'une valeur commune à tous les points, sur un dixième au moins. */
internal fun plageNuageElargie(valeurs: List<Float>): ClosedFloatingPointRange<Float> {
    val minimum = valeurs.min().coerceAtLeast(0f)
    val maximum = valeurs.max()
    val (bas, haut) = if (minimum == maximum) minimum * 0.9f to maximum * 1.1f else minimum to maximum
    return arrondirPlage((bas - bas * MARGE_NUAGE)..(haut + haut * MARGE_NUAGE).coerceAtLeast(bas + 0.1f))
}

/** Étendue de l'axe des poids d'une vue agrandie : marge plus large si l'amplitude est faible, jamais sous zéro. */
internal fun plagePoids(valeurs: List<Float>): ClosedFloatingPointRange<Float> {
    val minimum = valeurs.min().coerceAtLeast(0f)
    val maximum = maxOf(minimum + 0.1f, valeurs.max())
    val amplitude = maximum - minimum
    val marge = amplitude * when {
        amplitude < 10f -> 0.3f
        amplitude < 100f -> 0.15f
        else -> 0.1f
    }
    return (minimum - marge).coerceAtLeast(0f)..(maximum + marge)
}

/**
 * Étendue de l'axe d'un histogramme : toujours depuis 0, pour que la hauteur des barres reste proportionnelle aux
 * valeurs (une étendue resserrée fait paraître énorme un écart de 1 %), avec 8 % de marge au-dessus.
 */
fun plageBarres(values: List<Float>): ClosedFloatingPointRange<Float> {
    val max = values.filter { it.isFinite() }.maxOrNull() ?: 0f
    return if (max <= 0f) 0f..1f else arrondirPlage(0f..(max * 1.08f))
}

/** Largeur d'une barre, en part de sa colonne : seule, elle n'emplit pas le graphique ; à plusieurs, séparées. */
internal fun largeurBarres(nombre: Int): Float = (0.15f + 0.15f * nombre).coerceAtMost(0.8f)

/** Zoom d'un nuage de points (1 : le graphique entier) et décalage de son centre, en unités de chaque axe. */
internal data class ZoomNuage(val echelle: Float = 1f, val decalageX: Float = 0f, val decalageY: Float = 0f) {
    /** Zoom multiplié par [facteur], entre la moitié et cinq fois le graphique entier. */
    fun zoome(facteur: Float): ZoomNuage = copy(echelle = (echelle * facteur).coerceIn(0.5f, 5f))

    /** Centre déplacé de [dx] et [dy], en unités des axes. */
    fun deplace(dx: Float, dy: Float): ZoomNuage = copy(decalageX = decalageX + dx, decalageY = decalageY + dy)

    /** Partie visible d'un axe horizontal dont l'étendue entière est [plage]. */
    fun plageX(plage: ClosedFloatingPointRange<Float>): ClosedFloatingPointRange<Float> = visible(plage, decalageX)

    /** Partie visible d'un axe vertical dont l'étendue entière est [plage]. */
    fun plageY(plage: ClosedFloatingPointRange<Float>): ClosedFloatingPointRange<Float> = visible(plage, decalageY)

    private fun visible(plage: ClosedFloatingPointRange<Float>, decalage: Float): ClosedFloatingPointRange<Float> {
        val centre = (plage.start + plage.endInclusive) / 2f
        val etendue = plage.etendue / echelle
        return arrondirPlage((centre - etendue / 2f + decalage)..(centre + etendue / 2f + decalage))
    }
}

/** Étendue d'un axe, en unités de l'axe. */
internal val ClosedFloatingPointRange<Float>.etendue: Float get() = endInclusive - start
