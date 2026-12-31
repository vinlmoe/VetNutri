package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.ChampActivite
import fr.vetbrain.vetnutri_mp.Components.ChampListe
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Data.CoefP
import fr.vetbrain.vetnutri_mp.Data.ConsultationKeyword
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.ConsultationEdit
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Variables
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.TextUtils

// Éditeur de consultation : note d'état corporel, coefficients, référentiels, mots-clés et variables

/** Description d'une [note] d'état corporel, de 1 à 9. */
internal fun descriptionNec(note: Int): String = translate("consultation.edit.bcs.desc.$note")

/** Note d'état corporel sur 9, choisie dans une fenêtre qui décrit chaque note. */
@Composable
internal fun SelecteurNec(nec: Int?, onChange: (Int?) -> Unit) {
    SelecteurEnFenetre(
        titre = translate(ConsultationEdit.BCS_SELECTOR_LABEL),
        valeur = nec?.let { "$it/9 - ${descriptionNec(it)}" } ?: translate(ConsultationEdit.BCS_NONE_SELECTED),
        libelle = translate(ConsultationEdit.BCS_FIELD_LABEL),
        action = translate(ConsultationEdit.BCS_SELECT_TOOLTIP),
        options = (1..9).toList(),
        choisie = { it == nec },
        onChoix = onChange,
        onEffacer = if (nec != null) ({ onChange(null) }) else null,
        trait = true
    ) { note ->
        Text(
            text = "$note/9",
            style = MaterialTheme.typography.h6,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        Text(descriptionNec(note), style = MaterialTheme.typography.body2, color = Color.Gray)
    }
}

/** Coefficient d'ajustement [nom], choisi parmi ceux du référentiel. */
@Composable
internal fun CoefficientSelector(
    nom: String,
    valeurSelectionnee: Double?,
    descriptionSelectionnee: String?,
    coefficients: List<CoefP>,
    onCoefficientSelected: (CoefP) -> Unit
) = SelecteurEnFenetre(
    titre = nom,
    valeur = if (valeurSelectionnee != null && descriptionSelectionnee != null)
        "$descriptionSelectionnee (${TextUtils.formatDecimal(valeurSelectionnee, 2)})"
    else translate(ConsultationEdit.COEF_SELECTOR_NONE),
    libelle = translate(ConsultationEdit.COEF_SELECTOR_LABEL),
    action = translate(ConsultationEdit.COEF_SELECTOR_NONE),
    options = coefficients,
    choisie = { it.description == descriptionSelectionnee },
    onChoix = onCoefficientSelected
) { coef ->
    Text(
        text = coef.description ?: translate(ConsultationEdit.REF_COEF_NO_DESC),
        style = MaterialTheme.typography.body1
    )
    Text(
        text = translate(ConsultationEdit.COEF_VAL_LABEL, coef.coef?.toString() ?: "0.0"),
        style = MaterialTheme.typography.body2,
        color = Color.Gray
    )
}

/** Champ sous son [titre], dont la valeur se choisit dans une fenêtre : une ligne par option, décrite par [contenu]. */
@Composable
private fun <T> SelecteurEnFenetre(
    titre: String,
    valeur: String,
    libelle: String,
    action: String,
    options: List<T>,
    choisie: (T) -> Boolean,
    onChoix: (T) -> Unit,
    onEffacer: (() -> Unit)? = null,
    trait: Boolean = false,
    contenu: @Composable (T) -> Unit
) {
    var ouvert by remember { mutableStateOf(false) }

    Column {
        Text(
            text = titre,
            style = MaterialTheme.typography.subtitle1,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        ChampListe(
            valeur = valeur,
            libelle = libelle,
            action = action,
            onOuvrir = { ouvert = true },
            modifier = Modifier.fillMaxWidth(),
            onEffacer = onEffacer,
            actionEffacer = translate(ConsultationEdit.BCS_CLEAR_TOOLTIP)
        )
    }

    if (ouvert) AppAlertDialog(
        onDismissRequest = { ouvert = false },
        title = { Text(translate(ConsultationEdit.BCS_DIALOG_TITLE, titre)) },
        text = {
            LazyColumn {
                items(options) { option ->
                    LigneRadio(
                        choisi = choisie(option),
                        onChoisir = {
                            onChoix(option)
                            ouvert = false
                        },
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    ) {
                        Spacer(Modifier.width(8.dp))
                        Column { contenu(option) }
                    }
                    if (trait) TraitDeListe()
                }
            }
        },
        confirmButton = { BoutonFermer { ouvert = false } }
    )
}

@Composable
private fun TraitDeListe() = Divider(color = Color.LightGray.copy(alpha = 0.3f))

@Composable
private fun BoutonFermer(onClick: () -> Unit) = TextButton(onClick = onClick) { Text(translate(General.CLOSE)) }

/**
 * Fenêtre de choix parmi de nombreux [elements] : recherche dans leurs [textes], nombre de résultats, puis [liste] des
 * éléments trouvés. [enTete] reçoit le texte cherché et s'affiche sous le champ.
 */
@Composable
private fun <T> DialogueRecherche(
    titre: String,
    libelle: String,
    elements: List<T>,
    textes: (T) -> List<String?>,
    cleResultats: String,
    onFermer: () -> Unit,
    hauteur: Dp = 400.dp,
    enTete: @Composable (String) -> Unit = {},
    liste: LazyListScope.(List<T>) -> Unit
) {
    var recherche by remember { mutableStateOf("") }
    val trouves = remember(elements, recherche) {
        elements.filter { Recherche.correspond(recherche, *textes(it).toTypedArray()) }
    }

    AppAlertDialog(
        onDismissRequest = onFermer,
        title = { Text(titre) },
        text = {
            Column(Modifier.width(500.dp).height(hauteur)) {
                ChampRecherche(recherche, { recherche = it }, libelle)
                enTete(recherche.trim())
                Text(
                    text = translate(cleResultats, trouves.size.toString()),
                    style = MaterialTheme.typography.caption,
                    color = Color.Gray,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) { liste(trouves) }
            }
        },
        confirmButton = { BoutonFermer(onFermer) }
    )
}

/** Référentiel général [choisi] parmi [references], par son identifiant ; vide : aucun. */
@Composable
internal fun ReferenceGeneraleDialog(
    choisi: String,
    references: List<ReferenceEv>,
    onChoix: (String) -> Unit,
    onFermer: () -> Unit
) = DialogueRecherche(
    titre = translate(ConsultationEdit.REF_GENERAL_DIALOG_TITLE),
    libelle = translate(ConsultationEdit.REF_SEARCH_LABEL),
    elements = references,
    textes = { listOf(it.nom, it.description) },
    cleResultats = ConsultationEdit.REF_SEARCH_RESULTS,
    onFermer = onFermer
) { trouves ->
    item {
        LigneRadio(choisi.isEmpty(), { onChoix("") }, Modifier.fillMaxWidth().padding(4.dp)) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = translate(ConsultationEdit.REF_NONE),
                style = MaterialTheme.typography.body1,
                fontWeight = FontWeight.Bold
            )
        }
    }
    items(trouves, key = { it.uuid }) { reference ->
        LigneRadio(
            choisi = reference.uuid == choisi,
            onChoisir = { onChoix(reference.uuid) },
            modifier = Modifier.fillMaxWidth().padding(4.dp)
        ) { DescriptionReference(reference, VetNutriColors.Primary) }
        TraitDeListe()
    }
}

/** Référentiels de maladies à cocher ; [references] sont déjà celles de l'espèce. */
@Composable
internal fun ReferenceMaladieDialog(
    choisies: List<String>,
    references: List<ReferenceEv>,
    onChoix: (List<String>) -> Unit,
    onFermer: () -> Unit
) = DialogueRecherche(
    titre = translate(ConsultationEdit.REF_DISEASE_DIALOG_TITLE),
    libelle = translate(ConsultationEdit.REF_DISEASE_SEARCH_LABEL),
    elements = references,
    textes = { listOf(it.nom, it.description) },
    cleResultats = ConsultationEdit.REF_DISEASE_SEARCH_RESULTS,
    onFermer = onFermer
) { trouves ->
    items(trouves, key = { it.uuid }) { reference ->
        LigneCochee(reference.uuid, choisies, onChoix) { DescriptionReference(reference, VetNutriColors.Secondary) }
    }
}

/** Ligne d'une liste à cocher : [id] est ajouté aux [choisis] ou en est retiré. */
@Composable
private fun LigneCochee(
    id: String,
    choisis: List<String>,
    onChoix: (List<String>) -> Unit,
    contenu: @Composable () -> Unit
) {
    LigneACocher(
        coche = id in choisis,
        onCoche = { coche -> onChoix(if (coche) choisis + id else choisis - id) },
        modifier = Modifier.fillMaxWidth().padding(4.dp)
    ) { contenu() }
    TraitDeListe()
}

/** Nom, description et espèce d'un référentiel dans une liste de choix. */
@Composable
private fun DescriptionReference(reference: ReferenceEv, couleurEspece: Color) {
    Column(Modifier.padding(start = 8.dp)) {
        Text(
            text = reference.nom.ifBlank { translate(ConsultationEdit.REF_NO_NAME) },
            style = MaterialTheme.typography.body1,
            fontWeight = FontWeight.Medium
        )
        if (reference.description.isNotBlank()) Text(
            text = reference.description,
            style = MaterialTheme.typography.body2,
            color = Color.Gray,
            maxLines = 2
        )
        Text(
            text = translate(ConsultationEdit.REF_SPECIES_LABEL, reference.espece.translateEnum()),
            style = MaterialTheme.typography.caption,
            color = couleurEspece
        )
    }
}

/** Mots-clés de la consultation à cocher ; un texte cherché qui n'en est pas encore un peut être créé. */
@Composable
internal fun ConsultationKeywordDialog(
    choisis: List<String>,
    motsCles: List<ConsultationKeyword>,
    onChoix: (List<String>) -> Unit,
    onCreation: (ConsultationKeyword) -> Unit,
    onFermer: () -> Unit
) = DialogueRecherche(
    titre = translate(ConsultationEdit.KEYWORDS_DIALOG_TITLE),
    libelle = translate(ConsultationEdit.KEYWORDS_SEARCH_LABEL),
    elements = motsCles,
    textes = { listOf(it.label) },
    cleResultats = ConsultationEdit.KEYWORDS_SEARCH_RESULTS,
    onFermer = onFermer,
    hauteur = 420.dp,
    enTete = { recherche ->
        if (recherche.isNotEmpty()) {
            val existant = motsCles.firstOrNull { it.label.equals(recherche, ignoreCase = true) }
            Spacer(Modifier.height(8.dp))
            if (existant == null) BoutonAjoutConsultation(translate(ConsultationEdit.KEYWORDS_ADD_NEW, recherche)) {
                onCreation(ConsultationKeyword(label = recherche))
            } else BoutonAjoutConsultation(translate(ConsultationEdit.KEYWORDS_ADD_EXISTING, existant.label)) {
                onChoix((choisis + existant.uuid).distinct())
            }
        }
    }
) { trouves ->
    items(trouves, key = { it.uuid }) { motCle ->
        LigneCochee(motCle.uuid, choisis, onChoix) {
            Text(
                text = motCle.label,
                style = MaterialTheme.typography.body1,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
    }
}

/** Bouton à contour, sur toute la largeur, qui ajoute un élément à la consultation. */
@Composable
internal fun BoutonAjoutConsultation(texte: String, onClick: () -> Unit) = OutlinedButton(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
    colors = ButtonDefaults.outlinedButtonColors(contentColor = VetNutriColors.Primary)
) {
    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(AppSizes.iconSizeSmall))
    Spacer(Modifier.width(AppSizes.paddingSmall))
    Text(texte)
}

/** Variable demandée par les équations du référentiel ; [focus] sert à y conduire quand elle manque. */
@Composable
internal fun VariableSupplementaireField(
    variable: VariableKind,
    valeur: Double?,
    onValeur: (Double?) -> Unit,
    focus: FocusRequester? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = AppSizes.paddingXSmall),
        backgroundColor = MaterialTheme.colors.surface,
        elevation = 1.dp
    ) {
        Column(Modifier.padding(AppSizes.paddingMedium)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = nomVariable(variable) + " *",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.subtitle1,
                    fontWeight = FontWeight.Medium,
                    color = VetNutriColors.Primary
                )
                Text(variable.label, style = MaterialTheme.typography.caption, color = Color.Gray)
            }
            descriptionVariable(variable)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.caption,
                    color = Color.Gray,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }
            if (variable == VariableKind.Activity) ChampActivite(
                libelle = nomVariable(variable),
                valeur = valeur,
                onChange = onValeur,
                modifier = Modifier.fillMaxWidth().then(focus?.let { Modifier.focusRequester(it) } ?: Modifier)
            ) else ChampNombrePositif(
                valeur = valeur,
                onValeur = onValeur,
                libelle = translate(ConsultationEdit.VAR_VALUE_LABEL),
                icone = AppIcons.Analysis,
                indication = translate(ConsultationEdit.VAR_VALUE_PLACEHOLDER),
                iconeColoree = true,
                focus = focus
            )
        }
    }
}

/** Explication d'une variable d'équation, pour celles qui en ont une. */
private fun descriptionVariable(variable: VariableKind): String? = when (variable) {
    VariableKind.AdultWeight -> Variables.DESC_ADULT_WEIGHT
    VariableKind.LitterSize -> Variables.DESC_LITTER_SIZE
    VariableKind.WeekGestation -> Variables.DESC_WEEK_GESTATION
    VariableKind.WeekLactation -> Variables.DESC_WEEK_LACTATION
    VariableKind.BEE -> Variables.DESC_BEE
    VariableKind.BE -> Variables.DESC_BE
    VariableKind.iBW -> Variables.DESC_IBW
    VariableKind.MW -> Variables.DESC_MW
    VariableKind.Activity -> Variables.DESC_ACTIVITY
    else -> null
}?.let { translate(it) }
