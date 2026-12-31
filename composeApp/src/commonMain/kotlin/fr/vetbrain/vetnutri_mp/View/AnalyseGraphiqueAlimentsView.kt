package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Button
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AlimentsAffiches
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Components.LocalOutilDocuments
import fr.vetbrain.vetnutri_mp.Components.RetourSysteme
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.EquationSource
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.BoutonIllustre
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.ChoixDAxe
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.ChoixDeBase
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.DossierExporte
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.GraphiqueEnCalcul
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.GraphiqueImpossible
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.LocalHauteurGraphique
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.SignalerCalculGraphique
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.ZoneGraphiquesExportables
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.hauteurGraphiquePour
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.rememberExportDeGraphiques
import fr.vetbrain.vetnutri_mp.ViewModel.AnimalDetailViewModel

/**
 * Analyse d'aliments par leurs graphiques, exportables : densité, énergie des macronutriments, minéraux, nutriments
 * choisis, composition et couverture des besoins. [viewModel] y ajoute les rations de la consultation ouverte.
 * [alimentsComparaison] : groupe B, comparé aux [aliments] par des boîtes à moustaches ; vide, pas de comparaison.
 * [nomGroupeA] et [nomGroupeB] : noms des groupes, vides pour « Groupe A » et « Groupe B ». [versDocuments] faux :
 * rien ne sort vers un document (cas reçu sans droit d'export).
 */
@Composable
fun AnalyseGraphiqueAlimentsView(
    aliments: List<AlimentEv>,
    referenceEv: ReferenceEv?,
    viewModel: AnimalDetailViewModel,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    alimentsComparaison: List<AlimentEv> = emptyList(),
    nomGroupeA: String = "",
    nomGroupeB: String = "",
    versDocuments: Boolean = true
) {
    val reglages = remember { ReglagesAliments() }
    val consultation = viewModel.selectedConsultation.collectAsState().value
    val entretien = EntretienAnimal(
        besoinEnergetique = viewModel.besoinEnergetiqueStandard.collectAsState().value,
        poids = viewModel.poidsEffectif.collectAsState().value,
        poidsMetabolique = viewModel.poidsMetabolique.collectAsState().value
    )
    LaunchedEffect(viewModel, consultation) {
        if (consultation != null) viewModel.calculerValeursMetaboliques(consultation)
    }
    LaunchedEffect(alimentsComparaison.isEmpty()) {
        if (alimentsComparaison.isEmpty() && reglages.onglet == OngletAliments.COMPARAISON) {
            reglages.onglet = OngletAliments.DENSITE
        }
    }
    val sources = SourcesAliments(
        aliments, alimentsComparaison, nomGroupeA, nomGroupeB, consultation, entretien, referenceEv, viewModel.equations
    )
    val donnees = mesurerAliments(sources, reglages)

    val export = rememberExportDeGraphiques()
    val onglets = ongletsExportables(avecComparaison = donnees.groupeB.isNotEmpty())
    export.Dialogues(
        titre = translate("graphAliments.export.title"),
        info = translate("graphAliments.export.info"),
        graphiques = onglets,
        choisisParDefaut = onglets,
        libelle = { titreExport(it, reglages.nutriments) }
    ) { format, choisis ->
        val affiche = reglages.onglet
        export.enregistrer("graphiques_aliments", format, retablir = { reglages.onglet = affiche }) {
            val images = export.capturer(
                choisis.filterNot { it.enTableau },
                afficher = { reglages.onglet = it },
                nom = { it.cle },
                titre = { titreExport(it, reglages.nutriments) }
            )
            val document = documentDesAliments(choisis, images.map { it.graphique }, donnees, sources, reglages)
            DossierExporte(texteDuDocument(document, format), images)
        }
    }

    RetourSysteme(onClose)
    ZoneGraphiquesExportables(export) {
        SignalerCalculGraphique(donnees.enCours)
        Column(
            modifier.fillMaxSize().padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
        ) {
            val pret = !donnees.enAttente && !export.enCours
            val outilDocuments = LocalOutilDocuments.current?.takeIf { versDocuments }
            EnTeteAnalyse(
                nombre = aliments.size,
                onClose = onClose,
                versDocuments = outilDocuments?.let { outil ->
                    { outil.montrerAliments(alimentsAffiches(donnees, sources, reglages)) }
                },
                documentsPrets = pret && aliments.any { it.uuid !in reglages.masques },
                onExport = { export.choixOuvert = true },
                exportPret = pret && referenceEv != null
            )
            ChoixDeLOnglet(reglages.onglet, avecComparaison = alimentsComparaison.isNotEmpty()) {
                reglages.onglet = it
            }
            // La part d'énergie et la couverture des besoins n'ont pas de base ; l'analyse détaillée porte son choix
            if (!reglages.onglet.enTableau && reglages.onglet != OngletAliments.PROTEINES_LIPIDES) {
                ChoixDeBase(reglages.enMatiereSeche) { reglages.enMatiereSeche = it }
            }
            when {
                referenceEv == null -> GraphiqueImpossible(
                    translate("consultation.edit.ref.general_none"),
                    translate("graph.selectReferenceHint"),
                    Modifier.fillMaxSize()
                )
                donnees.enAttente -> GraphiqueEnCalcul(
                    translate("auto.view.analysegraphiquealimentsview.calcul_des_valeurs_nutritionnelles"),
                    MaterialTheme.typography.body1,
                    Modifier.fillMaxSize()
                )
                else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                    CompositionLocalProvider(
                        LocalHauteurGraphique provides hauteurGraphiquePour(maxWidth, maxHeight)
                    ) {
                        ListeEtContenu(etroit = maxWidth < 800.dp, donnees, reglages) { place, suite ->
                            ContenuDeLOnglet(
                                donnees, reglages, referenceEv, viewModel.equations, entretien,
                                export.zoneCapturee, place, suite
                            )
                        }
                    }
                    AjoutAuxRations(
                        viewModel,
                        aliments.find { it.uuid == reglages.selection },
                        Modifier.align(Alignment.BottomEnd).padding(16.dp)
                    )
                }
            }
        }
    }
}

/** Ce que l'écran affiche, repris par le générateur de documents. */
private fun alimentsAffiches(
    donnees: DonneesAliments,
    sources: SourcesAliments,
    reglages: ReglagesAliments
) = AlimentsAffiches(
    aliments = sources.aliments.map { it.uuid } - reglages.masques,
    groupeB = sources.groupeB.map { it.uuid },
    nomA = sources.nomA,
    nomB = sources.nomB,
    reference = sources.reference?.uuid,
    animal = sources.consultation?.idAnim,
    consultation = sources.consultation?.uuid,
    rationsMasquees = donnees.rations.map { it.aliment.uuid }.filter { it in reglages.masques },
    auMinimum = reglages.auMinimum,
    coefficient = reglages.coefficient,
    matiereSeche = reglages.enMatiereSeche,
    onglet = reglages.onglet.cle,
    nutriments = if (reglages.onglet == OngletAliments.COMPARAISON) reglages.nutrimentsBoites
    else reglages.nutriments.map { it.key }.filter { it.isNotEmpty() }
)

/**
 * Liste des aliments à gauche du [contenu], sauf devant un tableau, qui prend toute la largeur ; [etroit] : sous le
 * graphique, avec lequel elle défile. [contenu] reçoit sa place et ce qui le suit.
 */
@Composable
private fun ListeEtContenu(
    etroit: Boolean,
    donnees: DonneesAliments,
    reglages: ReglagesAliments,
    contenu: @Composable (place: Modifier, suite: @Composable () -> Unit) -> Unit
) {
    @Composable
    fun Liste() = ListeAlimentsAnalyse(
        donnees.aliments + donnees.rations,
        reglages.selection,
        reglages.masques,
        onSelection = { reglages.selection = it },
        onMasques = { reglages.masques = it },
        defilante = !etroit
    )

    if (etroit) contenu(Modifier.fillMaxSize()) { Liste() }
    else Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)) {
        if (!reglages.onglet.enTableau) {
            Box(Modifier.widthIn(min = 260.dp).fillMaxWidth(0.25f).fillMaxHeight()) { Liste() }
        }
        contenu(Modifier.weight(1f).fillMaxHeight()) {}
    }
}

/** Contenu de l'onglet choisi ; [suite] se place sous un graphique et défile avec lui. */
@Composable
private fun ContenuDeLOnglet(
    donnees: DonneesAliments,
    reglages: ReglagesAliments,
    reference: ReferenceEv,
    equations: EquationSource,
    entretien: EntretienAnimal,
    zoneCapturee: Modifier,
    place: Modifier,
    suite: @Composable () -> Unit
) = when (reglages.onglet) {
    OngletAliments.ANALYSE_DETAILLEE -> AnalyseDetailleeAlimentsView(
        donnees.visibles,
        reglages.selection,
        reference,
        equations,
        reglages.enMatiereSeche,
        onEnMatiereSeche = { reglages.enMatiereSeche = it },
        modifier = place
    )
    OngletAliments.HEATMAP -> HeatMapAlimentsView(
        donnees.visibles,
        reference,
        equations,
        entretien,
        auMinimum = reglages.auMinimum,
        onAuMinimum = { reglages.auMinimum = it },
        coefficient = reglages.coefficient,
        onCoefficient = { reglages.coefficient = it },
        modifier = place
    )
    OngletAliments.COMPARAISON -> ComparaisonBoitesAMoustaches(
        mesures = donnees.boites,
        noms = donnees.noms,
        groupeBVide = donnees.groupeB.isEmpty(),
        nutrimentsDisponibles = donnees.nutrimentsAjoutables,
        nutrimentsAjoutes = reglages.nutrimentsBoites,
        onNutriments = { reglages.nutrimentsBoites = it },
        zoneCapturee = zoneCapturee,
        modifier = place.verticalScroll(rememberScrollState())
    )
    else -> Column(
        place.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
    ) {
        GraphiqueAliments(
            donnees.representes,
            reglages.onglet,
            reglages.selection,
            reglages.nutrimentX,
            reglages.nutrimentY,
            reglages.enMatiereSeche,
            reference,
            equations,
            Modifier.fillMaxWidth().then(zoneCapturee)
        )
        if (reglages.onglet == OngletAliments.NUTRIMENTS) ChoixDesNutriments(reglages)
        suite()
    }
}

/**
 * Titre et retour, puis exports, dessous quand la place manque. [versDocuments] : même analyse relue et redessinée
 * pour Word, PowerPoint, LaTeX ou R ; null là où ils n'existent pas.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EnTeteAnalyse(
    nombre: Int,
    onClose: () -> Unit,
    versDocuments: (() -> Unit)?,
    documentsPrets: Boolean,
    onExport: () -> Unit,
    exportPret: Boolean
) = FlowRow(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    itemVerticalAlignment = Alignment.CenterVertically
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
    ) {
        IconButtonWithTooltip(
            Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription =
                translate("auto.view.analysegraphiquealimentsview.retour_a_la_selection_d_aliments"),
            tooltip = translate("commun.retour"),
            onClick = onClose,
            tint = VetNutriColors.Primary
        )
        Column {
            Text(
                translate("graphAliments.titreAnalyse", nombre.toString()),
                style = MaterialTheme.typography.h5,
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary
            )
            TexteDiscret(
                translate("auto.view.analysegraphiquealimentsview.visualisation_des_caracteristiques_nutritionnell")
            )
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
        if (versDocuments != null) BoutonIllustre(
            Icons.Default.Description, translate("documents.outil.ouvrir"), documentsPrets, versDocuments
        )
        BoutonIllustre(Icons.Default.FileDownload, translate("commun.exporter"), exportPret, onExport)
    }
}

/** Onglets, tous visibles, sur plusieurs lignes si besoin ; [avecComparaison] : avec les boîtes à moustaches. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoixDeLOnglet(actif: OngletAliments, avecComparaison: Boolean, onChoix: (OngletAliments) -> Unit) =
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        OngletAliments.entries.filter { avecComparaison || it != OngletAliments.COMPARAISON }.forEach { onglet ->
            Button(
                onClick = { onChoix(onglet) },
                modifier = Modifier.heightIn(min = 32.dp),
                colors = ButtonDefaults.buttonColors(
                    backgroundColor = if (onglet == actif) VetNutriColors.Primary else Color.Gray.copy(alpha = 0.3f),
                    contentColor = if (onglet == actif) Color.White else Color.Black
                ),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    translate(onglet.libelle),
                    style = MaterialTheme.typography.caption,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

/** Choix des nutriments des deux axes de l'onglet personnalisé. */
@Composable
private fun ChoixDesNutriments(reglages: ReglagesAliments) = Row(
    modifier = Modifier.fillMaxWidth().padding(top = AppSizes.paddingSmall + AppSizes.paddingMedium),
    horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingMedium)
) {
    ChoixDAxe(translate("graph.axisXLabel"), reglages.nutrimentX.displayName, Modifier.weight(1f)) { ouvert, fermer ->
        MenuNutriments(ouvert, fermer, NUTRIMENT_OPTIONS) { reglages.nutrimentX = it }
    }
    ChoixDAxe(translate("graph.axisYLabel"), reglages.nutrimentY.displayName, Modifier.weight(1f)) { ouvert, fermer ->
        MenuNutriments(ouvert, fermer, NUTRIMENT_OPTIONS) { reglages.nutrimentY = it }
    }
}
