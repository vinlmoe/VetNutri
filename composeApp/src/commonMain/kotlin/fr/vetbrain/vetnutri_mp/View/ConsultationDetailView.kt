package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Animal
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalDetail
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Consultation
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.ConsultationEdit
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Reference
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/** Détail d'une consultation, à lire : examen, besoins calculés, rations et référentiels. */
@Composable
fun AppConsultationDetailView(
    consultation: ConsultationEv,
    availableReferences: List<ReferenceEv>,
    viewModel: AnimalDetailViewModel,
    onDismiss: () -> Unit
) {
    LaunchedEffect(consultation) { viewModel.calculerValeursMetaboliques(consultation) }

    Column(
        modifier = Modifier.padding(AppSizes.paddingMedium).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
    ) {
        Text(translate("consultationDetail.title"), style = MaterialTheme.typography.h6)
        TraitDeSection()

        val nonPrecise = translate(General.NOT_SPECIFIED)
        InfoRow(
            translate(Consultation.DATE),
            consultation.date?.enTexte() ?: translate("consultationDetail.dateNotSpecified")
        )
        InfoRow(
            translate(Animal.WEIGHT),
            consultation.weight?.let { translate(AnimalDetail.WEIGHT_KG_FORMAT, nombreLisible(it)) } ?: nonPrecise
        )
        InfoRow(translate(Consultation.OBJECTIVE), consultation.objectConsult.ifBlank { nonPrecise })
        Observations(consultation.observation)

        SectionDetail(translate(ConsultationEdit.BCS_SECTION_TITLE)) {
            val nec = consultation.BCS
            InfoRow(translate("consultationDetail.bcsScoreLabel"), nec?.let { "$it/9" } ?: nonPrecise)
            if (nec != null) Text(
                text = if (nec in 1..9) descriptionNec(nec) else nonPrecise,
                style = MaterialTheme.typography.body2,
                color = Color.Gray,
                modifier = Modifier.padding(start = AppSizes.paddingSmall)
            )
        }
        BesoinsCalcules(consultation, viewModel)

        Text(translate(AnimalDetail.RATIONS), style = MaterialTheme.typography.subtitle1)
        NombreDeRations(consultation)
        TraitDeSection()
        Spacer(Modifier.height(AppSizes.paddingMedium))

        ReferentielsRetenus(consultation, availableReferences)
        Spacer(Modifier.height(AppSizes.paddingLarge))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    backgroundColor = VetNutriColors.Secondary,
                    contentColor = VetNutriColors.OnSecondary
                ),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(AppIcons.ArrowBack, contentDescription = null, Modifier.size(AppSizes.iconSizeSmall))
                    Text(translate(General.CLOSE))
                }
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun TraitDeSection() =
    Divider(color = MaterialTheme.colors.onSurface.copy(alpha = 0.12f), thickness = AppSizes.dividerHeight)

/** [CarteConsultation] aux marges du détail, plus serrées que celles de l'éditeur. */
@Composable
private fun SectionDetail(titre: String, contenu: @Composable () -> Unit) =
    CarteConsultation(titre, marge = AppSizes.paddingMedium, ecart = AppSizes.paddingSmall) { contenu() }

@Composable
private fun Observations(texte: String) = Column(Modifier.fillMaxWidth()) {
    Text(
        text = translate(Consultation.OBSERVATION) + deuxPoints(),
        style = MaterialTheme.typography.subtitle1,
        modifier = Modifier.padding(vertical = AppSizes.paddingXSmall)
    )
    Card(Modifier.fillMaxWidth(), elevation = 2.dp, backgroundColor = MaterialTheme.colors.surface) {
        Text(
            text = texte.ifBlank { translate("consultationDetail.noObservation") },
            style = MaterialTheme.typography.body1,
            modifier = Modifier.padding(AppSizes.paddingMedium)
        )
    }
}

/** Poids métabolique et besoins énergétiques calculés par le [viewModel], puis les coefficients saisis. */
@Composable
private fun BesoinsCalcules(consultation: ConsultationEv, viewModel: AnimalDetailViewModel) {
    val poidsMetabolique by viewModel.poidsMetabolique.collectAsState()
    val besoinStandard by viewModel.besoinEnergetiqueStandard.collectAsState()
    val besoinTotal by viewModel.besoinEnergetiqueTotal.collectAsState()

    fun ecrire(valeur: Double?, decimales: Int, unite: String): String =
        valeur?.let { nombreCourt(it, decimales) + " " + unite } ?: translate(General.NOT_CALCULATED)

    SectionDetail(translate("consultationDetail.metabolicEnergyTitle")) {
        val kcalParJour = translate("unite.kcalParJour")
        InfoRow(translate(AnalNut.WEIGHT_METABOLIC), ecrire(poidsMetabolique, 2, "kg"))
        InfoRow(translate("consultationDetail.energyMaintenanceLabel"), ecrire(besoinStandard, 0, kcalParJour))
        InfoRow(translate(AnalNut.ENERGY_TOTAL), ecrire(besoinTotal, 0, kcalParJour))
        Text(
            text = translate(AnalNut.COEFFICIENTS_TITLE),
            style = MaterialTheme.typography.subtitle2,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = AppSizes.paddingSmall)
        )
        CoefficientsConsultation(consultation)
    }
}

/** Coefficients K1 à K5 : deux colonnes si la place le permet, une seule sinon. */
@Composable
private fun CoefficientsConsultation(consultation: ConsultationEv) {
    val coefficients = with(consultation) { listOf(k1Value, k2Value, k3Value, k4Value, k5Value) }

    @Composable
    fun colonne(indices: IntRange, modifier: Modifier) = Column(modifier) {
        indices.forEach { index ->
            InfoRow(
                label = translate("consultationDetail.coefficientLabelFormat", (index + 1).toString()),
                value = coefficients[index]?.let { nombreCourt(it, 2) } ?: translate(Reference.NOT_DEFINED)
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < AppSizes.breakpointCompact) {
            colonne(coefficients.indices, Modifier.fillMaxWidth())
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
            ) {
                colonne(0..2, Modifier.weight(1f))
                colonne(3..4, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun NombreDeRations(consultation: ConsultationEv) {
    val (actuelles, proposees) = consultation.rations.partition { it.actual }
    Card(Modifier.fillMaxWidth(), elevation = 2.dp, backgroundColor = MaterialTheme.colors.surface) {
        Column(Modifier.padding(AppSizes.paddingMedium)) {
            listOf(
                "consultationDetail.totalLabel" to consultation.rations,
                "consultationDetail.currentRationsLabel" to actuelles,
                "consultationDetail.proposedRationsLabel" to proposees
            ).forEach { (cle, rations) ->
                InfoRow(translate(cle), translate("consultationDetail.rationCountFormat", rations.size.toString()))
            }
        }
    }
}

/** Référentiel général et référentiels de maladies de la consultation. */
@Composable
private fun ReferentielsRetenus(consultation: ConsultationEv, references: List<ReferenceEv>) =
    SectionDetail(translate(ConsultationEdit.REF_SECTION_TITLE)) {
        InfoRow(
            label = translate(ConsultationEdit.REF_GENERAL_SUBTITLE),
            value = consultation.referenceGeneraleId?.takeIf { it.isNotBlank() }
                ?.let { nomReference(it, references) } ?: translate(General.NONE)
        )
        Column(Modifier.fillMaxWidth()) {
            Text(
                text = translate("consultationDetail.diseaseReferencesTitleColon"),
                style = MaterialTheme.typography.subtitle2,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(vertical = AppSizes.paddingXSmall)
            )
            if (consultation.referencesMaladies.isEmpty()) Text(
                text = translate("consultationDetail.noComplementaryReference"),
                style = MaterialTheme.typography.body2,
                color = Color.Gray,
                modifier = Modifier.padding(AppSizes.paddingSmall)
            )
            consultation.referencesMaladies.forEach { id ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    elevation = 1.dp,
                    backgroundColor = VetNutriColors.Secondary.copy(alpha = 0.1f)
                ) {
                    Text(
                        text = nomReference(id, references),
                        style = MaterialTheme.typography.body2,
                        modifier = Modifier.padding(AppSizes.paddingSmall)
                    )
                }
            }
        }
    }
