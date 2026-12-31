package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.ChampListe
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Data.CalculMetabolique
import fr.vetbrain.vetnutri_mp.Data.CoefP
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Data.RationAnalysisCalculations
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.SupplementalvariableP
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.ConsultationEdit
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.arrondirA

// Cartes de l'éditeur de consultation. Chacune modifie la saisie par `changer`, qui part toujours de la plus récente.

/** Un des coefficients K1 à K5 : ce que propose le référentiel et ce qui est choisi. */
private class ChoixDeCoefficient(
    val nomReferentiel: String?,
    val cleNom: String,
    val proposes: List<CoefP>?,
    val valeur: Double?,
    val description: String?,
    val choisir: ConsultationEv.(CoefP) -> ConsultationEv
)

private fun choixDeCoefficients(c: ConsultationEv, r: ReferenceEv?): List<ChoixDeCoefficient> = listOf(
    ChoixDeCoefficient(r?.nomk1, ConsultationEdit.COEF_K1_FALLBACK, r?.modk1, c.k1Value, c.k1Id) {
        copy(k1Id = it.description, k1Value = it.coef)
    },
    ChoixDeCoefficient(r?.nomk2, ConsultationEdit.COEF_K2_FALLBACK, r?.modk2, c.k2Value, c.k2Id) {
        copy(k2Id = it.description, k2Value = it.coef)
    },
    ChoixDeCoefficient(r?.nomk3, ConsultationEdit.COEF_K3_FALLBACK, r?.modk3, c.k3Value, c.k3Id) {
        copy(k3Id = it.description, k3Value = it.coef)
    },
    ChoixDeCoefficient(r?.nomk4, ConsultationEdit.COEF_K4_FALLBACK, r?.modk4, c.k4Value, c.k4Id) {
        copy(k4Id = it.description, k4Value = it.coef)
    },
    ChoixDeCoefficient(r?.nomk5, ConsultationEdit.COEF_K5_FALLBACK, r?.modk5, c.k5Value, c.k5Id) {
        copy(k5Id = it.description, k5Value = it.coef)
    }
)

/** Coefficients K1 à K5, repliés sur leur produit : on y vient rarement. */
@Composable
internal fun CarteCoefficientsConsultation(
    consultation: ConsultationEv,
    reference: ReferenceEv?,
    changer: ((ConsultationEv) -> ConsultationEv) -> Unit
) {
    var deplie by remember { mutableStateOf(false) }
    Card(
        modifier = Modifier.fillMaxWidth(),
        elevation = AppSizes.elevationSmall,
        backgroundColor = VetNutriColors.Surface
    ) {
        Column(
            modifier = Modifier.padding(AppSizes.paddingLarge),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { deplie = !deplie },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = translate(ConsultationEdit.ADJUST_COEF_TITLE),
                        style = MaterialTheme.typography.h6,
                        color = VetNutriColors.Primary
                    )
                    val produit = RationAnalysisCalculations.calculerCoefficientGlobal(consultation)
                    Text("K = " + TextUtils.formatDecimal(produit, 2), style = MaterialTheme.typography.body2)
                }
                Icon(
                    imageVector = if (deplie) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription =
                        translate(if (deplie) "consultation.edit.coefHide" else "consultation.edit.coefShow"),
                    modifier = Modifier.padding(AppSizes.paddingSmall)
                )
            }
            if (deplie) {
                TraitDeCarte()
                Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
                    choixDeCoefficients(consultation, reference).forEach { choix ->
                        CoefficientSelector(
                            nom = choix.nomReferentiel?.takeIf { it.isNotBlank() } ?: translate(choix.cleNom),
                            valeurSelectionnee = choix.valeur,
                            descriptionSelectionnee = choix.description,
                            coefficients = choix.proposes.orEmpty(),
                            onCoefficientSelected = { coef -> changer { choix.choisir(it, coef) } }
                        )
                    }
                }
            }
        }
    }
}

/** Variables demandées par les équations des référentiels ; [focusPremiere] est donné à la première qui manque. */
@Composable
internal fun VariablesSupplementairesConsultation(
    consultation: ConsultationEv,
    variables: List<VariableKind>,
    focusPremiere: FocusRequester,
    changer: ((ConsultationEv) -> ConsultationEv) -> Unit
) {
    if (variables.isEmpty()) return
    val valeurs = consultation.suppVarp.associate { it.variable to it.varue }
    val premiereManquante = variables.firstOrNull { it !in valeurs }
    Card(
        modifier = Modifier.fillMaxWidth(),
        backgroundColor = VetNutriColors.Primary.copy(alpha = 0.05f),
        elevation = 2.dp
    ) {
        Column(Modifier.padding(AppSizes.paddingMedium)) {
            Text(
                text = translate(ConsultationEdit.SUPP_VAR_TITLE),
                style = MaterialTheme.typography.h6,
                color = VetNutriColors.Primary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = translate(ConsultationEdit.SUPP_VAR_DESC),
                style = MaterialTheme.typography.body2,
                color = Color.Gray,
                modifier = Modifier.padding(vertical = AppSizes.paddingSmall)
            )
            variables.forEach { variable ->
                key(variable) {
                    VariableSupplementaireField(
                        variable = variable,
                        valeur = valeurs[variable],
                        onValeur = { valeur -> changer { it.avecVariable(variable, valeur) } },
                        focus = focusPremiere.takeIf { variable == premiereManquante }
                    )
                }
            }
        }
    }
}

/** Copie où [variable] vaut [valeur], ou n'est plus renseignée si elle est null. */
private fun ConsultationEv.avecVariable(variable: VariableKind, valeur: Double?): ConsultationEv {
    val autres = suppVarp.filter { it.variable != variable }
    val nouvelle = valeur?.let { SupplementalvariableP(variable, it) }
    return copy(suppVarp = (autres + listOfNotNull(nouvelle)).toMutableList())
}

/** Référentiel général et référentiels de maladies ; les listes de choix s'ouvrent dans l'écran appelant. */
@Composable
internal fun CarteReferencesConsultation(
    consultation: ConsultationEv,
    references: List<ReferenceEv>,
    referenceGenerale: ReferenceEv?,
    onChoisirGenerale: () -> Unit,
    onAjouterMaladie: () -> Unit,
    changer: ((ConsultationEv) -> ConsultationEv) -> Unit,
    modifier: Modifier = Modifier
) = CarteConsultation(translate(ConsultationEdit.REF_SECTION_TITLE), modifier) {
    SousTitre(translate(ConsultationEdit.REF_GENERAL_SUBTITLE))
    ChampListe(
        valeur = referenceGenerale?.nom ?: translate(ConsultationEdit.REF_GENERAL_NONE),
        libelle = translate(ConsultationEdit.REF_GENERAL_SUBTITLE) + " *",
        action = translate(ConsultationEdit.REF_SELECT_TOOLTIP),
        onOuvrir = onChoisirGenerale,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(Modifier.height(AppSizes.paddingMedium))

    SousTitre(translate(ConsultationEdit.REF_DISEASE_SUBTITLE))
    ElementsRetenus(
        ids = consultation.referencesMaladies,
        titre = { nomReference(it, references) },
        description = { id -> references.find { it.uuid == id }?.description },
        actionRetrait = translate(ConsultationEdit.REF_DELETE_TOOLTIP)
    ) { ids -> changer { it.copy(referencesMaladies = ids) } }
    BoutonAjoutConsultation(translate(ConsultationEdit.REF_ADD_DISEASE), onAjouterMaladie)
}

@Composable
private fun SousTitre(texte: String) =
    Text(texte, style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Bold)

/** Mots-clés de la consultation ; la liste de choix s'ouvre dans l'écran appelant. */
@Composable
internal fun CarteMotsClesConsultation(
    consultation: ConsultationEv,
    motsCles: List<ConsultationKeyword>,
    onAjouter: () -> Unit,
    changer: ((ConsultationEv) -> ConsultationEv) -> Unit
) = CarteConsultation(translate(ConsultationEdit.KEYWORDS_SECTION_TITLE)) {
    val libelles = remember(motsCles) { motsCles.associate { it.uuid to it.label } }
    if (consultation.keywordIds.isEmpty()) Text(
        text = translate(ConsultationEdit.KEYWORDS_NONE),
        style = MaterialTheme.typography.body2,
        color = Color.Gray
    )
    ElementsRetenus(
        ids = consultation.keywordIds,
        titre = { libelles[it] ?: translate(ConsultationEdit.KEYWORDS_UNKNOWN) },
        actionRetrait = translate(ConsultationEdit.KEYWORDS_DELETE_TOOLTIP)
    ) { ids -> changer { it.copy(keywordIds = ids) } }
    BoutonAjoutConsultation(translate(ConsultationEdit.KEYWORDS_ADD), onAjouter)
}

/** Une carte par élément choisi (référentiel, mot-clé), avec un bouton pour le retirer. */
@Composable
private fun ElementsRetenus(
    ids: List<String>,
    titre: (String) -> String,
    actionRetrait: String,
    description: (String) -> String? = { null },
    onChange: (MutableList<String>) -> Unit
) {
    if (ids.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        ids.forEach { id ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                backgroundColor = VetNutriColors.Surface.copy(alpha = 0.7f),
                elevation = 2.dp
            ) {
                Row(Modifier.padding(AppSizes.paddingMedium), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(titre(id), style = MaterialTheme.typography.body1, fontWeight = FontWeight.Bold)
                        description(id)?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.body2, color = Color.Gray)
                        }
                    }
                    IconButtonWithTooltip(
                        imageVector = AppIcons.Delete,
                        contentDescription = actionRetrait,
                        tooltip = actionRetrait,
                        onClick = { onChange((ids - id).toMutableList()) },
                        tint = VetNutriColors.Error
                    )
                }
            }
        }
    }
}

/** Poids idéal saisi et, à côté, son estimation d'après le poids et la note d'état corporel. */
@Composable
internal fun LignePoidsIdealConsultation(
    consultation: ConsultationEv,
    espece: Espece?,
    changer: ((ConsultationEv) -> ConsultationEv) -> Unit
) {
    val poids = consultation.weight
    val nec = consultation.BCS
    // Arrondie comme elle est affichée : c'est cette valeur qui est reprise
    val estimation =
        if (poids == null || nec == null || espece == Espece.INCONNUE) null
        else arrondirA(CalculMetabolique.estimerPoidsIdeal(poids, nec, espece), 2)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
    ) {
        ChampNombrePositif(
            valeur = consultation.idealWeight,
            onValeur = { valeur -> changer { it.copy(idealWeight = valeur) } },
            libelle = translate(ConsultationEdit.IDEAL_WEIGHT_LABEL),
            icone = AppIcons.Weight,
            modifier = Modifier.weight(1f),
            messageErreur = translate(ConsultationEdit.FORMAT_IDEAL_WEIGHT_ERROR)
        ) {
            // NEC hors de l'idéal et champ vide : les besoins suivent le poids actuel
            if (consultation.idealWeight == null && poids != null && nec != null && nec !in 4..5) Text(
                text = translate("consultation.edit.idealUnused"),
                color = VetNutriColors.Secondary,
                style = MaterialTheme.typography.caption,
                modifier = Modifier.padding(start = 4.dp, top = 2.dp)
            )
        }
        CarteEstimation(
            estimation = estimation,
            // L'estimation ne sert aux calculs que si elle est reprise comme poids idéal
            aReprendre = consultation.idealWeight != estimation,
            modifier = Modifier.weight(1f).padding(top = 8.dp)
        ) { changer { it.copy(idealWeight = estimation) } }
    }
}

/** Poids idéal estimé (kg), ou ce qu'il faut saisir pour l'estimer. */
@Composable
private fun CarteEstimation(estimation: Double?, aReprendre: Boolean, modifier: Modifier, onReprendre: () -> Unit) =
    Card(
        modifier = modifier,
        backgroundColor = VetNutriColors.Surface.copy(alpha = if (estimation == null) 0.3f else 0.7f),
        elevation = 1.dp
    ) {
        Column(Modifier.padding(AppSizes.paddingMedium), horizontalAlignment = Alignment.CenterHorizontally) {
            val petit = MaterialTheme.typography.caption
            Text(translate(ConsultationEdit.ESTIMATION), style = petit, color = Color.Gray)
            if (estimation == null) {
                Text(translate(ConsultationEdit.ESTIMATION_REQUIRES), style = petit, color = Color.Gray)
            } else {
                Text(
                    text = "${TextUtils.formatDecimal(estimation, 2)} kg",
                    style = MaterialTheme.typography.body1,
                    fontWeight = FontWeight.Bold,
                    color = VetNutriColors.Primary
                )
                if (aReprendre) TextButton(onClick = onReprendre) {
                    Text(translate(ConsultationEdit.USE_ESTIMATION), style = petit)
                }
            }
        }
    }
