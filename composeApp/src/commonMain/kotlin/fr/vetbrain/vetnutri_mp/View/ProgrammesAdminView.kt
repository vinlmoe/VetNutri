package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Administration.ESPECES_RECHERCHE
import fr.vetbrain.vetnutri_mp.Cas.nomOuInconnu
import fr.vetbrain.vetnutri_mp.Components.AppAlertDialog
import fr.vetbrain.vetnutri_mp.Components.AttenteLigne
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ChampLigne
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.ChoixUnique
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.MessagesEcran
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.TitrePartie
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Recherche.DocumentProgramme
import fr.vetbrain.vetnutri_mp.Recherche.InclusionSuivie
import fr.vetbrain.vetnutri_mp.Recherche.ProgrammeRecherche
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.EcranProgrammesAdmin
import fr.vetbrain.vetnutri_mp.ViewModel.ProgrammesAdminViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SaisieProgramme
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import fr.vetbrain.vetnutri_mp.openPdfFileBase64
import kotlinx.coroutines.launch

/** Programmes de recherche de l'onglet « Recherche » de l'administration. */
@Composable
internal fun ProgrammesAdmin(recherche: String) {
    val synchronisation = LocalSynchronisation.current ?: return
    val viewModel = rememberViewModel(synchronisation) {
        ProgrammesAdminViewModel({ synchronisation.programmesAdmin() })
    }
    LaunchedEffect(viewModel) { viewModel.charger() }
    CarteProgrammesAdmin(viewModel, recherche)
}

@Composable
internal fun CarteProgrammesAdmin(viewModel: ProgrammesAdminViewModel, recherche: String) {
    val ecran by viewModel.ecran.collectAsState()
    var aSupprimer by remember { mutableStateOf<ProgrammeRecherche?>(null) }
    val libre = !ecran.chargement
    EnregistrerFichier(ecran.fichier, viewModel::fichierRemis)

    CarteTitree(
            translate("programme.titre"), translate("programme.admin.aide"),
            action = {
                if (ecran.programmes != null) BoutonPrincipal(translate("programme.nouveau"), enabled = libre) {
                    viewModel.saisir(SaisieProgramme())
                }
            }
    ) {
        AttenteLigne(ecran.chargement)
        // Une fenêtre ouverte montre elle-même son erreur
        if (ecran.saisie == null && ecran.documentsDe == null) MessagesEcran(ecran.message, ecran.erreur)
        if (ecran.absent) TexteDiscret(translate("programme.admin.absent"))
        val programmes = ecran.programmes.orEmpty()
        if (ecran.programmes?.isEmpty() == true) TexteDiscret(translate("programme.admin.aucun"))
        lignesTrouvees(programmes, recherche) { listOf(it.title, it.description, it.contact) }
                .forEachIndexed { i, programme ->
                    if (i > 0) Divider()
                    LigneProgramme(programme, libre, viewModel) { aSupprimer = programme }
                }
    }

    ecran.saisie?.let { DialogueSaisie(it, ecran, viewModel) }
    ecran.programmes?.find { it.id == ecran.documentsDe }?.let { DialogueDocuments(it, ecran, viewModel) }
    ecran.suivi?.let { (programme, inclusions) ->
        DialogueSuivi(programme, inclusions, viewModel::fermerSuivi)
    }
    aSupprimer?.let { programme ->
        ConfirmDialog(
                title = translate("general.delete"),
                message = translate("programme.supprimer.message", programme.title),
                onConfirm = {
                    viewModel.supprimer(programme)
                    aSupprimer = null
                },
                onDismiss = { aSupprimer = null },
                confirmText = translate("general.delete"),
                isDestructive = true
        )
    }
}

@Composable
private fun LigneProgramme(
        programme: ProgrammeRecherche, libre: Boolean, viewModel: ProgrammesAdminViewModel, onSupprimer: () -> Unit
) = Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    val inclus = programme.inclusions?.active ?: 0
    val total = programme.inclusions?.total ?: 0
    Text(programme.title, style = MaterialTheme.typography.body1, fontWeight = FontWeight.Bold)
    Text(
            listOfNotNull(
                    libelle("programme.etat", programme.status),
                    programme.targetInclusions?.let { translate("programme.compte.objectif", "$inclus", "$it") }
                            ?: translate("programme.compte", "$inclus"),
                    (total - inclus).takeIf { it > 0 }?.let { translate("programme.compte.retires", "$it") },
                    translate("programme.version", programme.version.toString())
            ).joinToString(" · "),
            style = MaterialTheme.typography.body2,
            color = if (programme.ouvert) VetNutriColors.Primary else VetNutriColors.PrimaryVariant
    )
    TexteDiscret(translate("programme.especes", especesLisibles(programme.species)))
    FlowRow(mainAxisSpacing = AppSizes.paddingSmall) {
        if (programme.ouvert) {
            BoutonContour(translate("programme.clore"), libre) {
                viewModel.changerEtat(programme, ProgrammeRecherche.CLOS)
            }
        } else {
            BoutonContour(translate(if (programme.brouillon) "programme.ouvrir" else "programme.rouvrir"), libre) {
                viewModel.changerEtat(programme, ProgrammeRecherche.OUVERT)
            }
        }
        BoutonContour(translate("general.edit"), libre) { viewModel.saisir(SaisieProgramme.de(programme)) }
        val documents = programme.documents.count { it.archivedAt == null }
        BoutonContour(translate("programme.documents.nombre", "$documents"), libre) {
            viewModel.ouvrirDocuments(programme)
        }
        if (total > 0) BoutonContour(translate("programme.suivi"), libre) { viewModel.suivre(programme) }
        else BoutonContour(translate("general.delete"), libre, destructif = true, onClick = onSupprimer)
    }
}

@Composable
private fun DialogueSaisie(
        saisie: SaisieProgramme, ecran: EcranProgrammesAdmin, viewModel: ProgrammesAdminViewModel
) {
    val manque = saisie.erreur()
    DialogueFormulaire(
            titre = translate(if (saisie.id == null) "programme.nouveau" else "programme.modifier"),
            confirmer = translate("general.save"),
            actif = !ecran.chargement && manque == null,
            onFermer = { viewModel.saisir(null) },
            onConfirmer = { viewModel.enregistrer() },
            erreur = ecran.erreur
    ) {
        ChampLigne("programme.champ.titre", saisie.titre, 200) { viewModel.saisir(saisie.copy(titre = it)) }
        ChampLong("programme.champ.description", saisie.description, 8000, 3) {
            viewModel.saisir(saisie.copy(description = it))
        }
        ChampLigne("programme.champ.contact", saisie.contact, 500) { viewModel.saisir(saisie.copy(contact = it)) }
        TitrePartie("admin.extraction.especes")
        FlowRow(mainAxisSpacing = AppSizes.paddingSmall) {
            ESPECES_RECHERCHE.forEach { espece ->
                LigneACocher(
                        libelle("admin.extraction.espece", espece), espece in saisie.especes,
                        {
                            val especes = if (it) saisie.especes + espece else saisie.especes - espece
                            viewModel.saisir(saisie.copy(especes = especes))
                        },
                        Modifier.padding(end = 8.dp)
                )
            }
        }
        TexteDiscret(translate("programme.champ.criteres.aide"))
        ChampLong("programme.inclusion", saisie.inclusion, 15_000, 3) { viewModel.saisir(saisie.copy(inclusion = it)) }
        ChampLong("programme.exclusion", saisie.exclusion, 15_000, 2) { viewModel.saisir(saisie.copy(exclusion = it)) }
        ChampLigne(
                "programme.champ.objectif", saisie.objectif, 7, Modifier.widthIn(max = 260.dp),
                clavier = KeyboardType.Number
        ) { texte -> viewModel.saisir(saisie.copy(objectif = texte.filter { it.isDigit() })) }
        LigneACocher(
                translate("programme.champ.consentement"), saisie.consentement,
                { viewModel.saisir(saisie.copy(consentement = it)) }, Modifier.fillMaxWidth()
        )
        manque?.let { TexteDiscret(translate(it)) }
    }
}

@Composable
private fun ChampLong(cle: String, valeur: String, maximum: Int, lignes: Int, onChange: (String) -> Unit) = ChampTexte(
        value = valeur, onValueChange = { onChange(it.take(maximum)) }, label = { Text(translate(cle)) },
        minLines = lignes, modifier = Modifier.fillMaxWidth()
)

/** Documents d'un programme : ceux joints, puis l'ajout d'un PDF. */
@Composable
private fun DialogueDocuments(
        programme: ProgrammeRecherche, ecran: EcranProgrammesAdmin, viewModel: ProgrammesAdminViewModel
) {
    var nature by remember { mutableStateOf(DocumentProgramme.CONSENTEMENT) }
    var titre by remember { mutableStateOf("") }
    val portee = rememberCoroutineScope()
    val libre = !ecran.chargement
    DialogueFormulaire(
            titre = translate("programme.documents.de", programme.title),
            confirmer = translate("programme.document.choisir"),
            actif = libre && titre.isNotBlank(),
            onFermer = { viewModel.ouvrirDocuments(null) },
            onConfirmer = {
                portee.launch {
                    try {
                        openPdfFileBase64()?.let { pdf ->
                            viewModel.ajouterDocument(programme.id, nature, titre, pdf).join()
                            if (viewModel.ecran.value.erreur == null) titre = ""
                        }
                    } catch (e: Exception) {
                        e.rethrowIfCancellation()
                        UserErrors.report(translate("commun.actionImpossible", e.messageLisible()), e)
                    }
                }
            },
            erreur = ecran.erreur,
            annuler = translate("general.close")
    ) {
        AttenteLigne(ecran.chargement)
        if (programme.documents.isEmpty()) TexteDiscret(translate("programme.documents.aucun"))
        programme.documents.forEach { document ->
            Column(Modifier.fillMaxWidth()) {
                Text(nomDocument(document), style = MaterialTheme.typography.body2)
                document.archivedAt?.let {
                    TexteDiscret(translate("programme.document.archive", dateHeureIsoLisible(it)))
                }
                FlowRow(mainAxisSpacing = AppSizes.paddingSmall) {
                    BoutonTexte(translate("commun.ouvrir"), libre) { viewModel.ouvrirDocument(programme.id, document) }
                    if (document.archivedAt == null) {
                        BoutonTexte(translate("commun.retirer"), libre, destructif = true) {
                            viewModel.retirerDocument(programme.id, document)
                        }
                    }
                }
            }
        }
        Divider()
        TitrePartie("programme.document.ajouter")
        ChoixUnique(DocumentProgramme.NATURES, nature, "programme.nature") { nature = it }
        ChampLigne("programme.champ.titre", titre, 200) { titre = it }
        TexteDiscret(translate("programme.document.aide"))
    }
}

/** Inclusions d'un programme, de la plus récente à la plus ancienne. */
@Composable
private fun DialogueSuivi(programme: ProgrammeRecherche, inclusions: List<InclusionSuivie>, onFermer: () -> Unit) =
        AppAlertDialog(
                onDismissRequest = onFermer,
                title = { Text(translate("programme.suivi.de", programme.title)) },
                text = {
                    ColonneDefilante(Modifier) {
                        TexteDiscret(translate("programme.suivi.aide"))
                        inclusions.forEach { LigneSuivi(it) }
                    }
                },
                confirmButton = { BoutonTexte(translate("general.close"), onClick = onFermer) }
        )

@Composable
private fun LigneSuivi(inclusion: InclusionSuivie) = Column {
    Text(
            translate(
                    "programme.suivi.ligne", inclusion.number.toString(), inclusion.workspaceName,
                    nomOuInconnu(inclusion.includedBy), dateHeureIsoLisible(inclusion.includedAt)
            ),
            style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium
    )
    TexteDiscret(
            listOfNotNull(
                    inclusion.consentDate?.let { translate("programme.inclus.consentement", dateLisible(it)) },
                    translate("programme.version", inclusion.programVersion.toString()),
                    inclusion.withdrawnAt?.let {
                        translate(
                                if (inclusion.withdrawnReason == "opted_out") "programme.suivi.oppose"
                                else "programme.suivi.retire",
                                dateHeureIsoLisible(it)
                        )
                    }
            ).joinToString(" · ")
    )
}
