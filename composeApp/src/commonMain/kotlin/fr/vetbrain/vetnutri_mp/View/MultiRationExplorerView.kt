package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Tab
import androidx.compose.material.TabRow
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.Interrupteur
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Data.ParametresExploration
import fr.vetbrain.vetnutri_mp.Data.grilleExploration
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.MultiRationViewModel

/**
 * Exploration multiration : toutes les rations d'une grille référentiel × poids × K, carte des zones équilibrables,
 * classement des combinaisons d'aliments et ouverture d'une ration (ou d'une case) dans une vue ration autonome.
 *
 * Grand écran : configuration à gauche (repliable), résultats à droite. Sous [AppSizes.breakpointCompact] : deux
 * onglets, Configuration puis Résultats.
 */
@Composable
fun MultiRationExplorerView(
    viewModel: MultiRationViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(Unit) { viewModel.chargerReferences() }
    val rationsOuvertes by viewModel.rationsOuvertes.collectAsState()
    if (rationsOuvertes.isNotEmpty()) {
        RationsExplorationView(viewModel, rationsOuvertes, modifier)
        return
    }
    val courante by viewModel.explorationCourante.collectAsState()
    val resultat by viewModel.resultat.collectAsState()

    Column(modifier.fillMaxSize()) {
        TopBarSimple(
            title = translate("multiration.titre") + courante?.let { " — ${it.nom}" }.orEmpty(),
            onNavigateBack = onNavigateBack
        )
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth < AppSizes.breakpointCompact) {
                var onglet by remember { mutableStateOf(0) }
                // Un nouveau résultat s'affiche aussitôt
                LaunchedEffect(resultat) { if (resultat != null) onglet = 1 }
                Column(Modifier.fillMaxSize()) {
                    TabRow(selectedTabIndex = onglet, backgroundColor = MaterialTheme.colors.surface) {
                        listOf("configuration", "resultats").forEachIndexed { i, cle ->
                            Tab(
                                selected = onglet == i,
                                onClick = { onglet = i },
                                text = { Text(translate("multiration.panneau.$cle"), fontSize = 13.sp) }
                            )
                        }
                    }
                    if (onglet == 0) PanneauConfiguration(viewModel, Modifier.fillMaxSize(), onMasquer = null)
                    else PanneauResultats(viewModel, Modifier.fillMaxSize().padding(horizontal = 8.dp))
                }
            } else {
                var configurationVisible by remember { mutableStateOf(true) }
                val largeurConfiguration = if (maxWidth < 1100.dp) 360.dp else 410.dp
                Row(Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                    if (configurationVisible) PanneauConfiguration(
                        viewModel, Modifier.width(largeurConfiguration).fillMaxHeight(),
                        onMasquer = { configurationVisible = false }
                    ) else ConfigurationRepliee(viewModel) { configurationVisible = true }
                    Spacer(Modifier.width(12.dp))
                    PanneauResultats(viewModel, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

/** Ce qui empêche de lancer le calcul, relu seulement quand la configuration ou les référentiels changent. */
@Composable
internal fun problemesDuCalcul(viewModel: MultiRationViewModel, p: ParametresExploration): List<String> {
    val references by viewModel.references.collectAsState()
    return remember(p, references) { viewModel.problemes(p) }
}

/** Barre étroite affichée quand la configuration est repliée : la rouvrir ou relancer le calcul. */
@Composable
private fun ConfigurationRepliee(viewModel: MultiRationViewModel, onAfficher: () -> Unit) {
    val p by viewModel.parametres.collectAsState()
    val progression by viewModel.progression.collectAsState()
    val pret = problemesDuCalcul(viewModel, p).isEmpty()
    Card(Modifier.width(52.dp).fillMaxHeight(), elevation = 1.dp, border = BorderStroke(1.dp, VetNutriColors.Filet)) {
        Column(Modifier.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            IconButton(onClick = onAfficher) {
                Icon(Icons.Default.Tune, translate("multiration.afficherConfiguration"), tint = VetNutriColors.Primary)
            }
            IconButton(onClick = viewModel::lancerCalcul, enabled = progression == null && pret) {
                Icon(Icons.Default.PlayArrow, contentDescription = translate("multiration.calculerTout"))
            }
            if (progression != null) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
}

/** Lancement du calcul, puis les réglages de l'exploration en quatre onglets. */
@Composable
private fun PanneauConfiguration(viewModel: MultiRationViewModel, modifier: Modifier, onMasquer: (() -> Unit)?) {
    val p by viewModel.parametres.collectAsState()
    val references by viewModel.references.collectAsState()
    var onglet by remember { mutableStateOf(0) }
    val incomplets = remember(p, references) {
        setOfNotNull(
            0.takeIf { viewModel.animauxIncomplets(p) }, 1.takeIf { viewModel.listesVides(p).isNotEmpty() }
        )
    }
    Card(modifier, elevation = 1.dp, border = BorderStroke(1.dp, VetNutriColors.Filet)) {
        Column(Modifier.fillMaxSize()) {
            BlocCalcul(viewModel, p, onMasquer)
            OngletsMultiration(
                titres = listOf("animaux", "ingredients", "options", "enregistrees")
                    .map { translate("multiration.onglet.$it") },
                choisi = onglet,
                onChoisir = { onglet = it },
                fond = MaterialTheme.colors.surface,
                largeurMinimale = 118.dp,
                incomplets = incomplets
            )
            Divider()
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (onglet) {
                    0 -> EditeurAnimaux(p, references, viewModel::choisirEspece, viewModel::modifierParametres)
                    1 -> OngletIngredients(viewModel, p)
                    2 -> OngletOptions(viewModel, p)
                    else -> OngletEnregistrees(viewModel)
                }
            }
        }
    }
}

/** En-tête toujours visible : taille du calcul, ce qui le bloque, bouton de calcul. */
@Composable
private fun BlocCalcul(viewModel: MultiRationViewModel, p: ParametresExploration, onMasquer: (() -> Unit)?) {
    val progression by viewModel.progression.collectAsState()
    val problemes = problemesDuCalcul(viewModel, p)
    Column(Modifier.fillMaxWidth().background(VetNutriColors.Primary.copy(alpha = 0.06f)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        formaterEntier(viewModel.nombreScenarios(p)),
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        color = VetNutriColors.PrimaryVariant
                    )
                    Text(
                        translate("multiration.scenarios"), Modifier.padding(start = 6.dp, bottom = 4.dp),
                        fontSize = 14.sp
                    )
                }
                DecompositionDuNombre(p, viewModel.nombreCombinaisons(p))
            }
            if (onMasquer != null) IconButton(onClick = onMasquer, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.ChevronLeft, contentDescription = translate("multiration.masquerConfiguration"))
            }
        }
        Spacer(Modifier.height(8.dp))
        if (problemes.isEmpty()) LigneEtat(
            Icons.Default.CheckCircle, translate("multiration.pret"), VetNutriColors.Conforme
        )
        problemes.forEach { LigneEtat(Icons.Default.Warning, it, MaterialTheme.colors.error) }
        Spacer(Modifier.height(8.dp))
        val enCours = progression
        if (enCours != null) BarreProgressionCalcul(enCours, viewModel::annulerCalcul)
        else BoutonPrincipal(
            onClick = viewModel::lancerCalcul,
            modifier = Modifier.fillMaxWidth().height(40.dp),
            enabled = problemes.isEmpty()
        ) {
            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(translate("multiration.calculerTout"))
        }
    }
}

/** « 2 référentiels × 3 poids × 4 K × 12 combinaisons ». */
@Composable
private fun DecompositionDuNombre(p: ParametresExploration, combinaisons: Long) {
    val (poids, k) = remember(p) { grilleExploration(p) }
    FlowRow(mainAxisSpacing = 4.dp, crossAxisSpacing = 4.dp) {
        Facteur(translate("multiration.facteur.referentiels", p.referenceIds.size.toString()))
        Signe("×")
        Facteur(translate("multiration.facteur.poids", (poids?.size ?: 0).toString()))
        Signe("×")
        Facteur(translate("multiration.facteur.k", (k?.size ?: 0).toString()))
        Signe("×")
        Facteur(translate("multiration.facteur.combinaisons", formaterEntier(combinaisons)))
    }
}

/** Arrondi des quantités, seuils tolérés, besoins pris en compte et nombre de scénarios autorisé. */
@Composable
private fun OngletOptions(viewModel: MultiRationViewModel, p: ParametresExploration) {
    val regler = viewModel::modifierParametres
    TitreSection(translate("multiration.arrondiTitre"))
    LigneOption(translate("multiration.arrondir"), p.arrondir) { v -> regler { it.copy(arrondir = v) } }
    if (p.arrondir) LigneOption(translate("multiration.arrondirSup"), p.arrondirAuSuperieur) { v ->
        regler { it.copy(arrondirAuSuperieur = v) }
    }
    val sens = translate(if (p.arrondirAuSuperieur) "multiration.arrondiSupAide" else "multiration.arrondiProcheAide")
    Aide("${translate("multiration.arrondiAide")} $sens")
    Divider()
    TitreSection(translate("multiration.seuilsTitre"))
    LigneOption(translate("multiration.ignorerOptimax"), p.ignorerOptimax) { v ->
        regler { it.copy(ignorerOptimax = v) }
    }
    Aide(translate("multiration.valeursAbsentesAide"))
    Divider()
    val references by viewModel.references.collectAsState()
    EditeurBesoins(p, references, p.cibles.values.map { it.nutriment }, regler)
    Divider()
    TitreSection(translate("multiration.limiteTitre"))
    ChampNombre(
        translate("multiration.maxScenarios"), p.maxScenarios, { v -> regler { it.copy(maxScenarios = v) } },
        Modifier.fillMaxWidth()
    )
}

/** Réglage à interrupteur, toute la ligne le bascule. */
@Composable
private fun LigneOption(texte: String, active: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().clickable { onChange(!active) }.padding(vertical = 2.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Text(texte, Modifier.weight(1f), fontSize = 13.sp)
    Interrupteur(active, onChange)
}

/** Configurations enregistrées en base : enregistrer, recharger, supprimer. */
@Composable
private fun OngletEnregistrees(viewModel: MultiRationViewModel) {
    val explorations by viewModel.explorations.collectAsState()
    val courante by viewModel.explorationCourante.collectAsState()
    var nom by remember(courante?.uuid) { mutableStateOf(courante?.nom.orEmpty()) }
    var aSupprimer by remember { mutableStateOf<String?>(null) }

    TitreSection(translate("multiration.enregistrerConfig"), aide = translate("multiration.enregistrerAide"))
    ChampTexte(
        value = nom,
        onValueChange = { nom = it },
        label = { Text(translate("multiration.nom"), fontSize = 11.sp) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        BoutonPrincipal(
            translate(if (courante != null) "commun.mettreAJour" else "general.save"),
            enabled = nom.isNotBlank(), taille = 12.sp
        ) { viewModel.enregistrerExploration(nom) }
        if (courante != null) OutlinedButton(
            onClick = { viewModel.enregistrerExploration(nom, commeNouvelle = true) },
            enabled = nom.isNotBlank()
        ) { Text(translate("multiration.enregistrerNouvelle"), fontSize = 12.sp) }
    }
    PetitBouton(translate("multiration.nouvelle"), Icons.Default.Refresh, onClick = viewModel::nouvelleExploration)
    Divider()
    TitreSection(translate("multiration.explorationsEnregistrees"))
    if (explorations.isEmpty()) TexteGris(translate("multiration.aucuneExploration"))
    explorations.forEach { e ->
        LigneExploration(
            nom = e.nom,
            espece = Espece.depuisCode(e.espece).translateEnum(),
            active = e.uuid == courante?.uuid,
            onCharger = { viewModel.chargerExploration(e.uuid) },
            onSupprimer = { aSupprimer = e.uuid }
        )
    }

    aSupprimer?.let { uuid ->
        val nomASupprimer = explorations.firstOrNull { it.uuid == uuid }?.nom.orEmpty()
        AlertDialog(
            onDismissRequest = { aSupprimer = null },
            title = { Text(translate("multiration.supprimerTitre")) },
            text = { Text(translate("multiration.supprimerTexte", nomASupprimer)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.supprimerExploration(uuid)
                        aSupprimer = null
                    }
                ) { Text(translate("general.delete"), color = MaterialTheme.colors.error) }
            },
            dismissButton = { TextButton(onClick = { aSupprimer = null }) { Text(translate("general.cancel")) } }
        )
    }
}

/** Une configuration enregistrée, encadrée si elle est ouverte ; toute la ligne la charge. */
@Composable
private fun LigneExploration(
    nom: String,
    espece: String,
    active: Boolean,
    onCharger: () -> Unit,
    onSupprimer: () -> Unit
) {
    val forme = RoundedCornerShape(6.dp)
    Row(
        Modifier.fillMaxWidth()
            .clip(forme)
            .background(if (active) VetNutriColors.Primary.copy(alpha = 0.1f) else Color.Transparent)
            .border(1.dp, if (active) VetNutriColors.Primary.copy(alpha = 0.4f) else VetNutriColors.Filet, forme)
            .clickable(onClick = onCharger)
            .padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(nom, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            TexteGris(espece, taille = 11.sp)
        }
        PetitBouton(translate("multiration.charger"), onClick = onCharger)
        IconButton(onClick = onSupprimer, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Default.Close, translate("general.delete"), Modifier.size(18.dp),
                MaterialTheme.colors.error
            )
        }
    }
}
