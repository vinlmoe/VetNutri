package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Data.CritereBareme
import fr.vetbrain.vetnutri_mp.Data.TypeCritereNotation
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.ConsultationItem

/** Versions du barème ou imports précédents montrés, du plus récent au plus ancien. */
internal const val HISTORIQUE_MONTRE = 6

/** Points ou mesure au centième, sans décimale inutile : 5, 0.6, 12.75. */
internal fun pts(v: Double): String = nombreCourt(v, 2)

/** Nom traduit d'un nutriment désigné par son label interne. */
internal fun nomDuNutriment(label: String): String =
    NutrientResolver.AllNutrientResolver(label)?.let { nomTraduitNutriment(it) } ?: label

/** Nutriments présents dans les [copies], par nom : label interne → nom traduit et unité. */
internal fun nutrimentsDesCopies(copies: List<ConsultationItem>): Map<String, String> =
    copies.flatMap { it.rations }.flatMapTo(mutableSetOf()) { it.nutrientValues.keys }
        .map { label ->
            val nutriment = NutrientResolver.AllNutrientResolver(label)
            label to (nutriment?.let { "${nomTraduitNutriment(it)} (${uniteLisible(it.unite)})" } ?: label)
        }
        .sortedBy { (_, nom) -> nom.lowercase() }
        .toMap()

internal fun libelleCritere(critere: CritereBareme): String = when (critere.type) {
    TypeCritereNotation.NUTRIMENT -> nomDuNutriment(critere.libelle)
    TypeCritereNotation.PERSONNALISE -> critere.libelle
    else -> translate("notation.critere.${critere.type.name}")
}

/** Contenu d'un bouton : une icône, puis son texte. */
@Composable
internal fun IconeEtTexte(
    icone: ImageVector,
    texte: String,
    tailleIcone: Dp = 16.dp,
    ecart: Dp = 4.dp,
    taille: TextUnit = TextUnit.Unspecified
) {
    Icon(icone, contentDescription = null, modifier = Modifier.size(tailleIcone))
    Spacer(Modifier.width(ecart))
    Text(texte, fontSize = taille)
}

/** Version enregistrée (barème, import), à recharger. */
@Composable
internal fun LigneHistorique(texte: String, onCharger: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(texte, fontSize = 12.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onCharger) {
            Text(translate("auto.view.crossconsultationgradingview.charger"), fontSize = 12.sp)
        }
    }
}
