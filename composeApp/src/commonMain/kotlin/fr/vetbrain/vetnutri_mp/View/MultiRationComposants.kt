package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.LocalTextStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Tab
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.AdaptiveTabRow
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.formaterQuantite
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.ViewModel.MultiRationViewModel
import kotlin.math.round

/** Lignes affichées d'emblée dans les listes longues (scénarios, combinaisons). */
private const val LIGNES_PAR_PAGE = 30

internal val GrisNonEvaluable = Color(0xFFB0B7B7)

/** Entier aux milliers séparés par une espace. */
internal fun formaterEntier(n: Long): String = n.toString().reversed().chunked(3).joinToString(" ").reversed()

/** Part entière de [n] dans [total] ; null sans total. */
internal fun partEnPourcent(n: Int, total: Int): String? =
    if (total <= 0) null else pourcent(round(100.0 * n / total).toInt())

/** Texte secondaire d'une ligne de liste ou de tableau. */
@Composable
internal fun TexteGris(texte: String, modifier: Modifier = Modifier, taille: TextUnit = 12.sp) =
    Text(texte, modifier, color = couleurDiscrete(), fontSize = taille)

/** Explication sous un titre ou un champ. */
@Composable
internal fun Aide(texte: String) = Text(texte, fontSize = 11.sp, color = couleurDiscrete(), lineHeight = 15.sp)

/** Titre de section d'un panneau, son [action] à droite et son [aide] dessous. */
@Composable
internal fun TitreSection(texte: String, aide: String? = null, action: @Composable RowScope.() -> Unit = {}) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                texte, Modifier.weight(1f), VetNutriColors.PrimaryVariant, fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
            action()
        }
        if (aide != null) Aide(aide)
    }
}

/** État ou avertissement sur une ligne, à la couleur de son icône. */
@Composable
internal fun LigneEtat(icone: ImageVector, texte: String, couleur: Color) {
    Row(Modifier.padding(vertical = 1.dp), verticalAlignment = Alignment.Top) {
        Icon(icone, contentDescription = null, tint = couleur, modifier = Modifier.size(15.dp).padding(top = 1.dp))
        Spacer(Modifier.width(6.dp))
        Text(texte, fontSize = 12.sp, color = couleur)
    }
}

/** Chiffre clé d'un résultat : son titre au-dessus, son [detail] à côté. */
@Composable
internal fun Indicateur(
    titre: String,
    valeur: String,
    detail: String?,
    couleur: Color = VetNutriColors.PrimaryVariant
) {
    val forme = RoundedCornerShape(8.dp)
    Column(
        Modifier.widthIn(min = 150.dp)
            .background(MaterialTheme.colors.surface, forme)
            .border(1.dp, VetNutriColors.Filet, forme)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        TexteGris(titre, taille = 11.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(valeur, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = couleur)
            if (detail != null) TexteGris(detail, Modifier.padding(start = 6.dp, bottom = 3.dp), 11.sp)
        }
    }
}

/** Terme d'un produit (« 3 poids »), relié aux autres par des [Signe]. */
@Composable
internal fun Facteur(texte: String) {
    val forme = RoundedCornerShape(10.dp)
    Text(
        texte,
        fontSize = 11.sp,
        modifier = Modifier.background(MaterialTheme.colors.surface, forme)
            .border(1.dp, VetNutriColors.Filet, forme)
            .padding(horizontal = 7.dp, vertical = 2.dp)
    )
}

@Composable
internal fun Signe(texte: String) = TexteGris(texte, Modifier.padding(top = 2.dp), 11.sp)

/** Bouton sans fond des listes et panneaux serrés. */
@Composable
internal fun PetitBouton(
    texte: String,
    icone: ImageVector? = null,
    actif: Boolean = true,
    couleur: Color = Color.Unspecified,
    onClick: () -> Unit
) = TextButton(onClick = onClick, enabled = actif) {
    if (icone != null) {
        Icon(icone, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
    }
    Text(texte, fontSize = 12.sp, color = couleur)
}

/** Puce cliquable active ou barrée (besoins pris en compte). */
@Composable
internal fun PuceBascule(texte: String, actif: Boolean, onClick: () -> Unit) {
    val forme = RoundedCornerShape(14.dp)
    Text(
        texte,
        fontSize = 12.sp,
        color = if (actif) VetNutriColors.PrimaryVariant else couleurDiscrete(),
        textDecoration = if (actif) null else TextDecoration.LineThrough,
        modifier = Modifier.clip(forme)
            .background(if (actif) VetNutriColors.Primary.copy(alpha = 0.12f) else Color.Transparent)
            .border(1.dp, if (actif) VetNutriColors.Primary.copy(alpha = 0.4f) else VetNutriColors.Filet, forme)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

/** Onglets d'un panneau ; un point rouge signale ceux qui sont [incomplets]. */
@Composable
internal fun OngletsMultiration(
    titres: List<String>,
    choisi: Int,
    onChoisir: (Int) -> Unit,
    fond: Color,
    largeurMinimale: Dp,
    incomplets: Set<Int> = emptySet()
) = AdaptiveTabRow(choisi, titres.size, backgroundColor = fond, minTabWidth = largeurMinimale) {
    titres.forEachIndexed { i, titre ->
        Tab(
            selected = choisi == i,
            onClick = { onChoisir(i) },
            selectedContentColor = VetNutriColors.Primary,
            unselectedContentColor = couleurDiscrete(),
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(titre, fontSize = 13.sp, maxLines = 1, softWrap = false)
                    if (i in incomplets) Box(
                        Modifier.padding(start = 4.dp).size(7.dp).clip(CircleShape)
                            .background(MaterialTheme.colors.error)
                    )
                }
            }
        )
    }
}

/** Premiers [elements] d'une liste longue, la suite à la demande ; [cle] revient au début. */
@Composable
internal fun <T> ListeParPages(elements: List<T>, cle: Any, ligne: @Composable (rang: Int, element: T) -> Unit) {
    var limite by remember(cle) { mutableStateOf(LIGNES_PAR_PAGE) }
    elements.take(limite).forEachIndexed { i, element -> ligne(i, element) }
    val reste = elements.size - limite
    if (reste > 0) PetitBouton(translate("multiration.afficherPlus", "$reste")) { limite += LIGNES_PAR_PAGE }
}

/** Barre de progression du calcul : scénarios traités, pourcentage et annulation. */
@Composable
internal fun BarreProgressionCalcul(enCours: MultiRationViewModel.Progression, onAnnuler: () -> Unit) {
    val part = if (enCours.total > 0) enCours.faits.toFloat() / enCours.total else 0f
    LinearProgressIndicator(
        progress = part,
        color = VetNutriColors.Primary,
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        val faits = formaterEntier(enCours.faits.toLong())
        val total = formaterEntier(enCours.total.toLong())
        Text(
            "${translate("multiration.progression", faits, total)} · ${pourcent((part * 100).toInt())}",
            fontSize = 12.sp,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onAnnuler) { Text(translate("general.cancel")) }
    }
}

/** Champ d'un nombre des panneaux de configuration. */
@Composable
private fun ChampCompact(
    label: String,
    texte: String,
    onTexte: (String) -> Unit,
    erreur: Boolean,
    modifier: Modifier,
    lignesDuLabel: Int = Int.MAX_VALUE
) = ChampTexte(
    value = texte,
    onValueChange = onTexte,
    label = { Text(label, fontSize = 11.sp, maxLines = lignesDuLabel, overflow = TextOverflow.Ellipsis) },
    singleLine = true,
    isError = erreur,
    textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
    modifier = modifier
)

/** Nombre obligatoire, gardé comme il est tapé. */
@Composable
internal fun ChampNombre(label: String, valeur: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) =
    ChampCompact(label, valeur, onChange, MultiRationViewModel.nombre(valeur).isNaN(), modifier)

/** Nombre obligatoire qui garde la saisie en cours ; [cle] réinitialise le texte (nutriment changé). */
@Composable
internal fun ChampDecimal(
    label: String,
    valeur: Double,
    cle: Any?,
    onValide: (Double) -> Unit,
    modifier: Modifier = Modifier
) {
    var texte by remember(cle) { mutableStateOf(formaterQuantite(valeur)) }
    ChampCompact(
        label, texte,
        onTexte = {
            texte = it
            nombrePositif(it)?.let(onValide)
        },
        erreur = nombrePositif(texte) == null, modifier = modifier, lignesDuLabel = 1
    )
}

/** Nombre positif facultatif ; un champ vidé retire la valeur. */
@Composable
internal fun ChampVariable(label: String, valeur: Double?, onChange: (Double?) -> Unit) {
    var texte by remember { mutableStateOf(valeur?.let(::formaterQuantite).orEmpty()) }
    // Valeur changée ailleurs (configuration ouverte, autre espèce)
    LaunchedEffect(valeur) {
        if (nombrePositif(texte) != valeur) texte = valeur?.let(::formaterQuantite).orEmpty()
    }
    ChampCompact(
        label, texte,
        onTexte = {
            texte = it
            onChange(nombrePositif(it))
        },
        erreur = texte.isNotBlank() && nombrePositif(texte) == null, modifier = Modifier.fillMaxWidth()
    )
}

/** Nombre lu, null s'il est illisible ou négatif. */
private fun nombrePositif(texte: String): Double? = texte.enNombre()?.takeIf { it >= 0.0 }
