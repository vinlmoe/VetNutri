package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Data.AvisFabrication
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.MultiRationViewModel

// Mise en page, champs et repères visuels communs aux écrans de la fabrication d'un aliment.

/** Deux colonnes qui défilent chacune de leur côté sur un grand écran, l'une sous l'autre sinon. */
@Composable
internal fun DeuxPanneaux(
    cote: Boolean,
    partGauche: Float,
    gauche: @Composable ColumnScope.() -> Unit,
    droite: @Composable ColumnScope.() -> Unit
) {
    if (cote) Row(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ColonneDefilante(Modifier.weight(partGauche).fillMaxHeight(), gauche)
        ColonneDefilante(Modifier.weight(1f - partGauche).fillMaxHeight(), droite)
    }
    else ColonneDefilante(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        gauche()
        droite()
    }
}

/** Colonne qui défile, ses blocs espacés comme dans tout l'atelier. */
@Composable
internal fun ColonneDefilante(modifier: Modifier, contenu: @Composable ColumnScope.() -> Unit) = Column(
    modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
    content = contenu
)

/** Carte sans ombre, à filet : rouge quand la saisie qu'elle contient n'est pas [valable]. */
@Composable
internal fun CarteFilet(
    valable: Boolean = true, modifier: Modifier = Modifier, contenu: @Composable () -> Unit
) = Card(
    modifier.fillMaxWidth(),
    elevation = 0.dp,
    border = BorderStroke(1.dp, if (valable) VetNutriColors.Filet else MaterialTheme.colors.error.copy(alpha = 0.5f)),
    content = contenu
)

/** Bloc de réglages de l'atelier. */
@Composable
internal fun Panneau(contenu: @Composable ColumnScope.() -> Unit) = CarteFilet {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = contenu)
}

/** Carte à titre des onglets de résultat. */
@Composable
internal fun CarteResultat(titre: String, aide: String? = null, contenu: @Composable ColumnScope.() -> Unit) =
    CarteFilet {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TitreSection(titre, aide)
            contenu()
        }
    }

/** « Annuler » et l'action du dialogue ; [onValider] ferme lui-même le dialogue. */
@Composable
internal fun BoutonsDialogue(action: String, actif: Boolean, onDismiss: () -> Unit, onValider: () -> Unit) {
    TextButton(onClick = onDismiss) { Text(translate("general.cancel")) }
    BoutonPrincipal(onClick = onValider, enabled = actif) { Text(action) }
}

/** Texte tapé d'une grandeur ; vide accepté si [facultatif], sinon lu NaN comme un texte illisible. */
private class TexteMesure(valeur: Double?, private val facultatif: Boolean) {
    var texte by mutableStateOf(valeur?.let { nombreCourt(it, 4) } ?: "")
        private set

    val illisible: Boolean
        get() = lire()?.isNaN() == true

    fun taper(nouveau: String): Double? {
        texte = nouveau
        return lire()
    }

    private fun lire(): Double? = when {
        texte.isNotBlank() -> MultiRationViewModel.nombre(texte)
        facultatif -> null
        else -> Double.NaN
    }
}

/**
 * Champ décimal, vide accepté si [facultatif]. Le texte tapé reste tel quel ; [cle] le fait relire
 * (autre élément, ou valeurs remplacées par une action).
 */
@Composable
internal fun ChampMesure(
    libelle: String,
    valeur: Double?,
    cle: Any?,
    modifier: Modifier = Modifier,
    facultatif: Boolean = false,
    invalide: Boolean = false,
    onValeur: (Double?) -> Unit
) {
    val saisie = remember(cle) { TexteMesure(valeur, facultatif) }
    ChampTexte(
        value = saisie.texte,
        onValueChange = { onValeur(saisie.taper(it)) },
        label = { Text(libelle, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        isError = invalide || saisie.illisible,
        textStyle = LocalTextStyle.current.copy(fontSize = 14.sp),
        modifier = modifier
    )
}

/** Case facultative d'un tableau : la colonne porte le [libelle], lu par les lecteurs d'écran. */
@Composable
internal fun CelluleMesure(
    libelle: String,
    valeur: Double?,
    cle: Any?,
    modifier: Modifier,
    invalide: Boolean,
    onValeur: (Double?) -> Unit
) {
    val saisie = remember(cle) { TexteMesure(valeur, facultatif = true) }
    val source = remember { MutableInteractionSource() }
    val active by source.collectIsFocusedAsState()
    val encre = MaterialTheme.colors.onSurface
    val filet = when {
        invalide || saisie.illisible -> MaterialTheme.colors.error
        active -> VetNutriColors.Primary
        else -> Color(0x42000000)
    }
    BasicTextField(
        value = saisie.texte,
        onValueChange = { onValeur(saisie.taper(it)) },
        singleLine = true,
        interactionSource = source,
        textStyle = LocalTextStyle.current.copy(fontSize = 14.sp, textAlign = TextAlign.End, color = encre),
        cursorBrush = SolidColor(VetNutriColors.Primary),
        modifier = modifier.height(40.dp).semantics { contentDescription = libelle },
        decorationBox = { champ ->
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier.border(if (active) 2.dp else 1.dp, filet, RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp)
            ) { champ() }
        }
    )
}

/** Flèche d'un bloc qui se déplie. */
@Composable
internal fun IconeDepli(ouvert: Boolean, modifier: Modifier = Modifier) = Icon(
    if (ouvert) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
    contentDescription = null,
    modifier = modifier
)

/** Coche verte ou alerte rouge, lue par les lecteurs d'écran. */
@Composable
internal fun IconeConformite(respecte: Boolean) = Icon(
    iconeConformite(respecte),
    contentDescription = translate(
        if (respecte) "fabrication.conformite.respecte" else "fabrication.conformite.manque"
    ),
    tint = couleurConformite(respecte),
    modifier = Modifier.size(16.dp)
)

internal fun iconeConformite(respecte: Boolean): ImageVector =
    if (respecte) Icons.Default.CheckCircle else Icons.Default.Warning

internal fun couleurConformite(respecte: Boolean): Color =
    if (respecte) VetNutriColors.Conforme else VetNutriColors.HorsLimites

internal val AvisFabrication.icone: ImageVector
    get() = if (alerte) Icons.Default.Warning else Icons.Default.Info

internal val AvisFabrication.couleur: Color
    get() = if (alerte) VetNutriColors.Avertissement else VetNutriColors.PrimaryVariant

/** À la place des courbes et des résultats tant qu'une étape du procédé est illisible. */
@Composable
internal fun ProcedeInvalide() = Text(
    translate("fabrication.erreur.etapeInvalide"),
    fontSize = 13.sp,
    color = MaterialTheme.colors.error,
    modifier = Modifier.padding(16.dp)
)

/** Rang de l'étape, le même dans la saisie, le diagramme et les courbes. */
@Composable
internal fun NumeroEtape(numero: Int, couleur: Color = VetNutriColors.Primary) = Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier.size(24.dp).clip(CircleShape).background(couleur)
) { Text(numero.toString(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }

private val teinteFroide = Color(0xFFFBE3D6)
private val teinteBrulante = Color(0xFFC4490E)

/** Chaleur du produit : une seule teinte, du clair (froid) au soutenu (stérilisation). */
internal fun teinteChaleur(temperature: Double): Color {
    val part = ((temperature - 20.0) / 110.0).coerceIn(0.0, 1.0).toFloat()
    fun entre(froid: Float, brulant: Float) = froid + (brulant - froid) * part
    return Color(
        entre(teinteFroide.red, teinteBrulante.red),
        entre(teinteFroide.green, teinteBrulante.green),
        entre(teinteFroide.blue, teinteBrulante.blue)
    )
}

/** Teintes dans l'ordre fixe d'une palette vérifiée pour les daltoniens ; huit courbes au plus. */
internal val teintesCourbes = listOf(
    Color(0xFF257DE0), Color(0xFFF47230), Color(0xFF00B894), Color(0xFFF2A600),
    Color(0xFFEE7FAC), Color(0xFF008A17), Color(0xFF6A4CE2), Color(0xFFEC4647)
)

/** Barre d'une grandeur : une seule teinte, la valeur est toujours écrite à côté. */
@Composable
internal fun BarreGrandeur(part: Float, couleur: Color = teintesCourbes[0]) {
    Box(Modifier.fillMaxWidth().height(6.dp).padding(vertical = 1.dp)) {
        if (part > 0f) Box(
            Modifier.fillMaxWidth(part.coerceIn(0.004f, 1f)).fillMaxHeight()
                .background(couleur, RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
        )
    }
}
