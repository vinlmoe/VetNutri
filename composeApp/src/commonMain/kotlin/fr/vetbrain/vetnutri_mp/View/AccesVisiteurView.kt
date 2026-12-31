package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.AccesPublics.AccesVisite
import fr.vetbrain.vetnutri_mp.AccesPublics.FicheDAcces
import fr.vetbrain.vetnutri_mp.AccesPublics.LecteurAccesPublic
import fr.vetbrain.vetnutri_mp.AccesPublics.codeSaisi
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.EcouterRetourSysteme
import fr.vetbrain.vetnutri_mp.Components.LocalPileRetour
import fr.vetbrain.vetnutri_mp.Components.PileRetour
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Components.UserErrorDialog
import fr.vetbrain.vetnutri_mp.LocalModeEnLigne
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Theme.VetNutriTheme
import fr.vetbrain.vetnutri_mp.Utils.dateHeureIsoLisible
import fr.vetbrain.vetnutri_mp.ViewModel.AccesVisiteurViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailSection
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.FicheDuVisiteur
import fr.vetbrain.vetnutri_mp.ViewModel.PrevisionPoidsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.SettingsViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.rememberViewModel

/**
 * Racine de la page d'un visiteur sans compte (travaux pratiques, travaux dirigés, livre), montée À LA PLACE
 * de l'application ([AppWeb]) : pas de connexion, pas d'espace, pas de navigation vers un autre écran.
 * Elle ne reçoit que le [lecteur] des accès publics. La quitter ([onQuitter]) recharge la page.
 */
@Composable
fun AppVisiteur(lecteur: LecteurAccesPublic, codeInitial: String?, onCode: (String) -> Unit, onQuitter: () -> Unit) {
    val pile = remember { PileRetour() }
    EcouterRetourSysteme(pile.taille) { pile.revenir() }
    CompositionLocalProvider(LocalPileRetour provides pile, LocalModeEnLigne provides true) {
        VetNutriTheme {
            val viewModel = rememberViewModel(lecteur) { AccesVisiteurViewModel(lecteur, onCode) }
            val ecran by viewModel.ecran.collectAsState()
            LaunchedEffect(viewModel) { if (!codeInitial.isNullOrBlank()) viewModel.ouvrir(codeInitial) }
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
                val acces = ecran.acces
                val fiche = ecran.fiche
                when {
                    acces == null ->
                        SaisieDuCode(codeInitial, ecran.chargement, ecran.erreur, { viewModel.ouvrir(it) }, onQuitter)
                    fiche != null -> key(fiche) { FicheVisiteur(acces, fiche, viewModel::fermerFiche) }
                    else ->
                        ListeVisiteur(acces, ecran.ouverture, ecran.erreur, { viewModel.ouvrirFiche(it) }, onQuitter)
                }
            }
            UserErrorDialog()
        }
    }
}

/** Colonne centrée et en-tête communs aux pages du visiteur. */
@Composable
private fun PageVisiteur(titre: String, contenu: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AppSizes.paddingMedium),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            Modifier.widthIn(max = 720.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            Column {
                Text("VetNutri", style = MaterialTheme.typography.h5, color = VetNutriColors.Primary)
                Text(titre, style = MaterialTheme.typography.subtitle1)
            }
            contenu()
        }
    }
}

/** Page d'accueil du visiteur : saisie du code donné par l'enseignant. */
@Composable
private fun SaisieDuCode(
    codeInitial: String?,
    chargement: Boolean,
    erreur: String?,
    onOuvrir: (String) -> Unit,
    onQuitter: () -> Unit
) {
    var code by remember { mutableStateOf(codeInitial?.let { codeSaisi(it)?.lisible ?: it }.orEmpty()) }
    PageVisiteur(translate("tp.visite.titre")) {
        Text(translate("tp.visite.intro"), style = MaterialTheme.typography.body2)
        // Jamais désactivé : le champ garderait un code refusé sans le curseur pour le corriger
        ChampTexte(
            value = code, onValueChange = { code = it.take(200) }, singleLine = true,
            label = { Text(translate("tp.visite.code")) }, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { if (!chargement) onOuvrir(code) })
        )
        erreur?.let { Text(it, color = VetNutriColors.Error) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            BoutonPrincipal(
                translate("commun.ouvrir"), enabled = code.isNotBlank() && !chargement, onClick = { onOuvrir(code) }
            )
            TextButton(onClick = onQuitter) { Text(translate("tp.visite.connexion")) }
            if (chargement) CircularProgressIndicator(Modifier.size(24.dp), color = VetNutriColors.Primary)
        }
    }
}

/** Consigne et fiches d'un accès ouvert ; [ouverture] : fiche en cours de chargement. */
@Composable
private fun ListeVisiteur(
    acces: AccesVisite,
    ouverture: String?,
    erreur: String?,
    onOuvrir: (FicheDAcces) -> Unit,
    onQuitter: () -> Unit
) {
    PageVisiteur(translate(if (acces.book) "tp.visite.livre.titre" else "tp.visite.titre")) {
        Text(acces.title, style = MaterialTheme.typography.h5)
        acces.instructions?.let { SelectionContainer { Text(it, style = MaterialTheme.typography.body1) } }
        if (ouverture != null) LinearProgressIndicator(Modifier.fillMaxWidth(), color = VetNutriColors.Primary)
        erreur?.let { Text(it, color = VetNutriColors.Error) }
        if (acces.files.isEmpty()) Text(
            translate(if (acces.book) "tp.visite.livre.vide" else "tp.visite.vide"), color = Color.Gray
        )
        acces.files.forEach { fiche ->
            Card(
                Modifier.fillMaxWidth().clickable(enabled = ouverture == null) { onOuvrir(fiche) }, elevation = 1.dp
            ) {
                Row(
                    Modifier.padding(AppSizes.paddingMedium).heightIn(min = 32.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        // Numéro imprimé dans le livre, à côté du QR code
                        if (acces.book) "${fiche.number}. ${fiche.title}" else fiche.title,
                        style = MaterialTheme.typography.subtitle1, fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null,
                        tint = VetNutriColors.Primary
                    )
                }
            }
        }
        val echeance = acces.expiresAt?.let { translate("tp.visite.jusquau", dateHeureIsoLisible(it)) }
        TexteDiscret(listOfNotNull(translate("tp.visite.lectureSeule"), echeance).joinToString(" "))
        TextButton(onClick = onQuitter) { Text(translate("tp.visite.quitter")) }
    }
}

/**
 * Fiche ouverte : la fiche animal de l'application, en lecture seule, sur les données en mémoire de
 * cette fiche. Ni session ([fr.vetbrain.vetnutri_mp.Components.LocalSynchronisation] reste null), ni
 * outil de documents, ni export.
 */
@Composable
private fun FicheVisiteur(acces: AccesVisite, fiche: FicheDuVisiteur, onRetour: () -> Unit) {
    val d = fiche.donnees
    val detail = rememberViewModel(d) {
        AnimalDetailViewModel(
            d.consultations, d.animaux, d.referentiels, d.preferences, d.aliments, d.equations, d.recettes, d.conseils
        )
    }
    val reglages = rememberViewModel(d) {
        SettingsViewModel(
            animalRepository = d.animaux,
            foodRepository = d.aliments,
            recipeRepository = d.recettes,
            referenceEvRepository = d.referentiels,
            equationRepository = d.equations,
            biblioRefRepository = d.bibliographie,
            consultationRepository = d.consultations,
            conseilRepository = d.conseils,
            preferencesRepository = d.preferences
        )
    }
    val prevision = rememberViewModel(d) {
        PrevisionPoidsViewModel(
            lireReference = { d.referentiels.getReferenceEvById(it) },
            equations = d.equations,
            depot = d.previsionPoids
        )
    }
    var prete by remember(d) { mutableStateOf(false) }
    LaunchedEffect(d) {
        // Le QR code d'un livre mène au corrigé : la consultation, pas l'identité de l'animal
        if (acces.book && d.consultations.getConsultationsForAnimal(d.animalId).isNotEmpty())
            detail.navigateTo(AnimalDetailSection.CONSULTATIONS)
        detail.openAnimalReadOnly(d.animalId, null) { prete = true }
    }

    Column(Modifier.fillMaxSize()) {
        BandeauVisiteur(fiche, acces.instructions, acces.book)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (prete) AnimalDetailView(
                viewModel = detail,
                settingsViewModel = reglages,
                onNavigateBack = onRetour,
                modifier = Modifier.fillMaxSize(),
                previsionPoidsViewModel = prevision,
                visiteur = true,
                consultationOuverte = acces.book
            ) else CircularProgressIndicator(Modifier.align(Alignment.Center), color = VetNutriColors.Primary)
        }
    }
}

/** Rappel de la lecture seule et titre de la fiche ; dessous, la [consigne] ou la présentation du [livre]. */
@Composable
private fun BandeauVisiteur(fiche: FicheDuVisiteur, consigne: String?, livre: Boolean) {
    var ouverte by remember(fiche.donnees) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .background(VetNutriColors.Primary.copy(alpha = 0.10f))
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .heightIn(min = 40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            Icons.Default.Lock, contentDescription = null, tint = VetNutriColors.Primary,
            modifier = Modifier.size(18.dp)
        )
        Text(
            translate("tp.visite.bandeau", fiche.titre), style = MaterialTheme.typography.body2,
            color = VetNutriColors.Primary, modifier = Modifier.weight(1f)
        )
        if (consigne != null) TextButton(onClick = { ouverte = !ouverte }) {
            Text(
                translate(
                    when {
                        livre -> if (ouverte) "tp.livre.presentation.masquer" else "tp.livre.presentation"
                        else -> if (ouverte) "tp.visite.consigne.masquer" else "tp.consigne"
                    }
                )
            )
        }
    }
    if (ouverte && consigne != null) SelectionContainer {
        Text(
            consigne,
            Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()).padding(16.dp),
            style = MaterialTheme.typography.body2
        )
    }
}
