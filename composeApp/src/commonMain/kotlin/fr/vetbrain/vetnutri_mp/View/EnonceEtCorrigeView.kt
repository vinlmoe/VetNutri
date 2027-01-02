package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.CircularProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.AccesPublics.ServiceAccesPublics
import fr.vetbrain.vetnutri_mp.Components.BoutonDeChoix
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Data.identifiantDansLeCas
import fr.vetbrain.vetnutri_mp.EnLigne.DonneesVisiteur
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailSection
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.ModelesDeFiche
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel
import kotlinx.coroutines.launch

/**
 * Ce qui est affiché d'une fiche : gardé en passant de l'énoncé, ou de sa copie, au corrigé. [consultation] :
 * identifiant dans la fiche publique, le même des deux côtés.
 */
data class RepereDeFiche(val section: AnimalDetailSection, val consultation: String? = null)

/**
 * Fiche de données en mémoire, en lecture seule, ouverte sur [depart]. Ni session, ni outil de documents, ni export.
 * [onRepere] : ce qui est affiché, à chaque changement.
 */
@Composable
internal fun FicheEnMemoire(
    donnees: DonneesVisiteur,
    depart: RepereDeFiche,
    onRepere: (RepereDeFiche) -> Unit,
    onRetour: () -> Unit
) {
    val modeles = remember(donnees) { ModelesDeFiche(donnees) }
    val detail = rememberViewModel(donnees) { modeles.detail }
    val reglages = rememberViewModel(donnees) { modeles.reglages }
    val prevision = rememberViewModel(donnees) { modeles.prevision }
    var prete by remember(donnees) { mutableStateOf(false) }
    LaunchedEffect(donnees) {
        detail.navigateTo(depart.section)
        detail.openAnimalReadOnly(donnees.animalId, depart.consultation) { prete = true }
    }
    if (!prete) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = VetNutriColors.Primary)
        }
        return
    }
    val section by detail.currentSection.collectAsState()
    val consultation by detail.selectedConsultation.collectAsState()
    LaunchedEffect(section, consultation?.uuid) {
        onRepere(RepereDeFiche(section, consultation?.uuid ?: depart.consultation))
    }
    AnimalDetailView(
        viewModel = detail,
        settingsViewModel = reglages,
        onNavigateBack = onRetour,
        modifier = Modifier.fillMaxSize(),
        previsionPoidsViewModel = prevision,
        visiteur = true,
        consultationOuverte = depart.section == AnimalDetailSection.CONSULTATIONS
    )
}

/** Passage d'une fiche à son corrigé, d'un seul clic. */
@Composable
internal fun BasculeCorrige(libelleFiche: String, corrige: Boolean, onCorrige: (Boolean) -> Unit) {
    BoutonDeChoix(libelleFiche, !corrige) { onCorrige(false) }
    BoutonDeChoix(translate("td.corrige"), corrige) { onCorrige(true) }
}

/**
 * Copie personnelle d'une fiche de TD ([ficheId]) : [fiche], modifiable, et un bandeau pour passer au corrigé de
 * l'enseignant, en lecture seule, une fois qu'il le montre. La copie n'est jamais changée par le corrigé. Sans
 * corrigé, ou accès terminé : pas de bandeau.
 */
@Composable
internal fun CopieDeTdView(
    ficheId: String,
    viewModel: AnimalDetailViewModel,
    fournisseur: suspend () -> ServiceAccesPublics?,
    fiche: @Composable (consultationOuverte: Boolean) -> Unit
) {
    var donnees by remember(ficheId) { mutableStateOf<DonneesVisiteur?>(null) }
    var existe by remember(ficheId) { mutableStateOf(false) }
    var montre by remember(ficheId) { mutableStateOf(false) }
    var demande by remember(ficheId) { mutableStateOf(false) }
    var message by remember(ficheId) { mutableStateOf<String?>(null) }
    var repere by remember(ficheId) { mutableStateOf<RepereDeFiche?>(null) }
    val portee = rememberCoroutineScope()

    suspend fun lire() {
        val corrige = fournisseur()?.corrige(ficheId) ?: return
        existe = corrige.available
        donnees = corrige.content?.let { DonneesVisiteur.ouvrir(it) }
    }
    LaunchedEffect(ficheId) {
        try {
            lire()
        } catch (e: Exception) {
            // Accès terminé, hors connexion : la copie s'ouvre comme une autre fiche
            e.rethrowIfCancellation()
        }
    }

    fun versLeCorrige() {
        val section = viewModel.currentSection.value
        val consultation = viewModel.selectedConsultation.value?.uuid
        repere = RepereDeFiche(section, consultation?.let { identifiantDansLeCas(it) })
        montre = true
    }

    fun versMaCopie() {
        montre = false
        val vu = repere ?: return
        viewModel.navigateTo(vu.section)
        val affichee = viewModel.selectedConsultation.value?.uuid
        viewModel.animal.value?.consultations
            ?.firstOrNull { identifiantDansLeCas(it.uuid) == vu.consultation && it.uuid != affichee }
            ?.let { viewModel.selectConsultation(it) }
    }

    Column(Modifier.fillMaxSize()) {
        if (existe) FlowRow(
            Modifier.fillMaxWidth().background(VetNutriColors.Primary.copy(alpha = 0.10f))
                .padding(horizontal = 16.dp, vertical = 4.dp),
            mainAxisSpacing = 8.dp,
            crossAxisSpacing = 4.dp
        ) {
            BasculeCorrige(translate("td.maCopie"), montre) { corrige ->
                message = null
                when {
                    !corrige -> versMaCopie()
                    donnees != null -> versLeCorrige()
                    !demande -> portee.launch {
                        demande = true
                        try {
                            lire()
                            if (donnees != null) versLeCorrige() else message = translate("td.corriges.attente")
                        } catch (e: Exception) {
                            e.rethrowIfCancellation()
                            message = e.messageLisible()
                        } finally {
                            demande = false
                        }
                    }
                }
            }
            (message ?: translate("td.corrige.lectureSeule").takeIf { montre })?.let {
                Text(
                    it, Modifier.padding(vertical = 14.dp), style = MaterialTheme.typography.body2,
                    color = VetNutriColors.Primary
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val corrige = donnees
            val depart = repere
            if (montre && corrige != null && depart != null)
                FicheEnMemoire(corrige, depart, onRepere = { repere = it }, onRetour = ::versMaCopie)
            else fiche(depart?.section == AnimalDetailSection.CONSULTATIONS)
        }
    }
}
