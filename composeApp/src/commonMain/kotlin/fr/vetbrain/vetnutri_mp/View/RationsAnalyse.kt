package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Share
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import fr.vetbrain.vetnutri_mp.Components.IconWithTooltip
import fr.vetbrain.vetnutri_mp.Components.LocalEcranTactile
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Enumer.TypeExpressionBesoin
import fr.vetbrain.vetnutri_mp.Export.DocumentType
import fr.vetbrain.vetnutri_mp.Export.ExportData
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalDetail
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Ration as RationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.View.AnalNut.AnalyseNutritionnelleCard
import fr.vetbrain.vetnutri_mp.View.AnalNut.AnalyseQuantitativeRationSection
import fr.vetbrain.vetnutri_mp.View.AnalNut.BandeauBesoinsNonCalcules
import fr.vetbrain.vetnutri_mp.View.AnalNut.BandeauEnergie
import fr.vetbrain.vetnutri_mp.View.AnalNut.MenuAOptions
import fr.vetbrain.vetnutri_mp.View.AnalNut.SansReferentiel
import fr.vetbrain.vetnutri_mp.View.AnalNut.SectionAlimentsRation
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.exportPdfDocument
import kotlinx.coroutines.launch

/** Aliments de la ration choisie, ou l'invitation à en choisir une. */
@Composable
internal fun AlimentsDeLaRation(
    etat: EtatRations,
    navigation: NavigationRations,
    viewModel: AnimalDetailViewModel,
    showSnackbar: (String) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val ration = etat.ration
    if (ration == null) CarteMessage(compact, modifier) {
        Text(
            text = translate(RationKeys.SELECT_RATION_HINT),
            style = MaterialTheme.typography.body1,
            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
        )
    } else SectionAlimentsRation(
        ration = ration,
        besoins = etat.besoins,
        equations = viewModel.equations,
        onAddAliment = {
            // Une quantité en attente vient peut-être d'être enregistrée : la ration du ViewModel, pas celle affichée
            navigation.fenetre = viewModel.selectedRation.value?.let(FenetreRations::AjoutAliment)
        },
        onMultiNutrientAdjustment = { navigation.fenetre = FenetreRations.Ajustement },
        onUpdateAliments = { modifiee, aliments -> viewModel.updateRationAliments(modifiee, aliments) },
        onUpdateQuantite = { id, quantite -> viewModel.updateAlimentQuantity(id, quantite, ration.uuid) },
        onRemoveAliment = viewModel::removeAlimentFromRation,
        showSnackbar = showSnackbar,
        modifier = modifier,
        onOpenRecipeDialog = { navigation.fenetre = FenetreRations.Recettes },
        onSaveRecipe = { navigation.fenetre = FenetreRations.NouvelleRecette(ration.name) },
        isExamMode = etat.examen,
        isCompact = compact,
        isReadOnly = etat.rationFigee
    )
}

/**
 * Apports de la ration choisie face aux besoins, ou sa composition. [compact] : hauteur libre, la page défile ; sinon
 * l'analyse remplit sa colonne.
 */
@Composable
internal fun AnalyseDeLaRation(
    etat: EtatRations,
    navigation: NavigationRations,
    viewModel: AnimalDetailViewModel,
    compact: Boolean
) {
    val ration = etat.ration
    val tactile = compact || LocalEcranTactile.current
    val taille = if (compact) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
    when {
        ration == null -> CarteMessage(compact, taille) { Text(translate(AnalNut.SELECT_RATION_FOR_ANALYSIS)) }

        navigation.voletComposition -> AnalyseQuantitativeRationSection(
            ration = ration,
            referenceUtilisee = etat.besoins.reference,
            equations = viewModel.equations,
            nutrimentsSelectionnes = etat.nutriments,
            energieTotaleKcal = etat.bilan.energieApportee,
            isLargeView = !compact,
            onVoirApports = { navigation.voletComposition = false },
            modifier = taille
        )

        etat.troupeauEntier -> {
            val analyse by viewModel.analyseTroupeau.collectAsState()
            val apports by viewModel.apportsTroupeauEntier.collectAsState()
            AnalyseApportsTroupeau(analyse, apports, taille, defilementVertical = !compact)
        }

        etat.besoins.reference == null -> CarteMessage(compact, taille) {
            SansReferentiel(etat.consultation?.referenceGeneraleId)
        }

        else -> {
            val ecartEnergie = etat.bilan.ecartEnergie
            if (ecartEnergie != null) BandeauEnergie(
                ecart = ecartEnergie,
                pourcentageCouverture = etat.bilan.couverture,
                onAjuster = if (etat.rationFigee) null else ({ viewModel.ajusterEnergie(etat.bilan.besoinTotal) })
            )
            BandeauBesoinsNonCalcules(listOf(etat.besoins.reference) + etat.besoins.maladies, ration)
            AnalyseNutritionnelleCard(
                ration = ration,
                besoins = etat.besoins,
                onNutrimentClick = { navigation.fenetre = FenetreRations.DetailNutriment(it, ration) },
                modifier = Modifier.fillMaxWidth(),
                nutrimentsSelectionnes = etat.nutriments,
                equations = viewModel.equations,
                headerActions = {
                    ChoixExpression(etat.besoins.expression, tactile, viewModel::setTypeExpressionBesoinOverride)
                    BoutonExportAnalyse(etat, viewModel.equations, tactile)
                },
                onVoirComposition = { navigation.voletComposition = true },
                isLargeView = !compact,
                ecartEnergie = ecartEnergie
            )
        }
    }
}

/** Message centré à la place d'une section. */
@Composable
private fun CarteMessage(compact: Boolean, modifier: Modifier, contenu: @Composable () -> Unit) {
    Card(modifier, elevation = AppSizes.elevationMedium) {
        Box(
            modifier = if (compact) Modifier.fillMaxWidth().padding(AppSizes.paddingMedium) else Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) { contenu() }
    }
}

/** Expression des besoins (par kg, pour 1000 kcal…), gardée tant que l'application est ouverte ; [tactile] : 48 dp. */
@Composable
private fun ChoixExpression(choisie: TypeExpressionBesoin, tactile: Boolean, onChoix: (TypeExpressionBesoin) -> Unit) {
    MenuAOptions(TypeExpressionBesoin.entries, choisie, ::libelleExpression, onChoix) { ouvrir ->
        Row(
            modifier = Modifier.heightIn(min = if (tactile) AppSizes.buttonHeight else AppSizes.iconSizeXSmall)
                .clickable(role = Role.Button, onClick = ouvrir).padding(horizontal = AppSizes.paddingXSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)
        ) {
            Text(libelleExpression(choisie), style = MaterialTheme.typography.caption, color = VetNutriColors.Primary)
            Icon(
                imageVector = Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = VetNutriColors.Primary,
                modifier = Modifier.size(AppSizes.iconSizeXSmall)
            )
        }
    }
}

/** « Pour 1000 kcal de besoin » : le dénominateur est le besoin de l'animal, pas l'énergie de la ration. */
private fun libelleExpression(type: TypeExpressionBesoin): String =
    if (type == TypeExpressionBesoin.PAR_KCAL) translate("rations.pour1000kcalDeBesoin")
    else type.unitReqEnum.translateEnum()

/** Enregistre l'analyse affichée en PDF. */
@Composable
private fun BoutonExportAnalyse(etat: EtatRations, equations: EquationSource, tactile: Boolean) {
    val animal = etat.animal ?: return
    val ration = etat.ration ?: return
    val scope = rememberCoroutineScope()
    val libelle = translate("ration.exportAnalysisPdf")
    IconWithTooltip(
        imageVector = Icons.Filled.Share,
        contentDescription = libelle,
        tooltip = libelle,
        tint = VetNutriColors.Primary,
        modifier = Modifier.size(if (tactile) AppSizes.buttonHeight else AppSizes.iconSizeXSmall),
        onClick = {
            val titre = translate(AnimalDetail.RATION_ANALYSIS_TITLE)
            val donnees = ExportData(
                animal = animal,
                ration = ration,
                reference = etat.besoins.reference,
                title = if (ration.name.isBlank()) titre else "$titre - ${ration.name}",
                typeExpressionBesoin = etat.besoins.expression,
                // Le même poids que les seuils affichés
                poidsAnimal = etat.besoins.poidsAnimal,
                poidsMetabolique = etat.besoins.poidsMetabolique,
                besoinEnergetiqueStandard = etat.bilan.besoinStandard,
                besoinEnergetiqueTotal = etat.bilan.besoinTotal,
                energieApportee = etat.bilan.energieApportee,
                energieAdditionnelle = etat.bilan.energieAdditionnelle,
                kCalcule = etat.bilan.kCalcule,
                kObserve = etat.bilan.kObserve,
                pourcentageCouverture = etat.bilan.couverture,
                equations = equations,
                referencesMaladies = etat.besoins.maladies
            )
            scope.launch(AppDispatchers.IO) {
                exportPdfDocument(
                    DocumentType.RATION_ANALYSIS, donnees, "analyse_ration_${animal.nom}_${ration.name}.pdf"
                )
            }
        }
    )
}
