package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import fr.vetbrain.vetnutri_mp.Components.RetourSysteme
import fr.vetbrain.vetnutri_mp.Components.RichTextEditor
import fr.vetbrain.vetnutri_mp.Data.AUCUNE_RATION_COCHEE
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.rationsProposees
import fr.vetbrain.vetnutri_mp.Export.DocumentType
import fr.vetbrain.vetnutri_mp.Export.ExportData
import fr.vetbrain.vetnutri_mp.Export.HtmlDocumentBuilder
import fr.vetbrain.vetnutri_mp.Export.HtmlPreviewDialog
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.PdfExporter
import fr.vetbrain.vetnutri_mp.Export.PractitionerInfo
import fr.vetbrain.vetnutri_mp.Export.RichTextContent
import fr.vetbrain.vetnutri_mp.Export.SectionCategory
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalDetail
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.rememberCopierTexte
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Section « Export » de la fiche : ordonnance et compte rendu d'une consultation

private const val TAG = "AnimalDetailOrdonnance"
private const val DELAI_ENREGISTREMENT_MS = 400L

/** Ce que l'utilisateur écrit et choisit pour l'ordonnance et le compte rendu ; gardé avec la consultation. */
internal data class SaisieOrdonnance(
    val anamnese: String = "",
    val examenClinique: String = "",
    val facteurClef: String = "",
    val complement: String = "",
    /** Conseils de la bibliothèque. */
    val conseils: List<HtmlSection> = emptyList(),
    /** Sections rédigées pour cette consultation. */
    val sections: List<HtmlSection> = emptyList(),
    /** Rations cochées par l'utilisateur ; null tant qu'il n'a rien choisi : les rations proposées le sont d'office. */
    val rations: Set<String>? = null
) {
    constructor(consultation: ConsultationEv, conseilsProposes: List<HtmlSection>) : this(
        anamnese = consultation.prescriptionAnamnese,
        examenClinique = consultation.prescriptionExamenClinique,
        facteurClef = consultation.prescriptionFacteurNutritionnelClef,
        complement = consultation.prescriptionAdditionalText,
        conseils = conseilsProposes.choisisDans(consultation),
        sections = consultation.prescriptionLocalHtmlSections.toList(),
        rations = consultation.prescriptionSelectedRationIds.ifEmpty { null }?.toSet()?.minus(AUCUNE_RATION_COCHEE)
    )

    fun ecriteDans(consultation: ConsultationEv): ConsultationEv = consultation.copy(
        prescriptionAnamnese = anamnese,
        prescriptionExamenClinique = examenClinique,
        prescriptionFacteurNutritionnelClef = facteurClef,
        prescriptionAdditionalText = complement,
        prescriptionSelectedConseilIds = conseils.map { it.id }.toMutableList(),
        prescriptionLocalHtmlSections = sections.toMutableList(),
        prescriptionSelectedRationIds =
            rations?.ifEmpty { setOf(AUCUNE_RATION_COCHEE) }.orEmpty().toMutableList()
    )

    /** Rations de [consultation] cochées dans l'ordonnance. */
    fun rationsCochees(consultation: ConsultationEv?): Set<String> =
        rations ?: consultation?.rationsProposees().orEmpty()

    /**
     * Coche aussi les rations proposées de [consultation] absentes de [connues], donc créées depuis le choix de
     * l'utilisateur ; une étape suit sa ration. S'il a tout décoché, rien ne se coche.
     */
    fun avecNouvellesRations(consultation: ConsultationEv, connues: Set<String>): SaisieOrdonnance {
        val choisies = rations?.takeIf { it.isNotEmpty() } ?: return this
        val nouvelles = consultation.rations
            .filter { !it.actual && it.uuid !in connues && it.uuid !in choisies }
        val principales = nouvelles.filter { it.refRationParente == null }.map { it.uuid }
        val cochees = choisies + principales
        return copy(rations = cochees + nouvelles.filter { it.refRationParente in cochees }.map { it.uuid })
    }
}

private fun List<HtmlSection>.choisisDans(consultation: ConsultationEv): List<HtmlSection> {
    val ids = consultation.prescriptionSelectedConseilIds.toSet()
    return filter { it.id in ids }
}

/** Ordonnance en préparation, gardée quand on passe à une autre section de la fiche. */
@Stable
internal class EtatOrdonnance(private val viewModel: AnimalDetailViewModel, private val portee: CoroutineScope) {
    var saisie by mutableStateOf(SaisieOrdonnance())
        private set

    /** Conseils de la bibliothèque, à ajouter. */
    var conseilsProposes by mutableStateOf(emptyList<HtmlSection>())
        private set
    var praticien by mutableStateOf<PractitionerInfo?>(null)
        private set

    /** Section en cours de rédaction. */
    var brouillon by mutableStateOf(RichTextContent())
    var editeurOuvert by mutableStateOf(false)
    private var enregistrement: Job? = null

    /** Bibliothèque lue ; avant, les conseils choisis dans la consultation sont laissés tels quels. */
    private var conseilsLus = false

    /** Lit la bibliothèque de conseils (pas pendant un [examen]) et le praticien des préférences. */
    suspend fun charger(examen: Boolean) {
        praticien = lirePraticien()
        if (examen) return
        conseilsProposes =
            lireOuNull(TAG, "Conseils illisibles") { viewModel.getActiveAdvices().getOrThrow() } ?: return
        conseilsLus = true
        val consultation = viewModel.selectedConsultation.value ?: return
        if (saisie.conseils.isEmpty()) saisie = saisie.copy(conseils = conseilsProposes.choisisDans(consultation))
    }

    /** Consultation ouverte et ses rations déjà vues. */
    private var ouverte: String? = null
    private var rationsConnues = emptySet<String>()

    /**
     * Suit la consultation affichée. Une autre : reprend ce qui y a été saisi ; l'enregistrement en attente de la
     * précédente suit son cours. La même : coche la ration proposée qui vient d'y être créée.
     */
    fun suivre(consultation: ConsultationEv?) {
        val rations = consultation?.rations.orEmpty().map { it.uuid }.toSet()
        if (consultation == null || consultation.uuid != ouverte) {
            enregistrement = null
            saisie = consultation?.let { SaisieOrdonnance(it, conseilsProposes) } ?: SaisieOrdonnance()
        } else if (rationsConnues.isNotEmpty()) {
            val suivie = saisie.avecNouvellesRations(consultation, rationsConnues)
            if (suivie != saisie) modifier { suivie }
        }
        ouverte = consultation?.uuid
        rationsConnues = rations
    }

    /** Change la saisie et l'enregistre une fois la frappe arrêtée, dans la consultation où elle a été faite. */
    fun modifier(changement: SaisieOrdonnance.() -> SaisieOrdonnance) {
        val nouvelle = saisie.changement()
        saisie = nouvelle
        val id = viewModel.selectedConsultation.value?.uuid ?: return
        val avecConseils = conseilsLus
        enregistrement?.cancel()
        enregistrement = portee.launch {
            delay(DELAI_ENREGISTREMENT_MS)
            // Version du moment : le reste de la consultation a pu changer pendant la frappe
            val consultation = viewModel.selectedConsultation.value?.takeIf { it.uuid == id }
                ?: viewModel.animal.value?.consultations?.firstOrNull { it.uuid == id }
                ?: return@launch
            val ecrite = nouvelle.ecriteDans(consultation)
            val modifiee = if (avecConseils) ecrite
            else ecrite.copy(prescriptionSelectedConseilIds = consultation.prescriptionSelectedConseilIds)
            if (modifiee != consultation) viewModel.updateConsultation(modifiee)
        }
    }

    /** Ajoute la section rédigée à l'ordonnance et vide l'éditeur. */
    fun ajouterLeBrouillon() {
        val section = HtmlSection(
            id = "section_${maintenantMs()}",
            title = translate(AnimalDetail.CUSTOM_SECTION_TITLE, (saisie.sections.size + 1).toString()),
            content = brouillon,
            category = SectionCategory.CUSTOM
        )
        modifier { copy(sections = sections + section) }
        brouillon = RichTextContent()
        editeurOuvert = false
    }

    fun compteRendu(animal: AnimalEv) =
        CompteRendu(animal, viewModel.selectedConsultation.value, praticien, saisie)

    /** Page de l'ordonnance, avec le praticien tel que ses préférences le décrivent maintenant. */
    suspend fun ordonnanceEnHtml(animal: AnimalEv): String {
        val consultation = viewModel.selectedConsultation.value
        val donnees = ExportData(
            animal = animal,
            ration = null,
            reference = null,
            conseils = listOf(translate(AnimalDetail.DEFAULT_ADVICE_HYDRATION)),
            title = translate(AnimalDetail.PRESCRIPTION_TITLE),
            additionalText = saisie.complement,
            htmlSections = saisie.conseils + saisie.sections,
            rations = saisie.rationsCochees(consultation).let { cochees ->
                consultation?.rations.orEmpty().filter { it.uuid in cochees }
            },
            practitioner = lirePraticien(),
            // Plan évolutif : tableau ingrédients × étapes
            consultation = consultation
        )
        return HtmlDocumentBuilder.buildHtml(DocumentType.PRESCRIPTION, donnees)
    }

    fun enPdf(document: DocumentAImprimer) {
        portee.launch(AppDispatchers.IO) { PdfExporter.exportHtmlDocument(document.html, document.nomFichier) }
    }

    private suspend fun lirePraticien(): PractitionerInfo? =
        lireOuNull(TAG, "Préférences du praticien illisibles") { viewModel.getLoadedPreferences() }?.let {
            PractitionerInfo(
                nom = it.nomUtilisateur,
                numeroOrdre = it.numeroOrdre,
                adressePostale = it.adressePostale,
                codePostal = it.codePostal,
                ville = it.ville,
                telephone = it.telephone,
                email = it.email
            )
        }
}

/** Document montré en aperçu, prêt à être mis en PDF. */
internal class DocumentAImprimer(val html: String, val nomFichier: String)

/** Ordonnance de la fiche affichée, qui suit la consultation choisie. */
@Composable
internal fun rememberEtatOrdonnance(viewModel: AnimalDetailViewModel, examen: Boolean): EtatOrdonnance {
    val portee = rememberCoroutineScope()
    val etat = remember(viewModel) { EtatOrdonnance(viewModel, portee) }
    val consultation by viewModel.selectedConsultation.collectAsState()
    LaunchedEffect(etat, consultation?.uuid, consultation?.rations?.map { it.uuid }) { etat.suivre(consultation) }
    LaunchedEffect(etat) { etat.charger(examen) }
    return etat
}

/** Préparation de l'ordonnance et du compte rendu, ou rédaction d'une section à y ajouter. */
@Composable
internal fun SectionOrdonnance(
    etat: EtatOrdonnance,
    viewModel: AnimalDetailViewModel,
    animal: AnimalEv,
    examen: Boolean,
    onMessage: (String) -> Unit
) {
    if (etat.editeurOuvert) {
        EditeurDeSection(etat)
        return
    }
    val consultation by viewModel.selectedConsultation.collectAsState()
    var apercu by remember { mutableStateOf<DocumentAImprimer?>(null) }
    var bibliothequeOuverte by remember { mutableStateOf(false) }
    val copier = rememberCopierTexte()
    val portee = rememberCoroutineScope()
    val saisie = etat.saisie
    fun nomDuPdf(suite: String) = nomDeFichier(animal, consultation?.date?.toString()) + suite + ".pdf"

    PrescriptionPreparationPanel(
        consultation = consultation,
        selectedRationIds = saisie.rationsCochees(consultation),
        onSelectedRationIdsChange = { etat.modifier { copy(rations = it) } },
        isExamMode = examen,
        selectedConseils = saisie.conseils,
        onRemoveConseil = { retire -> etat.modifier { copy(conseils = conseils.filter { it.id != retire.id }) } },
        onAddConseil = { bibliothequeOuverte = true },
        localSections = saisie.sections,
        onRemoveLocalSection = { retiree ->
            etat.modifier { copy(sections = sections.filter { it.id != retiree.id }) }
        },
        onOpenSectionEditor = { etat.editeurOuvert = true },
        anamnese = saisie.anamnese,
        onAnamneseChange = { etat.modifier { copy(anamnese = it) } },
        examenClinique = saisie.examenClinique,
        onExamenCliniqueChange = { etat.modifier { copy(examenClinique = it) } },
        facteurNutritionnelClef = saisie.facteurClef,
        onFacteurNutritionnelClefChange = { etat.modifier { copy(facteurClef = it) } },
        additionalText = saisie.complement,
        onAdditionalTextChange = { etat.modifier { copy(complement = it) } },
        onCopyCompteRendu = {
            copier(etat.compteRendu(animal).enTexte())
            onMessage(translate(AnimalDetail.CR_COPY_SUCCESS))
        },
        onPreviewCompteRendu = {
            apercu = DocumentAImprimer(etat.compteRendu(animal).enHtml(), nomDuPdf("_CR"))
        },
        onPreviewPrescription = {
            portee.launch { apercu = DocumentAImprimer(etat.ordonnanceEnHtml(animal), nomDuPdf("")) }
        }
    )

    apercu?.let { document ->
        HtmlPreviewDialog(
            html = document.html,
            isVisible = true,
            onConfirmExport = {
                etat.enPdf(document)
                apercu = null
            },
            onDismiss = { apercu = null }
        )
    }
    if (bibliothequeOuverte) ConseilPickerDialog(
        availableConseils = etat.conseilsProposes,
        selectedConseils = saisie.conseils,
        onAdd = { ajoute -> etat.modifier { copy(conseils = conseils + ajoute) } },
        onDismiss = { bibliothequeOuverte = false }
    )
}

/** Rédaction d'une section mise en forme, ajoutée ensuite à l'ordonnance. */
@Composable
private fun EditeurDeSection(etat: EtatOrdonnance) {
    RetourSysteme { etat.editeurOuvert = false }
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(AppSizes.paddingMedium),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = translate(AnimalDetail.HTML_EDITOR),
                style = MaterialTheme.typography.h6,
                color = VetNutriColors.Primary
            )
            Button(
                onClick = { etat.editeurOuvert = false },
                colors = ButtonDefaults.buttonColors(VetNutriColors.Secondary, VetNutriColors.OnSecondary)
            ) { Text(translate(AnimalDetail.BACK_TO_EXPORT)) }
        }
        RichTextEditor(
            content = etat.brouillon,
            onContentChange = { etat.brouillon = it },
            modifier = Modifier.weight(1f)
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(AppSizes.paddingMedium),
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            Button(onClick = etat::ajouterLeBrouillon, enabled = etat.brouillon.blocks.isNotEmpty()) {
                Text(translate(AnimalDetail.ADD_SECTION))
            }
            OutlinedButton(onClick = { etat.brouillon = RichTextContent() }) {
                Text(translate("commun.effacer"))
            }
        }
    }
}
