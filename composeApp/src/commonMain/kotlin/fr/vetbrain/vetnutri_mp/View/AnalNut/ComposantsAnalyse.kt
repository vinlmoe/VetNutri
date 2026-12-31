package fr.vetbrain.vetnutri_mp.View.AnalNut

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.TooltipArea
import fr.vetbrain.vetnutri_mp.Data.ConformiteResult
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.NiveauBorne
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.ValeurNutritionnelle
import fr.vetbrain.vetnutri_mp.Data.analyserValeursNutritionnellesRation
import fr.vetbrain.vetnutri_mp.Data.analyserValeursNutritionnellesRationAvecEquations
import fr.vetbrain.vetnutri_mp.Data.grouperNutrimentsParCategorie
import fr.vetbrain.vetnutri_mp.Data.obtenirTitreCategorie
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Cartes de nutriments par ligne. */
private const val CARTES_PAR_LIGNE = 3

/** Apports de la ration en tous les nutriments ; sans référentiel, aucune équation ne s'applique. */
internal suspend fun analyserTout(
    ration: Ration,
    reference: ReferenceEv?,
    equations: EquationSource?
): Map<String, ValeurNutritionnelle> =
    if (reference == null || equations == null) analyserValeursNutritionnellesRation(ration)
    else analyserValeursNutritionnellesRationAvecEquations(ration, equations, reference)

/** Apports à [garder], par code de catégorie, dans l'ordre d'affichage. */
internal fun parCategorie(
    valeurs: Map<String, ValeurNutritionnelle>,
    garder: (ValeurNutritionnelle) -> Boolean
): Map<String, List<ValeurNutritionnelle>> =
    grouperNutrimentsParCategorie(valeurs.filterValues(garder)).mapValues { (_, paires) -> paires.map { it.second } }

/** Volet affiché d'une analyse (apports ou composition) ; un clic passe à l'autre, l'[infobulle] le dit. */
@Composable
internal fun BadgeVolet(texte: String, couleur: Color, infobulle: String, onClick: (() -> Unit)?) {
    TooltipArea(tooltip = infobulle) {
        Surface(
            modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
            color = couleur.copy(alpha = 0.15f),
            shape = MaterialTheme.shapes.small
        ) {
            Text(
                text = texte,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                style = MaterialTheme.typography.overline,
                fontWeight = FontWeight.Bold,
                color = couleur,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/** Menu d'[options] dont la [choisie] est cochée, ouvert par son [ancre]. */
@Composable
internal fun <T> MenuAOptions(
    options: List<T>,
    choisie: T,
    libelle: (T) -> String,
    onChoix: (T) -> Unit,
    couleur: Color = VetNutriColors.Primary,
    ancre: @Composable (ouvrir: () -> Unit) -> Unit
) {
    var ouvert by remember { mutableStateOf(false) }
    Box {
        ancre { ouvert = true }
        DropdownMenu(expanded = ouvert, onDismissRequest = { ouvert = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    onClick = {
                        ouvert = false
                        onChoix(option)
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)
                    ) {
                        Text(libelle(option), style = MaterialTheme.typography.body2)
                        if (option == choisie) {
                            Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = couleur)
                        }
                    }
                }
            }
        }
    }
}

/** Attente du calcul d'une analyse. */
@Composable
internal fun AnalyseEnCours() {
    Box(Modifier.fillMaxWidth().padding(AppSizes.paddingSmall), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

/**
 * Nutriments rangés par catégorie, sous le titre de chacune. Sur téléphone la page défile déjà : la liste y garde une
 * hauteur finie.
 */
@Composable
internal fun ListeParCategorie(
    categories: Map<String, List<ValeurNutritionnelle>>,
    isLargeView: Boolean,
    enTete: LazyListScope.() -> Unit = {},
    nutriments: LazyListScope.(List<ValeurNutritionnelle>) -> Unit
) {
    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
        modifier = Modifier.fillMaxWidth().then(if (isLargeView) Modifier.fillMaxHeight() else Modifier.height(400.dp))
    ) {
        enTete()
        categories.forEach { (categorie, valeurs) ->
            item { TitreCategorie(obtenirTitreCategorie(categorie)) }
            nutriments(valeurs)
        }
    }
}

@Composable
private fun TitreCategorie(titre: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = 2.dp,
        backgroundColor = VetNutriColors.Primary.copy(alpha = 0.1f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(AppSizes.paddingSmall),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FiletDeTitre()
            Text(
                text = titre,
                style = MaterialTheme.typography.subtitle2,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary,
                modifier = Modifier.padding(horizontal = AppSizes.paddingSmall)
            )
            FiletDeTitre()
        }
    }
}

@Composable
private fun RowScope.FiletDeTitre() =
    Divider(Modifier.weight(1f).height(1.dp), color = VetNutriColors.Primary.copy(alpha = 0.3f))

/** Une [carte] par nutriment, trois par ligne et de même largeur. */
@Composable
internal fun GrilleDeCartes(
    valeurs: List<ValeurNutritionnelle>,
    carte: @Composable (ValeurNutritionnelle, Modifier) -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)) {
        valeurs.chunked(CARTES_PAR_LIGNE).forEach { ligne ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)) {
                ligne.forEach { carte(it, Modifier.weight(1f)) }
                repeat(CARTES_PAR_LIGNE - ligne.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Carte d'un nutriment : son nom, suivi de son [statut], et sa valeur. */
@Composable
internal fun CarteNutriment(
    nom: String,
    valeur: String,
    modifier: Modifier = Modifier,
    couleurValeur: Color = MaterialTheme.colors.onSurface,
    statut: @Composable RowScope.() -> Unit = {}
) {
    Card(modifier, elevation = AppSizes.elevationSmall, backgroundColor = MaterialTheme.colors.surface) {
        Column(Modifier.padding(AppSizes.paddingXSmall), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = nom,
                    style = MaterialTheme.typography.caption,
                    fontWeight = FontWeight.Bold,
                    color = VetNutriColors.Primary,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
                statut()
            }
            Text(valeur, style = MaterialTheme.typography.overline, color = couleurValeur, maxLines = 2)
        }
    }
}

/**
 * Flèche d'un seuil franchi, vers le bas pour une carence : double pour un minimum ou un maximum du référentiel, simple
 * pour un optimum ou une maladie, grise quand l'alerte passe au second plan ([attenuee]).
 */
@Composable
internal fun FlecheConformite(conformite: ConformiteResult, attenuee: Boolean, espace: Dp) {
    val double = conformite.niveau == NiveauBorne.CRITIQUE
    val couleur = when {
        attenuee -> Color.Gray.copy(alpha = 0.6f)
        conformite.niveau == NiveauBorne.MALADIE -> conformite.niveau.couleur
        else -> VetNutriColors.Error
    }
    Row(horizontalArrangement = Arrangement.spacedBy(espace)) {
        repeat(if (double) 2 else 1) {
            Icon(
                imageVector = if (conformite.carence) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward,
                contentDescription = conformite.description,
                tint = couleur,
                modifier = Modifier.size(if (double) 10.dp else 12.dp)
            )
        }
    }
}
