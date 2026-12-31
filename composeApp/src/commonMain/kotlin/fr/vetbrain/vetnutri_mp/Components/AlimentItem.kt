package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.quantiteEnUnites
import fr.vetbrain.vetnutri_mp.Data.quantiteVoisine
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import kotlinx.coroutines.delay

/** Au-dessus (en % de la matière brute), l'aliment est dit humide. */
private const val HUMIDITE_ALIMENT_HUMIDE = 15.0

/** Texte à 90 % : cartes des rations et de leurs aliments. */
internal fun TextStyle.reduit(): TextStyle = copy(fontSize = fontSize * 0.9f)

/** « 2 sachets (85 g/sachet) » ; null si l'aliment n'est pas conditionné en unités. */
private fun texteEnUnites(aliment: AlimentRation): String? {
    val (unite, nombre, masse) = aliment.quantiteEnUnites() ?: return null
    val cle = "alimentItem.unit.${unite.name.lowercase()}"
    val quantite = nombreCourt(nombre, 1)
    return when (unite) {
        ContEnum.ML, ContEnum.GEL -> translate(cle, quantite, masse.toString())
        else -> translate(cle, quantite, if (nombre > 1) "s" else "", masse.toString())
    }
}

private fun texteEnGrammes(aliment: AlimentRation): String =
    "${nombreCourt(aliment.quantite.coerceAtLeast(0.0), 1)} g"

/** Ration à coller dans un compte rendu ou un message : son nom, puis une ligne par aliment. */
fun genererTexteRationPressePapier(ration: Ration): String {
    val lignes = ration.alimentMutableList.map { aliment ->
        translate(
            "alimentItem.clipboardLine",
            aliment.aliment?.brand?.takeIf { it.isNotBlank() }?.let { "$it, " }.orEmpty(),
            aliment.aliment?.nom ?: translate("alimentItem.unnamedFood"),
            texteEnGrammes(aliment),
            texteEnUnites(aliment)?.let { " ($it)" }.orEmpty()
        )
    }
    return (listOf(translate("alimentItem.clipboardTitle", ration.name)) + lignes).joinToString("\n")
}

/**
 * Aliment d'une ration : nom, quantité réglable et composition. [onQuantitySaisie] suit la frappe (null : champ vide
 * ou valeur inchangée) ; [onAlimentSuivant] est appelé quand Entrée valide la quantité. [isReadOnly] (ration agrégée,
 * fiche fermée) masque modification et suppression ; [tactile] donne des cibles de 48 dp.
 */
@Composable
fun AlimentItem(
    aliment: AlimentRation,
    isEditing: Boolean,
    onStartEditing: () -> Unit,
    onQuantityChange: (Double) -> Unit,
    onFinishEditing: () -> Unit,
    onDelete: () -> Unit,
    feedColor: Color? = null,
    referenceEv: ReferenceEv? = null,
    isReadOnly: Boolean = false,
    onQuantitySaisie: (Double?) -> Unit = {},
    onAlimentSuivant: () -> Unit = onFinishEditing,
    tactile: Boolean = false,
    modifier: Modifier = Modifier
) {
    var compositionOuverte by remember { mutableStateOf(false) }
    val petit = MaterialTheme.typography.caption.reduit()

    Card(modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
        Column(Modifier.padding(AppSizes.paddingSmall)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                feedColor?.let { couleur ->
                    Box(Modifier.size(10.dp).background(couleur, MaterialTheme.shapes.small))
                    Spacer(Modifier.width(6.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = aliment.aliment?.nom ?: translate("commun.alimentSansNom"),
                        style = MaterialTheme.typography.body2.reduit(),
                        fontWeight = FontWeight.Medium
                    )
                    aliment.aliment?.let { MarqueEtHumidite(it) }
                }
                // Loin de la quantité, que l'on modifie sans cesse
                ActionsAliment(
                    onComposition = { compositionOuverte = true }.takeIf { aliment.aliment != null },
                    onSupprimer = onDelete.takeIf { !isReadOnly },
                    tactile = tactile
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = AppSizes.paddingXSmall),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(translate("alimentItem.quantityLabel"), style = petit)
                when {
                    isReadOnly -> Text(
                        texteEnGrammes(aliment),
                        style = MaterialTheme.typography.body2,
                        fontWeight = FontWeight.Medium
                    )
                    isEditing -> SaisieQuantite(
                        aliment = aliment,
                        onSaisie = onQuantitySaisie,
                        onQuantite = onQuantityChange,
                        onSuivant = onAlimentSuivant,
                        onFermer = onFinishEditing
                    )
                    else -> ReglageQuantite(aliment, tactile, onQuantite = onQuantityChange, onSaisir = onStartEditing)
                }
            }
            texteEnUnites(aliment)?.let {
                Text(
                    text = it,
                    style = petit,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }

    if (compositionOuverte) aliment.aliment?.let { alim ->
        IngredientCompositionDialog(alim, referenceEv = referenceEv, onDismiss = { compositionOuverte = false })
    }
}

/** La marque d'un aliment complet ou complémentaire, et « humide » ou « sec » si l'humidité est connue. */
@Composable
private fun MarqueEtHumidite(aliment: AlimentEv) {
    val style = MaterialTheme.typography.caption.reduit()
    Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)) {
        val marque = aliment.brand
        if (aliment.typeAliment?.industriel == true && !marque.isNullOrBlank()) {
            Text(marque, style = style, color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f))
        }
        aliment.getNutrient(NutrientMain.HUMIDITE)?.let { humidite ->
            val humide = humidite > HUMIDITE_ALIMENT_HUMIDE
            Text(
                text = translate(if (humide) "alimentItem.moist" else "alimentItem.dry"),
                style = style,
                color = if (humide) VetNutriColors.Primary else VetNutriColors.Secondary
            )
        }
    }
}

/** Composition et suppression ; [onComposition] null : bouton grisé, [onSupprimer] null : absent. */
@Composable
private fun ActionsAliment(onComposition: (() -> Unit)?, onSupprimer: (() -> Unit)?, tactile: Boolean) {
    val composition = translate("alimentItem.viewComposition")
    if (tactile) {
        MenuActions(
            listOfNotNull(
                ActionMenu(composition, AppIcons.Search, onComposition ?: {}, active = onComposition != null),
                onSupprimer?.let { ActionMenu(translate("alimentItem.remove"), Icons.Filled.Delete, it, danger = true) }
            )
        )
        return
    }
    BoutonIcone(AppIcons.Search, composition, VetNutriColors.Primary, 28.dp, onComposition)
    if (onSupprimer != null) {
        Spacer(Modifier.width(AppSizes.paddingSmall))
        BoutonIcone(Icons.Filled.Delete, translate(General.DELETE), VetNutriColors.Error, 28.dp, onSupprimer)
    }
}

/** Icône cliquable dans une [cible] de 28 ou 48 dp ; [onClick] null : bouton inactif. */
@Composable
private fun BoutonIcone(icone: ImageVector, description: String, teinte: Color, cible: Dp, onClick: (() -> Unit)?) {
    IconButton(onClick = onClick ?: {}, enabled = onClick != null, modifier = Modifier.size(cible)) {
        Icon(icone, description, Modifier.size(if (cible < 48.dp) 18.dp else 24.dp), teinte)
    }
}

/** Quantité au clavier : Entrée valide et passe à la suivante, « OK » valide, Échap abandonne. */
@Composable
private fun RowScope.SaisieQuantite(
    aliment: AlimentRation,
    onSaisie: (Double?) -> Unit,
    onQuantite: (Double) -> Unit,
    onSuivant: () -> Unit,
    onFermer: () -> Unit
) {
    var texte by remember(aliment.uuid, aliment.quantite) {
        mutableStateOf(aliment.quantite.coerceAtLeast(0.0).toString())
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(50) // le champ doit être posé avant de recevoir le focus
        focus.requestFocus()
    }
    // Champ vide : quantité inchangée
    val valider = { onQuantite((texte.enNombre() ?: aliment.quantite).coerceAtLeast(0.0)) }
    val validerEtContinuer = {
        valider()
        onSuivant()
    }
    BasicNumberTextField(
        value = texte,
        onValueChange = { saisie ->
            texte = saisie
            onSaisie(saisie.enNombre()?.takeIf { it != aliment.quantite })
        },
        modifier = Modifier.weight(1f).height(40.dp).onPreviewKeyEvent { touche ->
            if (touche.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (touche.key) {
                Key.Enter -> validerEtContinuer()
                Key.Escape -> onFermer()
                else -> return@onPreviewKeyEvent false
            }
            true
        },
        focusRequester = focus,
        selectAllOnFocus = true,
        imeAction = ImeAction.Next,
        keyboardActions = KeyboardActions(onNext = { validerEtContinuer() })
    )
    Button(
        onClick = {
            valider()
            onFermer()
        },
        colors = ButtonDefaults.buttonColors(VetNutriColors.Primary, VetNutriColors.OnPrimary),
        modifier = Modifier.padding(start = AppSizes.paddingSmall)
    ) { Text(translate(General.OK), style = MaterialTheme.typography.caption.reduit()) }
}

/** « − 120 g + » : les boutons règlent la quantité par pas, le milieu l'ouvre à la saisie. */
@Composable
private fun ReglageQuantite(
    aliment: AlimentRation,
    tactile: Boolean,
    onQuantite: (Double) -> Unit,
    onSaisir: () -> Unit
) {
    val quantite = aliment.quantite
    val nom = aliment.aliment?.nom.orEmpty()
    val cible = if (tactile) 48.dp else 28.dp
    val diminuable = quantite > 0.0
    Row(verticalAlignment = Alignment.CenterVertically) {
        BoutonIcone(
            Icons.Filled.Remove,
            translate("alimentItem.decrease", nom),
            VetNutriColors.Primary.copy(alpha = if (diminuable) 1f else 0.4f),
            cible,
            { onQuantite(quantiteVoisine(quantite, augmenter = false)) }.takeIf { diminuable }
        )
        val description = translate("alimentItem.editQuantity")
        Row(
            modifier = Modifier.heightIn(min = cible)
                .semantics { contentDescription = description }
                .clickable(role = Role.Button, onClick = onSaisir)
                .padding(horizontal = AppSizes.paddingXSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(texteEnGrammes(aliment), style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium)
            Icon(Icons.Filled.Edit, null, Modifier.size(14.dp), VetNutriColors.Secondary)
        }
        BoutonIcone(
            Icons.Filled.Add,
            translate("alimentItem.increase", nom),
            VetNutriColors.Primary,
            cible,
            { onQuantite(quantiteVoisine(quantite, augmenter = true)) }
        )
    }
}
