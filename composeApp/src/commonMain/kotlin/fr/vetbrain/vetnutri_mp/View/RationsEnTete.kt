package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.EtatVide
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Consultation
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.View.AnalNut.SectionBilanEnergetique
import fr.vetbrain.vetnutri_mp.View.AnalNut.SectionCoefficients
import fr.vetbrain.vetnutri_mp.View.AnalNut.SectionValeursMetaboliques
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailSection
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/**
 * Haut de l'onglet Rations : la consultation, le panneau du troupeau et les besoins de l'animal. Sur un écran étroit,
 * les rations, leurs aliments et l'analyse suivent dans la même colonne.
 */
@Composable
internal fun EnTeteRations(
    etat: EtatRations,
    navigation: NavigationRations,
    viewModel: AnimalDetailViewModel,
    showSnackbar: (String) -> Unit
) {
    if (etat.consultation == null) {
        SansConsultation(etat, viewModel)
        return
    }
    TitreConsultation(etat.consultation)
    Spacer(Modifier.height(AppSizes.paddingSmall))
    if (etat.animal?.estTroupeau == true) {
        PanneauTroupeauConsultation(viewModel, showSnackbar, Modifier.fillMaxWidth())
        Spacer(Modifier.height(AppSizes.paddingSmall))
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(AppSizes.paddingMedium)) {
        if (maxWidth >= LARGEUR_GRILLE_RATIONS) {
            if (!etat.troupeauEntier) Row(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
            ) {
                BesoinsDeLAnimal(etat, navigation, viewModel, Modifier.weight(1f)) {
                    Divider(Modifier.width(1.dp).fillMaxHeight())
                }
            }
        } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            if (!etat.troupeauEntier) {
                BesoinsDeLAnimal(etat, navigation, viewModel, Modifier.fillMaxWidth()) { Divider() }
                Divider()
            }
            CarteRations(etat, navigation, viewModel, showSnackbar, compact = true, Modifier.fillMaxWidth())
            Divider()
            AlimentsDeLaRation(etat, navigation, viewModel, showSnackbar, compact = true, Modifier.fillMaxWidth())
            if (etat.ration != null) {
                Divider()
                AnalyseDeLaRation(etat, navigation, viewModel, compact = true)
            }
        }
    }
}

/** Une ration appartient à une consultation : choisir celle-ci, ou la créer d'ici s'il n'y en a aucune. */
@Composable
private fun SansConsultation(etat: EtatRations, viewModel: AnimalDetailViewModel) {
    if (!etat.animal?.consultations.isNullOrEmpty()) EtatVide(translate(Consultation.SELECT_HINT))
    else if (etat.lectureSeule) EtatVide(translate(Consultation.NONE))
    else EtatVide(
        titre = translate(Consultation.NONE),
        explication = translate("consultation.noneHint"),
        libelleAction = translate(Consultation.ADD),
        onAction = {
            viewModel.navigateTo(AnimalDetailSection.CONSULTATIONS)
            viewModel.createNewConsultationFullScreen()
        }
    )
}

@Composable
private fun TitreConsultation(consultation: ConsultationEv) {
    Card(Modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)
        ) {
            Text(
                text = "${translate(Consultation.OF_DATE)} ${consultation.date?.enTexte().orEmpty()}",
                style = MaterialTheme.typography.subtitle1,
                color = VetNutriColors.Primary
            )
            consultation.objectConsult.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.body2,
                    color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
                )
            }
        }
    }
}

/** Poids et besoins, coefficients et bilan énergétique, séparés par [separateur]. */
@Composable
private fun BesoinsDeLAnimal(
    etat: EtatRations,
    navigation: NavigationRations,
    viewModel: AnimalDetailViewModel,
    modifier: Modifier,
    separateur: @Composable () -> Unit
) {
    // Le poids d'un type de troupeau se règle dans son panneau, sauf celui d'une étape
    val poidsModifiable = !etat.lectureSeule && (etat.etape != null || etat.typeAnalyse == null)
    SectionValeursMetaboliques(
        consultation = etat.analysee,
        besoins = etat.besoins,
        bilan = etat.bilan,
        etape = etat.etape,
        onModifierPoids = if (!poidsModifiable) null else { actuel, second ->
            if (etat.etape != null) viewModel.mettreAJourEtape(etat.etape, second, etat.etape.suppVarp, actuel)
            else if (second != null) etat.consultation?.let {
                viewModel.updateConsultationWeights(it.uuid, actuel, second)
            }
        },
        onExpand = { navigation.fenetre = FenetreRations.ValeursMetaboliques },
        modifier = modifier
    )
    separateur()
    SectionCoefficients(
        consultation = etat.analysee,
        onAjuster = if (etat.lectureSeule) null else { coefficient ->
            etat.analysee?.let { viewModel.updateCoefficientAjustement(it.uuid, coefficient) }
        },
        onExpand = { navigation.fenetre = FenetreRations.Coefficients },
        modifier = modifier
    )
    separateur()
    SectionBilanEnergetique(etat.bilan, modifier)
}
