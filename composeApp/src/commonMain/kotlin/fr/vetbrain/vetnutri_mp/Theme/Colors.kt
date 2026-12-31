package fr.vetbrain.vetnutri_mp.Theme

import androidx.compose.ui.graphics.Color

/** Couleurs de l'application, communes à toutes les plateformes ; il n'y a pas de thème sombre. */
object VetNutriColors {
    val Primary = Color(0xFF008B8B) // Turquoise foncé
    val PrimaryVariant = Color(0xFF006666) // Turquoise très foncé
    // Gris turquoise soutenu : plus clair, avec un texte noir, il faisait paraître les boutons
    // secondaires (Retour, Partager, Import rapide…) désactivés. Contraste avec le blanc ≈ 4,7:1.
    val Secondary = Color(0xFF4E7D7D)
    val Background = Color(0xFFF5FDFF) // Turquoise extrêmement clair
    val Surface = Color(0xFFF5FDFF) // Turquoise extrêmement clair
    val Error = Color(0xFFB00020) // Rouge erreur
    val Attention = Color(0xFF9A4A00) // Orange brûlé : une décision est attendue
    val RationActuelle = Color(0xFFFF9800) // Orange : ce que l'animal mange aujourd'hui, face à la ration proposée

    val OnPrimary = Color(0xFFFFFFFF) // Blanc
    val OnSecondary = Color(0xFFFFFFFF) // Blanc
    val OnBackground = Color(0xFF000000) // Noir
    val OnSurface = Color(0xFF000000) // Noir
    val OnError = Color(0xFFFFFFFF) // Blanc

    // Résultats face à leurs repères.
    val Conforme = Color(0xFF2E7D32) // Vert : dans les limites
    val HorsLimites = Color(0xFFC62828) // Rouge : carence, excès ou contrainte non tenue
    val Avertissement = Color(0xFF8A6D1B) // Ambre foncé : lecture seule, valeur à vérifier
    val Filet = Color(0x1F000000) // Bord d'une carte sans ombre
    val FondConforme = Color(0xFFE8F5E8)
    val FondHorsLimites = Color(0xFFFFEBEE)
    val FondAvertissement = Color(0xFFFFF3E0)

    // Analyse des aliments : teintes distinctes du turquoise et de l'orange des rations.
    val FoodAnalysisDry = Color(0xFF527A3A) // Vert sauge soutenu (humidité < 20 % ou inconnue)
    val FoodAnalysisWet = Color(0xFF356A9A) // Bleu ardoise (humidité ≥ 20 %)

    private val feedColors = listOf(
        Color(0xFF2E7D32), // Vert
        Color(0xFF1565C0), // Bleu
        Color(0xFFEF6C00), // Orange
        Color(0xFFAD1457), // Rose/Magenta
        Color(0xFF6A1B9A), // Violet
        Color(0xFF00838F), // Cyan
        Color(0xFFD84315), // Orange foncé
        Color(0xFF4527A0), // Violet foncé
        Color(0xFF37474F), // Gris bleu
        Color(0xFFC2185B)  // Rose moyen
    )

    /** Couleur du [index]ᵉ aliment d'une ration, dans les graphiques et les documents. */
    fun getFeedColor(index: Int): Color = feedColors[index % feedColors.size]
}
