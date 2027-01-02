package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.TextFieldDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import fr.vetbrain.vetnutri_mp.Components.CaseACocher
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.PlanEvolutif
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.sortedForDisplay
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalDetail
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.enTexte

private val FORME_LIGNE = RoundedCornerShape(8.dp)

/**
 * Préparation de l'ordonnance et du compte rendu : rations, conseils, sections personnalisées et textes du compte
 * rendu, avec une barre d'actions fixe en bas. Sans état : la vue appelante garde l'état (persisté dans la
 * consultation) et construit les documents.
 */
@Composable
fun PrescriptionPreparationPanel(
    consultation: ConsultationEv?,
    selectedRationIds: Set<String>,
    onSelectedRationIdsChange: (Set<String>) -> Unit,
    isExamMode: Boolean,
    selectedConseils: List<HtmlSection>,
    onRemoveConseil: (HtmlSection) -> Unit,
    onAddConseil: () -> Unit,
    localSections: List<HtmlSection>,
    onRemoveLocalSection: (HtmlSection) -> Unit,
    onOpenSectionEditor: () -> Unit,
    anamnese: String,
    onAnamneseChange: (String) -> Unit,
    examenClinique: String,
    onExamenCliniqueChange: (String) -> Unit,
    facteurNutritionnelClef: String,
    onFacteurNutritionnelClefChange: (String) -> Unit,
    additionalText: String,
    onAdditionalTextChange: (String) -> Unit,
    onCopyCompteRendu: () -> Unit,
    onPreviewCompteRendu: () -> Unit,
    onPreviewPrescription: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rations = remember(consultation) {
        consultation?.let { PlanEvolutif.rationsPrincipales(it).sortedForDisplay() }.orEmpty()
    }

    @Composable
    fun Selection() {
        CarteRations(consultation, rations, selectedRationIds, onSelectedRationIdsChange)
        CarteConseils(
            isExamMode = isExamMode,
            selectedConseils = selectedConseils,
            onRemoveConseil = onRemoveConseil,
            onAddConseil = onAddConseil,
            localSections = localSections,
            onRemoveLocalSection = onRemoveLocalSection,
            onOpenSectionEditor = onOpenSectionEditor
        )
    }

    @Composable
    fun CompteRendu() = CarteSection(Icons.Filled.Description, translate(AnimalDetail.PRESCRIPTION_REPORT_TITLE)) {
        ChampCompteRendu(translate(AnimalDetail.CR_SECTION_ANAMNESE), anamnese, onAnamneseChange)
        ChampCompteRendu(translate(AnimalDetail.CR_EXAM_CLINIQUE), examenClinique, onExamenCliniqueChange)
        ChampCompteRendu(
            translate(AnimalDetail.CR_KEY_NUTRITIONAL_FACTOR), facteurNutritionnelClef,
            onFacteurNutritionnelClefChange, lignes = 4
        )
        ChampCompteRendu(translate(AnimalDetail.ADDITIONAL_TEXT_LABEL), additionalText, onAdditionalTextChange)
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        val large = maxWidth >= 900.dp
        Column(Modifier.fillMaxSize()) {
            EnTetePanneau(consultation)
            val espacement = Arrangement.spacedBy(AppSizes.paddingMedium)
            Box(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(AppSizes.paddingMedium)
            ) {
                if (large) Row(Modifier.fillMaxWidth(), horizontalArrangement = espacement) {
                    Column(Modifier.weight(1f), verticalArrangement = espacement) { Selection() }
                    Column(Modifier.weight(1f), verticalArrangement = espacement) { CompteRendu() }
                } else Column(Modifier.fillMaxWidth(), verticalArrangement = espacement) {
                    Selection()
                    CompteRendu()
                }
            }
            BarreActions(
                large = large,
                resume = translate(
                    AnimalDetail.PRESCRIPTION_SUMMARY,
                    rations.count { it.uuid in selectedRationIds }.toString(),
                    (selectedConseils.size + localSections.size).toString()
                ),
                sansRation = rations.isNotEmpty() && rations.none { it.uuid in selectedRationIds },
                ordonnanceActive = consultation != null,
                onCopyCompteRendu = onCopyCompteRendu,
                onPreviewCompteRendu = onPreviewCompteRendu,
                onPreviewPrescription = onPreviewPrescription
            )
        }
    }
}

@Composable
private fun EnTetePanneau(consultation: ConsultationEv?) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = AppSizes.paddingMedium).padding(top = AppSizes.paddingMedium)
    ) {
        Text(
            translate(AnimalDetail.EXPORT_DOCUMENTS_TITLE),
            style = MaterialTheme.typography.h5,
            fontWeight = FontWeight.SemiBold,
            color = VetNutriColors.Primary
        )
        if (consultation == null) Discret(translate(AnimalDetail.NO_CONSULTATION_FOR_PRESCRIPTION))
        else consultation.date?.let {
            Discret(translate(AnimalDetail.PRESCRIPTION_CONSULTATION_OF, it.enTexte()))
        }
    }
}

@Composable
private fun Discret(texte: String) = TexteDiscret(texte, MaterialTheme.typography.body2)

/** Carte de section : icône dans une pastille, titre, action facultative, contenu. */
@Composable
private fun CarteSection(
    icone: ImageVector,
    titre: String,
    action: @Composable () -> Unit = {},
    contenu: @Composable ColumnScope.() -> Unit
) = Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    elevation = 0.dp,
    border = BorderStroke(1.dp, VetNutriColors.Primary.copy(alpha = 0.15f))
) {
    Column(
        Modifier.padding(AppSizes.paddingMedium), verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).clip(CircleShape).background(VetNutriColors.Primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) { Icon(icone, contentDescription = null, Modifier.size(18.dp), VetNutriColors.Primary) }
            Text(
                titre,
                style = MaterialTheme.typography.subtitle1,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).padding(start = AppSizes.paddingSmall)
            )
            action()
        }
        contenu()
    }
}

/** Pastille de statut (ration actuelle ou proposée, plan évolutif). */
@Composable
private fun Pastille(texte: String, couleur: Color) = Text(
    texte,
    style = MaterialTheme.typography.caption,
    fontWeight = FontWeight.Medium,
    color = couleur,
    maxLines = 1,
    modifier = Modifier.clip(RoundedCornerShape(50))
        .background(couleur.copy(alpha = 0.12f))
        .padding(horizontal = 8.dp, vertical = 2.dp)
)

/** Rations à mettre dans l'ordonnance, une par une ou toutes. */
@Composable
private fun CarteRations(
    consultation: ConsultationEv?,
    rations: List<Ration>,
    choisies: Set<String>,
    onChoisir: (Set<String>) -> Unit
) = CarteSection(
    icone = Icons.Filled.Restaurant,
    titre = translate(AnimalDetail.PRESCRIPTION_RATIONS_TITLE),
    action = {
        val toutes = rations.map { it.uuid }.toSet()
        val toutesChoisies = choisies.containsAll(toutes)
        if (rations.size > 1)
            TextButton(onClick = { onChoisir(if (toutesChoisies) choisies - toutes else choisies + toutes) }) {
                Text(
                    translate(
                        if (toutesChoisies) AnimalDetail.PRESCRIPTION_DESELECT_ALL
                        else AnimalDetail.PRESCRIPTION_SELECT_ALL
                    )
                )
            }
    }
) {
    if (consultation == null) Discret(translate(AnimalDetail.NO_CONSULTATION_FOR_PRESCRIPTION))
    else if (rations.isEmpty()) Discret(translate(AnimalDetail.NO_RATION_AVAILABLE))
    else rations.forEach { ration ->
        val choisie = ration.uuid in choisies
        LigneRation(ration, PlanEvolutif.etapesDe(consultation, ration).size, choisie) {
            onChoisir(if (choisie) choisies - ration.uuid else choisies + ration.uuid)
        }
    }
}

/** Ration à cocher : nom, statut, rations du plan évolutif et quantité totale. */
@Composable
private fun LigneRation(ration: Ration, nbEtapes: Int, choisie: Boolean, onBasculer: () -> Unit) {
    val primaire = VetNutriColors.Primary
    Row(
        Modifier.fillMaxWidth()
            .clip(FORME_LIGNE)
            .background(if (choisie) primaire.copy(alpha = 0.07f) else Color.Transparent)
            .border(1.dp, if (choisie) primaire.copy(alpha = 0.45f) else Color.Gray.copy(alpha = 0.2f), FORME_LIGNE)
            .clickable(onClick = onBasculer)
            .padding(end = AppSizes.paddingMedium, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CaseACocher(choisie, { onBasculer() })
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                ration.name.ifBlank { "—" },
                style = MaterialTheme.typography.body1,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (ration.actual) Pastille(translate(AnimalDetail.RATION_CURRENT), VetNutriColors.RationActuelle)
                else Pastille(translate(AnimalDetail.RATION_PROPOSED), primaire)
                if (nbEtapes > 0) Pastille(
                    translate(AnimalDetail.PRESCRIPTION_PLAN_STEPS, (nbEtapes + 1).toString()),
                    VetNutriColors.PrimaryVariant
                )
            }
        }
        Text(
            "${TextUtils.formatDecimal(ration.getQuantiteTotale(), 0)} ${translate("unite.grammesParJour")}",
            style = MaterialTheme.typography.body2,
            color = MaterialTheme.colors.onSurface.copy(alpha = 0.7f)
        )
    }
}

/** Conseils et sections personnalisées ajoutés aux documents ; indisponibles en examen. */
@Composable
private fun CarteConseils(
    isExamMode: Boolean,
    selectedConseils: List<HtmlSection>,
    onRemoveConseil: (HtmlSection) -> Unit,
    onAddConseil: () -> Unit,
    localSections: List<HtmlSection>,
    onRemoveLocalSection: (HtmlSection) -> Unit,
    onOpenSectionEditor: () -> Unit
) = CarteSection(Icons.Filled.Lightbulb, translate(AnimalDetail.PRESCRIPTION_ADVICE_TITLE)) {
    if (isExamMode) {
        Discret(translate(AnimalDetail.CUSTOM_ADVICE_UNAVAILABLE_EXAM_MODE))
        return@CarteSection
    }
    if (selectedConseils.isEmpty() && localSections.isEmpty())
        Discret(translate(AnimalDetail.PRESCRIPTION_NO_ADVICE))
    selectedConseils.forEach { LigneElement(it.title, it.category.libelle()) { onRemoveConseil(it) } }
    if (localSections.isNotEmpty()) TexteDiscret(
        translate(AnimalDetail.PRESCRIPTION_CUSTOM_SECTIONS, localSections.size.toString()),
        MaterialTheme.typography.overline, Modifier.padding(top = AppSizes.paddingSmall)
    )
    localSections.forEach {
        val blocs = translate(AnimalDetail.BLOCKS_COUNT, it.content.blocks.size.toString())
        LigneElement(it.title, blocs) { onRemoveLocalSection(it) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        OutlinedButton(onClick = onAddConseil, shape = FORME_LIGNE) {
            IconeDeBouton(Icons.Filled.Add)
            Text(translate(AnimalDetail.ADD_ADVICE))
        }
        TextButton(onClick = onOpenSectionEditor) {
            IconeDeBouton(Icons.Filled.Edit)
            Text(translate(AnimalDetail.PRESCRIPTION_NEW_SECTION))
        }
    }
}

@Composable
private fun IconeDeBouton(icone: ImageVector) {
    Icon(icone, contentDescription = null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(6.dp))
}

/** Conseil ou section ajouté : titre, détail discret, bouton de retrait. */
@Composable
private fun LigneElement(titre: String, detail: String, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(FORME_LIGNE)
            .background(VetNutriColors.Primary.copy(alpha = 0.05f))
            .padding(start = AppSizes.paddingMedium, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                titre,
                style = MaterialTheme.typography.body2,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            TexteDiscret(detail)
        }
        IconButton(onClick = onRemove) {
            Icon(Icons.Filled.Close, translate(General.DELETE), Modifier.size(18.dp), couleurDiscrete())
        }
    }
}

/** Texte libre du compte rendu, de deux à [lignes] lignes visibles. */
@Composable
private fun ChampCompteRendu(libelle: String, valeur: String, onChange: (String) -> Unit, lignes: Int = 6) = ChampTexte(
    value = valeur,
    onValueChange = onChange,
    label = { Text(libelle) },
    minLines = 2,
    maxLines = lignes,
    shape = FORME_LIGNE,
    colors = TextFieldDefaults.outlinedTextFieldColors(
        focusedBorderColor = VetNutriColors.Primary,
        focusedLabelColor = VetNutriColors.Primary,
        cursorColor = VetNutriColors.Primary
    ),
    modifier = Modifier.fillMaxWidth()
)

/**
 * Résumé et actions. Téléphone : l'ordonnance sur toute la largeur, les deux actions du compte rendu dessous et sur
 * deux lignes au plus, pour que les libellés ne soient pas tronqués.
 */
@Composable
private fun BarreActions(
    large: Boolean,
    resume: String,
    /** Aucune ration cochée alors qu'il y en a : le dire avant l'aperçu. */
    sansRation: Boolean,
    ordonnanceActive: Boolean,
    onCopyCompteRendu: () -> Unit,
    onPreviewCompteRendu: () -> Unit,
    onPreviewPrescription: () -> Unit
) = Surface(elevation = 8.dp, color = MaterialTheme.colors.surface) {
    @Composable
    fun Resume(modifier: Modifier) = Text(
        if (sansRation) translate("ordonnance.aucuneRationCochee") else resume,
        modifier,
        if (sansRation) MaterialTheme.colors.error else MaterialTheme.colors.onSurface.copy(alpha = 0.7f),
        style = if (large) MaterialTheme.typography.body2 else MaterialTheme.typography.caption
    )

    @Composable
    fun Ordonnance(modifier: Modifier) =
        Button(onClick = onPreviewPrescription, modifier = modifier, enabled = ordonnanceActive, shape = FORME_LIGNE) {
            IconeDeBouton(Icons.Filled.Description)
            Text(translate(AnimalDetail.PREVIEW_PRESCRIPTION), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }

    @Composable
    fun CompteRendu(modifier: Modifier) {
        val lignes = if (large) 1 else 2
        BoutonCompteRendu(
            Icons.Filled.ContentCopy, translate(AnimalDetail.PRESCRIPTION_COPY_REPORT), lignes, modifier,
            onCopyCompteRendu
        )
        BoutonCompteRendu(
            Icons.Filled.Visibility, translate(AnimalDetail.PRESCRIPTION_PREVIEW_REPORT), lignes, modifier,
            onPreviewCompteRendu
        )
    }

    if (large) Row(
        Modifier.fillMaxWidth().padding(AppSizes.paddingMedium),
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Resume(Modifier.weight(1f))
        CompteRendu(Modifier)
        Ordonnance(Modifier)
    } else Column(
        Modifier.fillMaxWidth().padding(AppSizes.paddingSmall),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)
    ) {
        Resume(Modifier)
        Ordonnance(Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingXSmall)) { CompteRendu(Modifier.weight(1f)) }
    }
}

@Composable
private fun BoutonCompteRendu(
    icone: ImageVector,
    texte: String,
    lignes: Int,
    modifier: Modifier,
    onClick: () -> Unit
) = OutlinedButton(onClick = onClick, shape = FORME_LIGNE, modifier = modifier) {
    IconeDeBouton(icone)
    Text(texte, maxLines = lignes, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
}

/**
 * Choix des conseils à ajouter : recherche par titre ou catégorie, un clic ajoute le conseil ; ceux déjà présents
 * sont cochés.
 */
@Composable
fun ConseilPickerDialog(
    availableConseils: List<HtmlSection>,
    selectedConseils: List<HtmlSection>,
    onAdd: (HtmlSection) -> Unit,
    onDismiss: () -> Unit
) {
    var recherche by remember { mutableStateOf("") }
    val dejaAjoutes = remember(selectedConseils) { selectedConseils.map { it.id }.toSet() }
    val trouves = remember(availableConseils, recherche) {
        availableConseils.filter { Recherche.correspond(recherche, it.title, it.category.libelle()) }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(max = 600.dp), shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                Modifier.padding(AppSizes.paddingMedium),
                verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        translate(AnimalDetail.ADD_ADVICE),
                        style = MaterialTheme.typography.h6,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = translate(General.CLOSE))
                    }
                }
                ChampTexte(
                    value = recherche,
                    onValueChange = { recherche = it },
                    placeholder = { Text(translate(AnimalDetail.SEARCH_ADVICE_HINT)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = if (recherche.isEmpty()) null else ({
                        IconButton(onClick = { recherche = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = null)
                        }
                    }),
                    singleLine = true,
                    shape = FORME_LIGNE,
                    modifier = Modifier.fillMaxWidth()
                )
                if (trouves.isEmpty()) Discret(translate(AnimalDetail.PRESCRIPTION_NO_ADVICE_FOUND))
                LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(trouves, key = { it.id }) { conseil ->
                        LigneConseil(conseil, conseil.id in dejaAjoutes) { onAdd(conseil) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text(translate(General.CLOSE)) }
                }
            }
        }
    }
}

@Composable
private fun LigneConseil(conseil: HtmlSection, dejaAjoute: Boolean, onAjouter: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(FORME_LIGNE)
            .background(if (dejaAjoute) VetNutriColors.Primary.copy(alpha = 0.08f) else Color.Transparent)
            .border(1.dp, Color.Gray.copy(alpha = 0.2f), FORME_LIGNE)
            .clickable(enabled = !dejaAjoute, onClick = onAjouter)
            .padding(horizontal = AppSizes.paddingMedium, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(conseil.title, style = MaterialTheme.typography.body1, fontWeight = FontWeight.Medium)
            TexteDiscret(conseil.category.libelle())
        }
        Icon(
            if (dejaAjoute) Icons.Filled.Check else Icons.Filled.Add,
            contentDescription = translate(if (dejaAjoute) AnimalDetail.SELECTED else General.ADD),
            tint = VetNutriColors.Primary
        )
    }
}
