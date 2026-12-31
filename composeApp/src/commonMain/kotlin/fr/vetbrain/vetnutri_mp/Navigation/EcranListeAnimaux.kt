package fr.vetbrain.vetnutri_mp.Navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.School
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.ActionMenu
import fr.vetbrain.vetnutri_mp.Components.BoutonCompte
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation
import fr.vetbrain.vetnutri_mp.Components.MenuActions
import fr.vetbrain.vetnutri_mp.Components.TopBar
import fr.vetbrain.vetnutri_mp.Data.ExamSession
import fr.vetbrain.vetnutri_mp.LocalActionsCompteEnLigne
import fr.vetbrain.vetnutri_mp.LocalModeEnLigne
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppIcons
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.View.AnimalListView
import fr.vetbrain.vetnutri_mp.View.SettingsComponents.OngletParametres
import fr.vetbrain.vetnutri_mp.View.TypesOrganisation
import fr.vetbrain.vetnutri_mp.ViewModel.CasViewModel

/** Écran d'accueil : la liste des animaux et, hors examen, les outils qui portent sur tous. */
@Composable
internal fun EcranListeAnimaux(nav: AppNavController, models: AppNavModels, examSession: ExamSession?) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val etroit = maxWidth < AppSizes.breakpointCompact
        val cadre = if (examSession == null) Modifier else Modifier.border(1.dp, Color.Red).padding(2.dp)
        Column(Modifier.fillMaxSize().then(cadre)) {
            TopBar(
                title = examSession?.let {
                    translate("animalList.titreExamen", it.studentNumber, it.studentId)
                } ?: translate("animalList.titre"),
                // Écran étroit : Paramètres passe dans le menu « ⋮ »
                onSettingsClick = nav::ouvrirParametres.takeIf { !etroit || examSession != null },
                actions = { if (examSession == null) OutilsDeListe(nav, models.casViewModel, etroit) }
            )
            AnimalListView(
                viewModel = models.animalListViewModel,
                onAddAnimal = {
                    models.createAnimalViewModel.resetAnimal()
                    nav.navigate(Screen.Create)
                },
                onSelectAnimal = { nav.ouvrirFiche(it, models.animalDetailViewModel) },
                onShowFoodList = { nav.navigate(Screen.FoodList) },
                onShowCalculationTabs = { nav.navigate(Screen.CalculationTabs) },
                examSession = examSession,
                // Lien jsonbin ou QR code : indisponibles dans la version web
                importRapide = !LocalModeEnLigne.current,
                modifier = Modifier.fillMaxWidth().weight(1f)
            )
        }
    }
}

/** Outils de la barre ; sur un écran [etroit], ceux qui ne dépendent pas du compte passent dans un menu « ⋮ ». */
@Composable
private fun OutilsDeListe(nav: AppNavController, casViewModel: CasViewModel, etroit: Boolean) {
    val synchronisation = LocalSynchronisation.current
    val etat = synchronisation?.etat?.collectAsState()?.value
    // Examens et cas : seulement avec un compte connecté (version web, ou application associée à un compte)
    if (etat?.sessionOuverte == true) {
        // Organisation pour une clinique, examens pour l'enseignement
        val clinique = TypesOrganisation.aUneClinique(etat.espacesDisponibles)
        OutilDeListe(
            if (clinique) Icons.Default.Business else Icons.Default.School,
            translate(if (clinique) "organisation.section.titre" else "examens.titre")
        ) { nav.navigate(Screen.ExamensEnLigne) }
        OutilCas(casViewModel) { nav.navigate(Screen.CasEnvoyes) }
    }
    // Connexion et déconnexion ; les réglages complets sont dans Paramètres, à l'onglet du compte
    BoutonCompte(
        synchronisation = synchronisation,
        enLigne = LocalActionsCompteEnLigne.current,
        onOuvrirParametres = {
            nav.ongletParametres = OngletParametres.SYNCHRONISATION
            nav.ouvrirParametres()
        }
    )
    val outils = listOf(
        ActionMenu(translate("multiration.titre"), AppIcons.GridOn, { nav.navigate(Screen.MultiRation) }),
        ActionMenu(translate("fabrication.titre"), AppIcons.Fabrication, { nav.navigate(Screen.Fabrication) }),
        ActionMenu(translate("animalList.crossAnalysis"), AppIcons.Analytics, { nav.navigate(Screen.CrossAnalysis) })
    )
    if (etroit) MenuActions(
        outils + ActionMenu(translate("topBar.settings"), AppIcons.Settings, nav::ouvrirParametres),
        modifier = Modifier.size(AppSizes.iconSizeLarge),
        description = translate("animalList.autresOutils")
    ) else outils.forEach { OutilDeListe(it.icone, it.libelle, onClick = it.action) }
}

@Composable
private fun OutilDeListe(icone: ImageVector, libelle: String, infobulle: String = libelle, onClick: () -> Unit) =
    IconButtonWithTooltip(
        imageVector = icone,
        contentDescription = libelle,
        tooltip = infobulle,
        onClick = onClick,
        tint = VetNutriColors.Primary
    )

/** Cas envoyés et reçus, avec le nombre de ceux qui ont du nouveau, relu à chaque retour à la liste. */
@Composable
private fun OutilCas(casViewModel: CasViewModel, onClick: () -> Unit) {
    val ecran by casViewModel.ecran.collectAsState()
    val nouveautes = ecran.nouveautes
    LaunchedEffect(Unit) { casViewModel.chargerEnSilence() }
    Box {
        val titre = translate("cas.titre")
        OutilDeListe(
            Icons.Default.RateReview, titre,
            infobulle = if (nouveautes > 0) translate("cas.pastille", nouveautes.toString()) else titre,
            onClick = onClick
        )
        if (nouveautes > 0) Text(
            nouveautes.toString(),
            color = Color.White,
            style = MaterialTheme.typography.caption,
            modifier = Modifier.align(Alignment.TopEnd)
                .background(VetNutriColors.Error, CircleShape)
                .padding(horizontal = 5.dp)
        )
    }
}
