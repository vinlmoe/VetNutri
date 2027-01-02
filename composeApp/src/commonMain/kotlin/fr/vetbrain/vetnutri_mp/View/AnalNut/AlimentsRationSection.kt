package fr.vetbrain.vetnutri_mp.View.AnalNut

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.Balance
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.ActionMenu
import fr.vetbrain.vetnutri_mp.Components.AlimentItem
import fr.vetbrain.vetnutri_mp.Components.CenteredMessage
import fr.vetbrain.vetnutri_mp.Components.IconWithTooltip
import fr.vetbrain.vetnutri_mp.Components.LocalEcranTactile
import fr.vetbrain.vetnutri_mp.Components.MenuActions
import fr.vetbrain.vetnutri_mp.Components.genererTexteRationPressePapier
import fr.vetbrain.vetnutri_mp.Data.AlimentRation
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.raisonAjustementImpossible
import fr.vetbrain.vetnutri_mp.Data.rolesProposes
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Ration as RationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.rememberCopierTexte
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import kotlinx.coroutines.launch

/**
 * Aliments d'une ration, leurs quantités et les actions sur sa composition. Sans [onOpenRecipeDialog] ni
 * [onSaveRecipe], pas de recettes ; [isReadOnly] : ration virtuelle ou fiche verrouillée. [annoncerAjustement] : dit
 * qu'un ajustement rapide a réussi, si l'appelant ne le fait pas.
 */
@Composable
internal fun SectionAlimentsRation(
    ration: Ration,
    besoins: ContexteBesoins,
    equations: EquationSource?,
    onAddAliment: () -> Unit,
    onMultiNutrientAdjustment: () -> Unit,
    onUpdateAliments: (Ration, List<AlimentRation>) -> Unit,
    onUpdateQuantite: (alimentId: String, quantite: Double) -> Unit,
    onRemoveAliment: (alimentId: String) -> Unit,
    showSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenRecipeDialog: (() -> Unit)? = null,
    onSaveRecipe: (() -> Unit)? = null,
    isExamMode: Boolean = false,
    isCompact: Boolean = false,
    isReadOnly: Boolean = false,
    annoncerAjustement: Boolean = false
) {
    val tactile = isCompact || LocalEcranTactile.current
    var editingAlimentId by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()
    val copierTexte = rememberCopierTexte()

    // Quantité tapée et pas encore validée : enregistrée quand on passe à autre chose.
    // Pas à la perte du focus : refermer le champ pendant un clic décalerait la liste sous le pointeur
    val saisie = remember { SaisieQuantite() }
    SideEffect { saisie.suivre(ration.uuid, onUpdateQuantite) }
    DisposableEffect(ration.uuid) {
        onDispose {
            saisie.valider()
            editingAlimentId = null
        }
    }

    /** Ration affichée, avec la saisie en attente, qui vient d'être enregistrée. */
    fun rationApresSaisie(): Ration {
        val (id, quantite) = saisie.valider() ?: return ration
        editingAlimentId = null
        return ration.copy(
            alimentMutableList = ration.alimentMutableList
                .map { if (it.uuid == id) it.copy(quantite = quantite) else it }.toMutableList()
        )
    }

    /** Lance un ajustement, ou dit ce qui manque pour connaître le besoin énergétique. */
    fun siAjustable(ajuster: () -> Unit) {
        val references = listOfNotNull(besoins.reference) + besoins.maladies
        val raison = raisonAjustementImpossible(besoins.besoinCible, besoins.besoinStandard, references)
        if (raison == null) ajuster() else showSnackbar(raison)
    }

    /** Ajuste les quantités, chaque aliment couvrant le nutriment que sa composition suggère. */
    fun ajusterRapidement() {
        val saisieFaite = rationApresSaisie()
        val reference = besoins.reference ?: return
        coroutineScope.launch {
            try {
                val roles = rolesProposes(saisieFaite, reference)
                val resultat = besoins.ajuster(saisieFaite, roles, equations) ?: return@launch
                val ajustes = resultat.adjustedAliments
                if (!resultat.success) showSnackbar(translate(AnalNut.ADJUST_ERROR, resultat.message))
                else if (ajustes != null) {
                    onUpdateAliments(saisieFaite, ajustes)
                    if (annoncerAjustement) showSnackbar(translate(AnalNut.QUICK_ADJUST_SUCCESS, resultat.message))
                }
            } catch (e: Exception) {
                e.rethrowIfCancellation()
                showSnackbar(translate(AnalNut.ADJUST_ERROR, e.message ?: translate(General.UNKNOWN_ERROR)))
            }
        }
    }

    val actions = buildList {
        val avecAliments = ration.alimentMutableList.isNotEmpty()
        val ajustable = avecAliments && besoins.reference != null
        fun ajouter(cle: String, icone: ImageVector, active: Boolean, principale: Boolean = false, action: () -> Unit) {
            add(ActionSection(ActionMenu(translate(cle), icone, action, active), principale))
        }
        if (!isExamMode && !isReadOnly && onSaveRecipe != null) {
            ajouter(AnalNut.SAVE_AS_RECIPE, Icons.Filled.Save, avecAliments) {
                rationApresSaisie()
                onSaveRecipe()
            }
        }
        if (!isExamMode) ajouter(General.COPY, Icons.Filled.Assignment, avecAliments) {
            copierTexte(genererTexteRationPressePapier(rationApresSaisie()))
            showSnackbar(translate(RationKeys.COPIED_TO_CLIPBOARD))
        }
        if (isReadOnly) return@buildList
        ajouter(AnalNut.MULTI_NUTRIENT_ADJUSTMENT, Icons.Filled.Tune, ajustable) {
            rationApresSaisie()
            siAjustable(onMultiNutrientAdjustment)
        }
        ajouter(AnalNut.QUICK_MULTI_NUTRIENT_ADJUSTMENT, Icons.Filled.Balance, ajustable, principale = true) {
            siAjustable(::ajusterRapidement)
        }
        if (!isExamMode && onOpenRecipeDialog != null) {
            ajouter(AnalNut.OPEN_RECIPES, Icons.AutoMirrored.Filled.MenuBook, active = true) {
                rationApresSaisie()
                onOpenRecipeDialog()
            }
        }
        ajouter(AnalNut.ADD_ALIMENT, Icons.Filled.Add, active = true, principale = true) {
            rationApresSaisie()
            onAddAliment()
        }
    }

    val ligneAliment: @Composable (Int, AlimentRation) -> Unit = { index, aliment ->
        AlimentItem(
            aliment = aliment,
            feedColor = VetNutriColors.getFeedColor(index),
            referenceEv = besoins.reference,
            isReadOnly = isReadOnly,
            tactile = tactile,
            isEditing = editingAlimentId == aliment.uuid,
            onStartEditing = {
                saisie.valider()
                editingAlimentId = aliment.uuid
            },
            onQuantityChange = { quantite ->
                // Boutons − et + d'une autre ligne : la quantité en cours de frappe est gardée
                if (editingAlimentId == aliment.uuid) saisie.oublier()
                else if (saisie.valider() != null) editingAlimentId = null
                onUpdateQuantite(aliment.uuid, quantite)
            },
            onFinishEditing = {
                saisie.oublier()
                editingAlimentId = null
            },
            onAlimentSuivant = {
                saisie.oublier()
                editingAlimentId = ration.alimentMutableList.getOrNull(index + 1)?.uuid
            },
            onQuantitySaisie = { saisie.noter(ration.uuid, aliment.uuid, it, onUpdateQuantite) },
            onDelete = {
                if (editingAlimentId == aliment.uuid) saisie.oublier()
                onRemoveAliment(aliment.uuid)
            }
        )
    }

    Card(
        modifier.fillMaxWidth(), backgroundColor = MaterialTheme.colors.surface, elevation = AppSizes.elevationMedium
    ) {
        val espacement = Arrangement.spacedBy(AppSizes.paddingSmall)
        Column(Modifier.fillMaxWidth().padding(AppSizes.paddingMedium), verticalArrangement = espacement) {
            EnTeteSection(actions, tactile = tactile)
            if (isReadOnly) Text(
                text = translate(RationKeys.GROUP_READ_ONLY_HINT),
                style = MaterialTheme.typography.caption,
                color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
            )
            Divider()
            if (ration.alimentMutableList.isEmpty()) {
                CenteredMessage(translate(AnalNut.NO_ALIMENT_IN_RATION), Modifier.fillMaxWidth())
            } else if (isCompact) {
                // La page défile déjà
                Column(Modifier.fillMaxWidth(), verticalArrangement = espacement) {
                    ration.alimentMutableList.forEachIndexed { index, aliment ->
                        key(aliment.uuid) { ligneAliment(index, aliment) }
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f), verticalArrangement = espacement) {
                    itemsIndexed(ration.alimentMutableList, key = { _, it -> it.uuid }) { index, aliment ->
                        ligneAliment(index, aliment)
                    }
                }
            }
        }
    }
}

/** Action de l'en-tête de la section ; [principale] : reste visible sur un petit écran. */
private class ActionSection(val menu: ActionMenu, val principale: Boolean)

/** Titre et actions ; [tactile] : les principales en icônes, les autres écrites en toutes lettres dans un menu. */
@Composable
private fun EnTeteSection(actions: List<ActionSection>, tactile: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = translate(AnalNut.RATION_ALIMENTS_TITLE),
            style = MaterialTheme.typography.subtitle2,
            color = VetNutriColors.Primary,
            modifier = Modifier.weight(1f)
        )
        fun teinte(action: ActionMenu) = VetNutriColors.Primary.copy(alpha = if (action.active) 1f else 0.5f)
        if (tactile) {
            val (visibles, autres) = actions.partition { it.principale }
            visibles.map { it.menu }.forEach {
                IconButton(onClick = it.action, enabled = it.active) { Icon(it.icone, it.libelle, tint = teinte(it)) }
            }
            MenuActions(autres.map { it.menu })
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            actions.map { it.menu }.forEach {
                IconWithTooltip(
                    imageVector = it.icone,
                    contentDescription = it.libelle,
                    tooltip = it.libelle,
                    tint = teinte(it),
                    enabled = it.active,
                    onClick = it.action,
                    modifier = Modifier.size(32.dp),
                    iconModifier = Modifier.size(AppSizes.iconSizeSmall)
                )
            }
        }
    }
}
