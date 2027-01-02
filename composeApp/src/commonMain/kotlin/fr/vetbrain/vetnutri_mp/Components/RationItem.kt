package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Functions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.RationAggregator
import fr.vetbrain.vetnutri_mp.Enumer.RationAnalysisScope
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Evolutive
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Ration as RationKeys

/**
 * Une ration de la liste, ou une étape de plan évolutif ([estEtape]) rangée sous elle, sans coefficient. Une action
 * null n'est pas proposée ; [lectureSeule] (cas reçu, copie notée) ne garde que la synthèse du plan ; [tactile]
 * (écran touché du doigt) range les actions, en toutes lettres, dans un seul bouton de 48 dp.
 */
@Composable
fun RationItem(
    ration: Ration,
    isSelected: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDuplicate: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    estEtape: Boolean = false,
    onAjouterEtape: (() -> Unit)? = null,
    onSynthesePlan: (() -> Unit)? = null,
    lectureSeule: Boolean = false,
    tactile: Boolean = false
) = CarteRation(isSelected, onClick, modifier) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXXSmall)) {
        Titre(ration.name, isSelected)
        if (estEtape) SousTitre(translate(Evolutive.STEP_SUBTITLE), VetNutriColors.Secondary)
        else SousTitre(
            texte = translate(if (ration.actual) RationKeys.ACTUAL else RationKeys.PROPOSED),
            couleur = couleurRation(ration.actual),
            suite = translate("ration.coefficientFormat", TextUtils.formatDecimal(ration.coef, 2))
        )
    }
    val actions = buildList {
        fun ajouter(couleur: Color, cle: String, icone: ImageVector, danger: Boolean = false, action: () -> Unit) {
            add(ActionMenu(translate(cle), icone, action, danger = danger) to couleur)
        }
        onSynthesePlan?.let { ajouter(VetNutriColors.Primary, Evolutive.PLAN_SUMMARY, AppIcons.Analytics, action = it) }
        if (!lectureSeule) {
            onAjouterEtape?.let {
                ajouter(VetNutriColors.Primary, Evolutive.ADD_STEP_TO, Icons.Filled.Add, action = it)
            }
            onDuplicate?.let {
                ajouter(VetNutriColors.Secondary, "ration.duplicateAction", Icons.Filled.ContentCopy, action = it)
            }
            ajouter(VetNutriColors.Secondary, General.EDIT, Icons.Filled.Edit, action = onEdit)
            ajouter(VetNutriColors.Error, General.DELETE, Icons.Filled.Delete, danger = true, action = onDelete)
        }
    }
    if (tactile) MenuActions(actions.map { it.first })
    else Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)) {
        actions.forEach { (action, couleur) ->
            // À l'écart : un clic à côté de « Modifier » ne supprime pas
            if (action.danger) Spacer(Modifier.width(AppSizes.paddingMedium))
            IconButton(onClick = action.action, modifier = Modifier.size(AppSizes.iconSizeSmall)) {
                Icon(action.icone, contentDescription = action.libelle, tint = couleur)
            }
        }
    }
}

/**
 * Un groupe de rations (actuelles ou proposées) analysé comme une ration unique : la sélectionner fait la moyenne de
 * ses [rations], chacune pesant son coefficient.
 */
@Composable
fun RationGroupItem(
    scope: RationAnalysisScope,
    rations: List<Ration>,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) = CarteRation(isSelected, onClick, modifier) {
    val couleur = couleurRation(scope.cibleRationsActuelles)
    Icon(
        Icons.Filled.Functions,
        contentDescription = null,
        tint = couleur,
        modifier = Modifier.size(AppSizes.iconSizeSmall)
    )
    Spacer(Modifier.width(AppSizes.paddingXSmall))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXXSmall)) {
        Titre(RationAggregator.nomGroupe(scope), isSelected, couleur)
        val coefficients = TextUtils.formatDecimal(RationAggregator.sommeCoefficients(rations), 2)
        SousTitre(
            texte = translate(RationKeys.GROUP_RATION_COUNT, rations.size.toString()),
            couleur = couleur,
            suite = translate(RationKeys.GROUP_TOTAL_COEF, coefficients)
        )
    }
}

private fun couleurRation(actuelle: Boolean): Color =
    if (actuelle) VetNutriColors.RationActuelle else VetNutriColors.Secondary

/** Carte cliquable, teintée et relevée quand elle est choisie. */
@Composable
private fun CarteRation(
    choisie: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    contenu: @Composable RowScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick),
        elevation = if (choisie) AppSizes.elevationMedium else AppSizes.elevationSmall,
        backgroundColor = if (choisie) VetNutriColors.Primary.copy(alpha = 0.1f) else MaterialTheme.colors.surface
    ) {
        Row(
            modifier = Modifier.padding(AppSizes.paddingSmall),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            content = contenu
        )
    }
}

@Composable
private fun Titre(texte: String, choisie: Boolean, couleur: Color = Color.Unspecified) = Text(
    text = texte,
    style = MaterialTheme.typography.subtitle1.reduit(),
    color = couleur,
    fontWeight = if (choisie) FontWeight.Bold else FontWeight.Normal
)

/** Deuxième ligne de la carte ; [suite], le coefficient, en gris. */
@Composable
private fun SousTitre(texte: String, couleur: Color, suite: String? = null) {
    val style = MaterialTheme.typography.caption.reduit()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(texte, style = style, color = couleur)
        if (suite != null) {
            Spacer(Modifier.width(AppSizes.paddingXSmall))
            Text(suite, style = style, color = Color.Gray)
        }
    }
}
