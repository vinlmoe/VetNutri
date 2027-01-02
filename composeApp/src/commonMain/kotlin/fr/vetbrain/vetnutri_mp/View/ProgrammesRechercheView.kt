package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AppDatePicker
import fr.vetbrain.vetnutri_mp.Components.AttenteLigne
import fr.vetbrain.vetnutri_mp.Components.BoutonContour
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.BoutonTexte
import fr.vetbrain.vetnutri_mp.Components.CarteTitree
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Components.DialogueFormulaire
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Components.MessagesEcran
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.TexteErreur
import fr.vetbrain.vetnutri_mp.Components.TitrePartie
import fr.vetbrain.vetnutri_mp.Export.exporterPdf
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Recherche.DocumentProgramme
import fr.vetbrain.vetnutri_mp.Recherche.FichierProgramme
import fr.vetbrain.vetnutri_mp.Recherche.InclusionAnimal
import fr.vetbrain.vetnutri_mp.Recherche.ProgrammeRecherche
import fr.vetbrain.vetnutri_mp.Sync.SynchronisationService
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.UserErrors
import fr.vetbrain.vetnutri_mp.Utils.aujourdhui
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.ProgrammesAnimalViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import kotlin.io.encoding.Base64
import kotlinx.datetime.LocalDate

/**
 * Programmes de recherche ouverts à l'animal, sur sa fiche ; rien si aucun ne le concerne. [exclu] :
 * opposition du client, qui retire l'animal des programmes (relus quand elle change).
 */
@Composable
internal fun ProgrammesDeLAnimal(synchronisation: SynchronisationService, animalId: String, exclu: Boolean) {
    val etatSync by synchronisation.etat.collectAsState()
    val viewModel = rememberViewModel(synchronisation, animalId, etatSync.espace?.id, etatSync.sessionOuverte) {
        ProgrammesAnimalViewModel({ synchronisation.programmes() }, animalId)
    }
    LaunchedEffect(viewModel, exclu) { viewModel.charger() }
    CarteProgrammesAnimal(viewModel)
}

@Composable
internal fun CarteProgrammesAnimal(viewModel: ProgrammesAnimalViewModel) {
    val ecran by viewModel.ecran.collectAsState()
    val etat = ecran.etat ?: return
    if (etat.programs.isEmpty()) return
    var aRetirer by remember { mutableStateOf<ProgrammeRecherche?>(null) }
    val libre = etat.canChange && !ecran.chargement

    EnregistrerFichier(ecran.fichier, viewModel::fichierRemis)

    Box(Modifier.padding(vertical = 8.dp)) {
        CarteTitree(translate("programme.titre"), translate("programme.aide")) {
            AttenteLigne(ecran.chargement)
            if (ecran.aInclure == null && ecran.consulte == null) MessagesEcran(ecran.message, ecran.erreur)
            etat.blocked?.let { TexteDiscret(libelle("programme.blocage", it)) }
            etat.programs.forEachIndexed { i, programme ->
                if (i > 0) Divider()
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(programme.title, style = MaterialTheme.typography.body1, fontWeight = FontWeight.Bold)
                    programme.inclusion?.let { EtatInclusion(it) }
                    if (!programme.ouvert) TexteDiscret(translate("programme.clos"))
                    FlowRow(mainAxisSpacing = AppSizes.paddingSmall) {
                        BoutonContour(translate("programme.voir")) { viewModel.consulter(programme) }
                        if (programme.inclusion != null) {
                            BoutonContour(translate("programme.retirer"), libre, destructif = true) { aRetirer = programme }
                        } else {
                            BoutonPrincipal(translate("programme.inclure"), enabled = libre && etat.blocked == null) {
                                viewModel.preparerInclusion(programme)
                            }
                        }
                    }
                }
            }
        }
    }

    ecran.consulte?.let { programme ->
        val peutInclure = libre && etat.blocked == null && programme.inclusion == null && programme.ouvert
        DialogueFormulaire(
                titre = programme.title,
                confirmer = translate("programme.inclure"),
                actif = peutInclure,
                onFermer = { viewModel.consulter(null) },
                onConfirmer = { viewModel.preparerInclusion(programme) },
                erreur = ecran.erreur,
                annuler = translate("general.close")
        ) {
            DescriptionProgramme(programme)
            CriteresLus("programme.inclusion", programme.inclusionCriteria)
            CriteresLus("programme.exclusion", programme.exclusionCriteria)
            DocumentsProgramme(programme.documents, !ecran.chargement) { viewModel.ouvrirDocument(programme, it) }
        }
    }
    ecran.aInclure?.let { programme ->
        DialogueInclusion(
                programme, !ecran.chargement, ecran.erreur,
                onDocument = { viewModel.ouvrirDocument(programme, it) },
                onFermer = { viewModel.preparerInclusion(null) },
                onInclure = { viewModel.inclure(it) }
        )
    }
    aRetirer?.let { programme ->
        ConfirmDialog(
                title = translate("programme.retirer"),
                message = translate("programme.retirer.message", programme.title),
                onConfirm = {
                    viewModel.retirer(programme)
                    aRetirer = null
                },
                onDismiss = { aRetirer = null },
                confirmText = translate("programme.retirer"),
                isDestructive = true
        )
    }
}

/** Numéro de l'animal dans le programme, dates d'inclusion et de consentement. */
@Composable
private fun EtatInclusion(inclusion: InclusionAnimal) {
    val consentement = inclusion.consentDate?.let { translate("programme.inclus.consentement", dateLisible(it)) }
    Text(
            listOfNotNull(
                    translate(
                            "programme.inclus", inclusion.number.toString(), dateHeureIsoLisible(inclusion.includedAt)
                    ),
                    consentement
            ).joinToString(" · "),
            color = VetNutriColors.Primary, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium
    )
}

/** « 2027-01-02 » → « 02/01/2027 ». */
internal fun dateLisible(iso: String): String = LocalDate.parse(iso).enTexte()

@Composable
private fun DescriptionProgramme(programme: ProgrammeRecherche) {
    Text(programme.description, style = MaterialTheme.typography.body2)
    TexteDiscret(translate("programme.especes", especesLisibles(programme.species)))
    TexteDiscret(translate("programme.contact", programme.contact))
}

@Composable
private fun CriteresLus(cle: String, criteres: List<String>) {
    if (criteres.isEmpty()) return
    TitrePartie(cle)
    criteres.forEach { Text("• $it", style = MaterialTheme.typography.body2) }
}

/** Documents à télécharger ; la nature précède le titre. */
@Composable
internal fun DocumentsProgramme(
        documents: List<DocumentProgramme>, actif: Boolean, onOuvrir: (DocumentProgramme) -> Unit
) {
    if (documents.isEmpty()) return
    TitrePartie("programme.documents")
    documents.forEach { document ->
        BoutonTexte(nomDocument(document), actif) { onOuvrir(document) }
    }
}

internal fun nomDocument(document: DocumentProgramme): String =
        "${libelle("programme.nature", document.kind)} : ${document.title} (PDF)"

/**
 * Vérification des critères, un par un, puis date de signature du consentement : l'inclusion n'est
 * possible que tout coché. Rien n'est coché d'avance.
 */
@Composable
private fun DialogueInclusion(
        programme: ProgrammeRecherche,
        libre: Boolean,
        erreur: String?,
        onDocument: (DocumentProgramme) -> Unit,
        onFermer: () -> Unit,
        onInclure: (LocalDate?) -> Unit
) {
    var verifies by remember(programme) { mutableStateOf(emptySet<String>()) }
    var signe by remember(programme) { mutableStateOf(false) }
    var date by remember(programme) { mutableStateOf<LocalDate?>(null) }
    val criteres = programme.inclusionCriteria.indices.map { "i$it" } + programme.exclusionCriteria.indices.map { "e$it" }
    val futur = date?.let { it > aujourdhui() } == true
    val consentement = !programme.consentRequired || signe && date != null && !futur

    @Composable
    fun Criteres(titre: String, prefixe: String, textes: List<String>) {
        if (textes.isEmpty()) return
        TitrePartie(titre)
        textes.forEachIndexed { i, texte ->
            val cle = "$prefixe$i"
            LigneACocher(
                    // Cocher un critère de non-inclusion atteste son absence : le dire sur la ligne même
                    if (prefixe == "e") translate("programme.exclusion.absent", texte) else texte, cle in verifies, { verifies = if (it) verifies + cle else verifies - cle },
                    Modifier.fillMaxWidth()
            )
        }
    }

    DialogueFormulaire(
            titre = translate("programme.inclure.titre", programme.title),
            confirmer = translate("programme.inclure"),
            actif = libre && verifies.containsAll(criteres) && consentement,
            onFermer = onFermer,
            onConfirmer = { onInclure(date.takeIf { programme.consentRequired }) },
            erreur = erreur
    ) {
        TexteDiscret(translate("programme.inclure.aide"))
        Criteres("programme.inclusion.verifier", "i", programme.inclusionCriteria)
        Criteres("programme.exclusion.verifier", "e", programme.exclusionCriteria)
        DocumentsProgramme(programme.documents, libre, onDocument)
        if (programme.consentRequired) {
            TitrePartie("programme.consentement")
            LigneACocher(translate("programme.consentement.signe"), signe, { signe = it }, Modifier.fillMaxWidth())
            AppDatePicker(
                    selectedDate = date, onDateSelected = { date = it },
                    label = translate("programme.consentement.date"), isError = futur,
                    errorMessage = translate("programme.consentement.futur")
            )
        }
        TexteDiscret(translate("programme.inclure.donnees"))
    }
}

/** Propose une fois l'enregistrement du document lu, puis l'oublie. */
@Composable
internal fun EnregistrerFichier(fichier: FichierProgramme?, onRemis: () -> Unit) {
    if (fichier == null) return
    LaunchedEffect(fichier) {
        try {
            exporterPdf(Base64.decode(fichier.data), fichier.fileName)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            UserErrors.report(translate("commun.enregistrementImpossible", e.messageLisible()), e)
        }
        onRemis()
    }
}
