package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.Interrupteur
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Export.DocumentGraphiques
import fr.vetbrain.vetnutri_mp.Export.DocumentGraphiquesRations
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.ChartType
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.ChoixDeBase
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.ChoixDesRations
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.DensiteRationsChart
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.DossierExporte
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.EvolutionPoidsChart
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.FormatExport
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.GraphiqueHeader
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.GraphiqueLegend
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.LocalHauteurGraphique
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.NutrimentsRationsChart
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.RationsEnergieChart
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.ReglageCone
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.ZoneGraphiquesExportables
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.hauteurGraphiquePour
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.libellesExport
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.nomFichierSur
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.prepareGraphConsultations
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.rationsPourExport
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.rememberExportDeGraphiques
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.PrevisionPoidsViewModel

/** Graphiques des rations, dans l'ordre du document exporté ; ils y sont cochés d'avance. */
private val GRAPHIQUES_DES_RATIONS =
    listOf(ChartType.RATIONS_ENERGIE, ChartType.DENSITE_RATIONS, ChartType.NUTRIMENTS_RATIONS)

/**
 * Graphiques d'un animal : évolution du poids, puis énergie, densité et nutriments de ses rations, exportables en
 * image. [previsionPoidsViewModel] : prévision du poids du chien adulte, null quand elle n'est pas activée.
 * [versDocuments] : avec le bouton vers le générateur de documents, là où il existe.
 */
@Composable
fun AnalyseGraphiqueView(
    viewModel: AnimalDetailViewModel,
    modifier: Modifier = Modifier,
    previsionPoidsViewModel: PrevisionPoidsViewModel? = null,
    versDocuments: Boolean = true
) {
    val outilDocuments = LocalOutilDocuments.current
    val animal by viewModel.animal.collectAsState()
    val consultation by viewModel.selectedConsultation.collectAsState()
    var graphique by remember { mutableStateOf(ChartType.EVOLUTION_POIDS) }
    var consultationSeule by remember { mutableStateOf(true) }
    var aireEtSommes by remember { mutableStateOf(true) }
    var matiereSeche by remember { mutableStateOf(false) }
    var cone by remember { mutableStateOf(ReglageCone()) }

    val export = rememberExportDeGraphiques()
    export.Dialogues(
        titre = translate("graph.export.title"),
        info = translate("graph.export.info"),
        graphiques = GRAPHIQUES_DES_RATIONS + ChartType.EVOLUTION_POIDS,
        choisisParDefaut = GRAPHIQUES_DES_RATIONS,
        libelle = { translate(it.displayName) }
    ) { format, choisis ->
        val affiche = graphique
        val nom = animal?.nom.orEmpty()
        export.enregistrer("graphiques_${nomFichierSur(nom)}", format, retablir = { graphique = affiche }) {
            val images = export.capturer(
                choisis,
                afficher = { graphique = it },
                nom = { it.name.lowercase() },
                titre = { translate(it.displayName) }
            )
            val document = DocumentGraphiques(
                titre = translate("graph.export.doc.title", nom),
                sousTitre = consultation?.date?.enTexte().orEmpty(),
                graphiques = images.map { it.graphique },
                rations = rationsPourExport(
                    prepareGraphConsultations(
                        animal?.consultations.orEmpty(), consultation, consultationSeule, includeSums = true
                    )
                )
            )
            val texte = when (format) {
                FormatExport.MARKDOWN -> DocumentGraphiquesRations.markdown(document, libellesExport())
                FormatExport.LATEX -> DocumentGraphiquesRations.latex(document, libellesExport())
            }
            DossierExporte(texte, images)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val etroit = maxWidth < 600.dp
        val espace = if (etroit) AppSizes.paddingSmall else AppSizes.paddingMedium
        CompositionLocalProvider(LocalHauteurGraphique provides hauteurGraphiquePour(maxWidth, maxHeight)) {
            ZoneGraphiquesExportables(export) {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(espace),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(espace)
                ) {
                    GraphiqueHeader(graphique, { graphique = it }, etroit, onExport = { export.choixOuvert = true })
                    if (graphique != ChartType.EVOLUTION_POIDS) ReglageDesRations(
                        consultationSeule,
                        { consultationSeule = it },
                        aireEtSommes.takeIf { graphique != ChartType.DENSITE_RATIONS },
                        { aireEtSommes = it }
                    )
                    if (graphique == ChartType.DENSITE_RATIONS) ChoixDeBase(matiereSeche) { matiereSeche = it }

                    // Plusieurs graphiques émettent plusieurs blocs : carte, réglages, légende
                    Column(
                        modifier = Modifier.fillMaxWidth().then(export.zoneCapturee),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(espace)
                    ) {
                        val choix = ChoixDesRations(consultationSeule, avecSommes = aireEtSommes)
                        when (graphique) {
                            ChartType.EVOLUTION_POIDS -> EvolutionPoidsChart(
                                viewModel,
                                cone,
                                onCone = { cone = it },
                                versDocuments = outilDocuments?.takeIf { versDocuments }?.let { outil ->
                                    { poids ->
                                        animal?.let { outil.montrerPoids(it.uuid, consultation?.uuid, poids) }
                                    }
                                }
                            )
                            ChartType.RATIONS_ENERGIE -> RationsEnergieChart(viewModel, choix)
                            ChartType.DENSITE_RATIONS ->
                                DensiteRationsChart(viewModel, consultationSeule, matiereSeche)
                            ChartType.NUTRIMENTS_RATIONS -> NutrimentsRationsChart(viewModel, choix)
                        }
                    }
                    GraphiqueLegend(graphique)
                    if (graphique == ChartType.EVOLUTION_POIDS && previsionPoidsViewModel != null) {
                        PrevisionPoidsChienView(
                            viewModel = previsionPoidsViewModel,
                            animal = animal,
                            onEnregistrerConsultation = { viewModel.updateConsultation(it) }
                        )
                    }
                }
            }
        }
    }
}

/** Rations à montrer, et aire des mélanges possibles avec leurs sommes ; [aireEtSommes] null : sans objet. */
@Composable
private fun ReglageDesRations(
    consultationSeule: Boolean,
    onConsultationSeule: (Boolean) -> Unit,
    aireEtSommes: Boolean?,
    onAireEtSommes: (Boolean) -> Unit
) {
    @Composable
    fun RowScope.Reglage(actif: Boolean, onActif: (Boolean) -> Unit, libelle: String) =
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Interrupteur(actif, onActif)
            Text(translate(libelle), style = MaterialTheme.typography.body2)
        }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Reglage(consultationSeule, onConsultationSeule, "graph.consultationActuelleUniquement")
        if (aireEtSommes != null) Reglage(aireEtSommes, onAireEtSommes, "graph.aireEtSommes")
    }
    if (aireEtSommes == true) {
        Text(translate("graph.aireExplication"), style = MaterialTheme.typography.caption)
    }
}
