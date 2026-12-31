package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.LocalTextStyle
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Scaffold
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.TopBarSimple
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.MigrationCounts
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.MigrationResult
import fr.vetbrain.vetnutri_mp.ViewModel.LegacyMigrationViewModel.Step
import fr.vetbrain.vetnutri_mp.browseLegacyV2DbFolder
import kotlinx.coroutines.launch

private const val TEXTES = "auto.view.legacymigrationview"

/** Reprise des données de VetNutri 2 : recherche de son dossier, aperçu de ce qui sera repris, puis import. */
@Composable
fun LegacyMigrationView(
    viewModel: LegacyMigrationViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val etape by viewModel.step.collectAsState()
    val journal by viewModel.log.collectAsState()
    val scope = rememberCoroutineScope()
    val quitter = {
        viewModel.reset()
        onNavigateBack()
    }
    val parcourir: () -> Unit = { scope.launch { browseLegacyV2DbFolder()?.let(viewModel::useCustomPath) } }

    LaunchedEffect(Unit) { if (etape is Step.Idle) viewModel.detect() }

    Scaffold(
        topBar = { TopBarSimple(title = translate("admin.import.legacy"), onNavigateBack = quitter) }
    ) { marges ->
        Box(modifier.fillMaxSize().padding(marges).padding(16.dp)) {
            when (val e = etape) {
                is Step.Idle, is Step.Detecting -> Attente("$TEXTES.recherche_de_vetnutri_2")
                is Step.NotDetected -> DossierIntrouvable(parcourir)
                is Step.Detected ->
                    DossierTrouve(e.path, onContinuer = { viewModel.loadPreview(e.path) }, onParcourir = parcourir)
                is Step.Previewing -> Attente("$TEXTES.lecture_des_donnees")
                is Step.Preview ->
                    Apercu(e.counts, onImporter = { viewModel.startMigration(e.path) }, onRetour = viewModel::detect)
                is Step.Migrating -> ImportEnCours(journal)
                is Step.Done -> Bilan(e.result, journal, onFermer = quitter)
                is Step.Error -> Echec(e.message, onRecommencer = viewModel::detect)
            }
        }
    }
}

@Composable
private fun Attente(cle: String) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text(translate(cle))
    }
}

@Composable
private fun DossierIntrouvable(onParcourir: () -> Unit) = Panneau {
    Carte {
        TitreAvecIcone(
            Icons.Default.Warning, VetNutriColors.Attention, translate("$TEXTES.vetnutri_2_non_detecte_automatiquement")
        )
        Text(
            translate("$TEXTES.selectionnez_manuellement_le_dossier_db_de_votre") + " " +
                translate("legacy.contenuDuDossier"),
            style = MaterialTheme.typography.body2
        )
    }
    Button(onClick = onParcourir, modifier = Modifier.fillMaxWidth()) { LibelleDossier("$TEXTES.parcourir") }
}

@Composable
private fun DossierTrouve(chemin: String, onContinuer: () -> Unit, onParcourir: () -> Unit) = Panneau {
    Carte {
        TitreAvecIcone(Icons.Default.CheckCircle, VetNutriColors.Conforme, translate("$TEXTES.vetnutri_2_trouve"))
        Text(chemin, style = MaterialTheme.typography.caption)
    }
    Button(onClick = onContinuer, modifier = Modifier.fillMaxWidth()) {
        Text(translate("$TEXTES.analyser_les_donnees"))
    }
    OutlinedButton(onClick = onParcourir, modifier = Modifier.fillMaxWidth()) {
        LibelleDossier("$TEXTES.choisir_un_autre_dossier")
    }
}

@Composable
private fun LibelleDossier(cle: String) {
    Icon(Icons.Default.FolderOpen, contentDescription = null)
    Spacer(Modifier.width(8.dp))
    Text(translate(cle))
}

@Composable
private fun Apercu(nombres: MigrationCounts, onImporter: () -> Unit, onRetour: () -> Unit) =
    Panneau(Modifier.verticalScroll(rememberScrollState())) {
        Text(translate("$TEXTES.donnees_a_importer"), style = MaterialTheme.typography.h6)
        Carte(ecart = 6.dp) { LignesNombres(nombres) }
        Card(Modifier.fillMaxWidth(), backgroundColor = VetNutriColors.FondAvertissement, elevation = 0.dp) {
            Text(
                translate("$TEXTES.les_donnees_existantes_meme_uuid_ne_seront_pas_e"),
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.body2
            )
        }
        val importable = with(nombres) {
            listOf(animals, foods, consultations, references, equations, biblioRefs).any { it > 0 }
        }
        Button(onClick = onImporter, enabled = importable, modifier = Modifier.fillMaxWidth()) {
            Text(translate("$TEXTES.importer_les_donnees"))
        }
        OutlinedButton(onClick = onRetour, modifier = Modifier.fillMaxWidth()) { Text(translate("commun.retour")) }
    }

@Composable
private fun ImportEnCours(journal: List<String>) = Panneau(Modifier.fillMaxSize()) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(translate("$TEXTES.migration_en_cours"), fontWeight = FontWeight.Medium)
    }
    Journal(journal, marge = 12.dp)
}

@Composable
private fun Bilan(resultat: MigrationResult, journal: List<String>, onFermer: () -> Unit) =
    Panneau(Modifier.fillMaxSize()) {
        TitreAvecIcone(
            Icons.Default.CheckCircle,
            VetNutriColors.Conforme,
            translate("$TEXTES.migration_terminee"),
            style = MaterialTheme.typography.h6
        )
        Carte(ecart = 4.dp) {
            Text(translate("$TEXTES.importes"), fontWeight = FontWeight.Bold)
            LignesNombres(resultat.imported)
            // Le nombre de rations et de pesées ignorées ne va qu'au journal
            val ignores = resultat.skipped.copy(rations = 0, weights = 0)
            if (ignores.parNature().any { it.second > 0 }) {
                Divider(Modifier.padding(vertical = 4.dp))
                Text(translate("$TEXTES.ignores_deja_presents"), fontWeight = FontWeight.Bold)
                LignesNombres(ignores, sansLesNuls = true)
            }
            if (resultat.errors.isNotEmpty()) {
                Divider(Modifier.padding(vertical = 4.dp))
                Text(
                    translate("$TEXTES.erreurs_arg", "${resultat.errors.size}"),
                    color = MaterialTheme.colors.error,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        if (journal.isNotEmpty()) Journal(journal, marge = 8.dp)
        Button(onClick = onFermer, modifier = Modifier.fillMaxWidth()) { Text(translate("general.close")) }
    }

@Composable
private fun Echec(message: String, onRecommencer: () -> Unit) = Panneau {
    Card(Modifier.fillMaxWidth(), backgroundColor = VetNutriColors.FondHorsLimites, elevation = 2.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val rouge = MaterialTheme.colors.error
            TitreAvecIcone(Icons.Default.Warning, rouge, translate("general.error"), couleurTexte = rouge)
            Text(message, style = MaterialTheme.typography.body2)
        }
    }
    OutlinedButton(onClick = onRecommencer, modifier = Modifier.fillMaxWidth()) {
        Text(translate("$TEXTES.recommencer"))
    }
}

@Composable
private fun Panneau(modifier: Modifier = Modifier, contenu: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), content = contenu)

@Composable
private fun Carte(ecart: Dp = 8.dp, contenu: @Composable ColumnScope.() -> Unit) =
    Card(Modifier.fillMaxWidth(), elevation = 2.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(ecart), content = contenu)
    }

@Composable
private fun TitreAvecIcone(
    icone: ImageVector,
    couleurIcone: Color,
    texte: String,
    style: TextStyle = LocalTextStyle.current,
    couleurTexte: Color = Color.Unspecified
) = Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(icone, contentDescription = null, tint = couleurIcone)
    Spacer(Modifier.width(8.dp))
    Text(texte, style = style, color = couleurTexte, fontWeight = FontWeight.Bold)
}

/** Messages de l'import, dans la place restante. */
@Composable
private fun ColumnScope.Journal(lignes: List<String>, marge: Dp) =
    Card(Modifier.fillMaxWidth().weight(1f), elevation = 1.dp) {
        LazyColumn(Modifier.fillMaxSize().padding(marge)) {
            items(lignes) { Text(it, style = MaterialTheme.typography.caption) }
        }
    }

@Composable
private fun LignesNombres(nombres: MigrationCounts, sansLesNuls: Boolean = false) =
    nombres.parNature().filter { !sansLesNuls || it.second > 0 }.forEach { (cle, nombre) ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(translate(cle))
            Text("$nombre", fontWeight = FontWeight.Medium)
        }
    }

/** Clé du libellé et nombre d'éléments, dans l'ordre d'affichage. */
private fun MigrationCounts.parNature(): List<Pair<String, Int>> = listOf(
    "legacy.animaux" to animals,
    "animalDetail.consultations" to consultations,
    "animalDetail.rations" to rations,
    "legacy.pesees" to weights,
    "database.stat.foods" to foods,
    "legacy.biblio" to biblioRefs,
    "legacy.equations" to equations,
    "legacy.referentiels" to references
)
