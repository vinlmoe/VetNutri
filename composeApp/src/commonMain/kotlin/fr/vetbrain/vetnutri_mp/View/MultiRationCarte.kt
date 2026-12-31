package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.CaseEquilibre
import fr.vetbrain.vetnutri_mp.Data.ScenarioExploration
import fr.vetbrain.vetnutri_mp.Data.StatutScenario
import fr.vetbrain.vetnutri_mp.Data.ZoneEquilibre
import fr.vetbrain.vetnutri_mp.Data.formaterQuantite
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.MultiRationViewModel

/** Largeur du panneau de détail d'une case, à côté de la carte. */
internal val LARGEUR_DETAIL = 400.dp

/** Nombre maximal de rations d'une case ouvertes ensemble dans la vue ration. */
private const val MAX_RATIONS_PAR_CASE = 20

/** Choix du menu des combinaisons : une valeur nulle y serait affichée comme « Sélectionner ». */
private const val TOUTES_LES_COMBINAISONS = -1

private val LARGEUR_CASE = 58.dp
private val LARGEUR_AXE = 52.dp

private val OrangeEnergie = Color(0xFFE07B39)

/** De 1 seuil manqué (clair) à 5 et plus (foncé). */
private val NUANCES_SEUILS =
    listOf(Color(0xFFF2A9A3), Color(0xFFE57A70), Color(0xFFD04A42), Color(0xFFA82C27), Color(0xFF751A17))

/** Vert si équilibrable, rouge d'autant plus foncé que les seuils manqués sont nombreux. */
private val CaseEquilibre.couleur: Color
    get() = when (zone) {
        ZoneEquilibre.EQUILIBRABLE -> VetNutriColors.Conforme
        ZoneEquilibre.SEUILS_NON_RESPECTES ->
            NUANCES_SEUILS[(minSeuilsManques ?: NUANCES_SEUILS.size).coerceIn(1, NUANCES_SEUILS.size) - 1]
        ZoneEquilibre.ENERGIE_DEPASSEE -> OrangeEnergie
        ZoneEquilibre.NON_EVALUABLE -> GrisNonEvaluable
    }

private val StatutScenario.couleur: Color
    get() = when (this) {
        StatutScenario.CONFORME, StatutScenario.CONFORME_SOUS_RESERVE -> VetNutriColors.Conforme
        StatutScenario.SEUILS_NON_RESPECTES -> VetNutriColors.HorsLimites
        StatutScenario.ENERGIE_DEPASSEE -> OrangeEnergie
        StatutScenario.CIBLE_ABSENTE, StatutScenario.NON_CALCULABLE -> GrisNonEvaluable
    }

private val StatutScenario.libelle: String get() = translate("multiration.statut.$name")

/** Grande fenêtre : carte à gauche, détail de la case à droite, chacun défile seul. */
@Composable
internal fun CarteEtDetail(viewModel: MultiRationViewModel, modifier: Modifier) {
    val choisie by viewModel.caseSelectionnee.collectAsState()
    Row(modifier) {
        Column(
            Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 8.dp, end = 12.dp)
        ) { CarteExploration(viewModel, detailACote = true) }
        Column(
            Modifier.width(LARGEUR_DETAIL).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 8.dp)
        ) { choisie?.let { DetailCase(viewModel, it) } ?: AucuneCase() }
    }
}

@Composable
private fun AucuneCase() = CarteFilet {
    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.GridOn, contentDescription = null, Modifier.size(28.dp), couleurDiscrete())
        Spacer(Modifier.height(8.dp))
        Text(
            translate("multiration.detail.aucuneCase"), color = couleurDiscrete(), fontSize = 13.sp,
            textAlign = TextAlign.Center
        )
    }
}

/** Une carte par référentiel ; sauf s'il est affiché [detailACote], le détail d'une case suit la sienne. */
@Composable
internal fun CarteExploration(viewModel: MultiRationViewModel, detailACote: Boolean = false) {
    val cases by viewModel.casesAffichees.collectAsState()
    val choisie by viewModel.caseSelectionnee.collectAsState()
    val parReference = remember(cases) { cases.groupBy { it.reference.uuid } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutilsCarte(viewModel)
        parReference.forEach { (reference, casesReference) ->
            CarteReference(casesReference, choisie, viewModel::selectionnerCase)
            choisie?.takeIf { !detailACote && it.reference.uuid == reference }?.let { DetailCase(viewModel, it) }
        }
        Aide(translate("multiration.equilibrableAide"))
        if (cases.isEmpty()) Text(translate("multiration.courbes.aucuneDonnee"), fontSize = 12.sp)
    }
}

/** Filtre de la carte par combinaison et légende. */
@Composable
private fun OutilsCarte(viewModel: MultiRationViewModel) {
    val synthese by viewModel.synthese.collectAsState()
    val filtre by viewModel.combinaisonFiltre.collectAsState()
    val parNumero = remember(synthese) { synthese.combinaisons.associateBy { it.combinaison } }
    val options = remember(synthese) { listOf(TOUTES_LES_COMBINAISONS) + parNumero.keys }
    Row(verticalAlignment = Alignment.CenterVertically) {
        DropdownField(
            label = translate("multiration.carte.combinaisonAffichee"),
            selectedValue = filtre ?: TOUTES_LES_COMBINAISONS,
            options = options,
            onValueChange = { viewModel.filtrerCombinaison(it.takeIf { n -> n != TOUTES_LES_COMBINAISONS }) },
            valueToString = { numero ->
                parNumero[numero]?.let { c ->
                    translate(
                        "multiration.carte.uneCombinaison", "$numero", c.aliments.joinToString(" + "),
                        "${c.casesConformes}", "${c.cases}"
                    )
                } ?: translate("multiration.carte.toutes")
            },
            modifier = Modifier.weight(1f)
        )
        if (filtre != null) IconButton(onClick = { viewModel.filtrerCombinaison(null) }) {
            Icon(Icons.Default.Close, contentDescription = translate("multiration.carte.toutes"))
        }
    }
    Aide(translate(if (filtre == null) "multiration.cliquerCase" else "multiration.carte.filtreAide"))
    LegendeZones()
}

@Composable
private fun LegendeZones() {
    FlowRow(Modifier.padding(vertical = 4.dp), mainAxisSpacing = 14.dp, crossAxisSpacing = 4.dp) {
        ElementLegende(VetNutriColors.Conforme, ZoneEquilibre.EQUILIBRABLE.libelle)
        Row(verticalAlignment = Alignment.CenterVertically) {
            NUANCES_SEUILS.forEach { Box(Modifier.size(width = 8.dp, height = 12.dp).background(it)) }
            Text(" " + translate("multiration.legende.seuils"), fontSize = 11.sp)
        }
        ElementLegende(OrangeEnergie, translate("multiration.legende.energie"))
        ElementLegende(GrisNonEvaluable, translate("multiration.legende.nonEvaluable"))
    }
}

private val ZoneEquilibre.libelle: String get() = translate("multiration.zone.$name")

@Composable
private fun ElementLegende(couleur: Color, texte: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(12.dp).clip(RoundedCornerShape(2.dp)).background(couleur))
    Text(" $texte", fontSize = 11.sp)
}

/** Carte poids × K d'un référentiel : K en ordonnée (croissant vers le haut), poids en abscisse. */
@Composable
private fun CarteReference(cases: List<CaseEquilibre>, selection: CaseEquilibre?, onClick: (CaseEquilibre) -> Unit) {
    val poids = remember(cases) { cases.map { it.poids }.distinct().sorted() }
    val ks = remember(cases) { cases.map { it.k }.distinct().sortedDescending() }
    val parCle = remember(cases) { cases.associateBy { it.poids to it.k } }
    val equilibrables = remember(cases) { cases.count { it.zone == ZoneEquilibre.EQUILIBRABLE } }

    CarteFilet {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(cases.first().reference.nom, Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    translate("multiration.carte.casesEquilibrables", "$equilibrables", "${cases.size}"),
                    fontSize = 12.sp,
                    color = if (equilibrables > 0) VetNutriColors.Conforme else couleurDiscrete()
                )
            }
            Spacer(Modifier.height(6.dp))
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                ks.forEach { k ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TexteGris("K ${formaterQuantite(k)}", Modifier.width(LARGEUR_AXE), 11.sp)
                        poids.forEach { p ->
                            val case = parCle[p to k]
                            val choisie = case != null && selection?.memeCellule(case) == true
                            CelluleCarte(case, choisie) { case?.let(onClick) }
                        }
                    }
                }
                Row(Modifier.padding(start = LARGEUR_AXE)) {
                    poids.forEach { p ->
                        Text(
                            formaterQuantite(p), Modifier.width(LARGEUR_CASE), couleurDiscrete(), fontSize = 11.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                Text(
                    translate("multiration.carte.axePoids"),
                    Modifier.padding(start = LARGEUR_AXE).width(LARGEUR_CASE * poids.size),
                    couleurDiscrete(), fontSize = 11.sp, textAlign = TextAlign.Center
                )
            }
        }
    }
}

/** Combinaisons conformes sur le total si la case est équilibrable, sinon nombre de seuils manqués au mieux. */
@Composable
private fun CelluleCarte(case: CaseEquilibre?, choisie: Boolean, onClick: () -> Unit) {
    val fond = case?.couleur ?: Color(0xFFEDEDED)
    val forme = RoundedCornerShape(4.dp)
    Box(
        Modifier.padding(1.5.dp)
            .size(width = LARGEUR_CASE - 3.dp, height = 30.dp)
            .clip(forme)
            .background(fond)
            .then(if (choisie) Modifier.border(BorderStroke(2.5.dp, Color(0xFF102A2A)), forme) else Modifier)
            .clickable(enabled = case != null, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (case != null) Text(
            if (case.zone == ZoneEquilibre.EQUILIBRABLE) "${case.conformesOuSousReserve}/${case.combinaisons}"
            else case.minSeuilsManques?.toString() ?: "–",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (fond.luminance() > 0.45f) Color(0xFF1B1B1B) else Color.White,
            textAlign = TextAlign.Center
        )
    }
}

/** Case choisie : sa zone, la ration sélectionnée et toutes ses combinaisons. */
@Composable
private fun DetailCase(viewModel: MultiRationViewModel, case: CaseEquilibre) {
    val scenario by viewModel.scenarioSelectionne.collectAsState()
    var conformesSeulement by remember(case) { mutableStateOf(false) }
    val scenarios = remember(case, conformesSeulement) {
        case.scenarios.filter { !conformesSeulement || it.statut.conforme }
    }
    val couleur = case.couleur

    Card(Modifier.fillMaxWidth(), elevation = 2.dp, border = BorderStroke(1.dp, couleur.copy(alpha = 0.6f))) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(couleur.copy(alpha = 0.12f))
                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(case.reference.nom, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("${formaterQuantite(case.poids)} kg · K ${formaterQuantite(case.k)}", fontSize = 13.sp)
                }
                IconButton(onClick = { viewModel.selectionnerCase(null) }) {
                    Icon(Icons.Default.Close, contentDescription = translate("general.close"))
                }
            }
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BilanCase(case)
                ActionsCase(viewModel, case, scenario)
                Aide(translate("multiration.ouvrirAide"))
                scenario?.takeIf { s -> case.scenarios.any { it.id == s.id } }?.let { DetailScenario(it) }
                Divider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        translate("multiration.combinaisonsCase"), Modifier.weight(1f), fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                    PuceFiltre(
                        translate("multiration.detail.conformesSeulement"), conformesSeulement,
                        onClick = { conformesSeulement = !conformesSeulement }
                    )
                }
                if (scenarios.isEmpty()) TexteGris(translate("multiration.detail.aucunConforme"))
                ListeParPages(scenarios, cle = case to conformesSeulement) { _, s ->
                    LigneScenario(s, choisi = s.id == scenario?.id) { viewModel.selectionnerScenario(s) }
                }
            }
        }
    }
}

/** Zone de la case, nombre de combinaisons conformes et seuils le plus souvent manqués. */
@Composable
private fun BilanCase(case: CaseEquilibre) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(case.couleur))
        Text(case.zone.libelle, Modifier.padding(start = 6.dp), fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
    Text(
        translate("multiration.detailCase.conformes", "${case.conformesOuSousReserve}", "${case.combinaisons}"),
        fontSize = 12.sp
    )
    if (case.seuilsLimitants.isNotEmpty())
        TexteGris(translate("multiration.seuilsLimitants", case.seuilsLimitants))
}

/** Ouvrir dans la vue ration la ration sélectionnée, ou les premières de la case. */
@Composable
private fun ActionsCase(viewModel: MultiRationViewModel, case: CaseEquilibre, scenario: ScenarioExploration?) =
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        BoutonPrincipal(translate("multiration.analyserEditer"), enabled = scenario != null, taille = 12.sp) {
            scenario?.let { viewModel.ouvrirDansAnalyse(listOf(it)) }
        }
        val premieres = case.scenarios.take(MAX_RATIONS_PAR_CASE)
        OutlinedButton(onClick = { viewModel.ouvrirDansAnalyse(premieres) }, enabled = premieres.isNotEmpty()) {
            Text(translate("multiration.ouvrirCase", "${premieres.size}"), fontSize = 12.sp)
        }
    }

/** Une combinaison de la case : aliments utilisés, statut et nombre de seuils manqués. */
@Composable
private fun LigneScenario(s: ScenarioExploration, choisi: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(if (choisi) VetNutriColors.Primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(9.dp).clip(CircleShape).background(s.statut.couleur))
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            val aliments = s.ration.alimentMutableList.filter { it.quantite > 0.0 }
            Text(
                aliments.joinToString(" + ") { it.aliment?.nom ?: "?" }.ifEmpty { s.message },
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val manques = s.seuilsManques.size
            Text(
                s.statut.libelle + if (manques == 0) "" else " · ${translate("multiration.nbSeuils", "$manques")}",
                fontSize = 11.sp,
                color = s.statut.couleur
            )
        }
        TexteGris("#${s.combinaison}", taille = 11.sp)
    }
}

/** Composition de la ration choisie, bilan énergétique et écarts aux seuils. */
@Composable
private fun DetailScenario(s: ScenarioExploration) {
    val forme = RoundedCornerShape(6.dp)
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colors.onSurface.copy(alpha = 0.03f), forme)
            .border(1.dp, VetNutriColors.Filet, forme)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                translate("multiration.detail", s.id), Modifier.weight(1f), fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Text(s.statut.libelle, fontSize = 11.sp, color = s.statut.couleur, fontWeight = FontWeight.Medium)
        }
        s.ration.alimentMutableList.forEachIndexed { i, a ->
            val nul = a.quantite <= 0.0
            Row {
                TexteGris(s.roles.getOrNull(i)?.libelle.orEmpty(), Modifier.width(96.dp), 11.sp)
                Text(
                    a.aliment?.nom ?: "?", Modifier.weight(1f),
                    if (nul) couleurDiscrete() else MaterialTheme.colors.onSurface, fontSize = 12.sp
                )
                Text(
                    "${formaterQuantite(a.quantite)} g", Modifier.width(72.dp), fontSize = 12.sp,
                    fontWeight = if (nul) FontWeight.Normal else FontWeight.Bold, textAlign = TextAlign.End
                )
            }
        }
        val energie = s.energie
        val besoin = s.besoinTotal
        val ecart = s.ecartEnergie
        if (energie != null && besoin != null && ecart != null && besoin > 0.0) Text(
            translate(
                "multiration.energieBilan", energie.toInt().toString(), besoin.toInt().toString(),
                "${if (ecart >= 0.0) "+" else ""}${formaterQuantite(100.0 * ecart / besoin)}"
            ),
            Modifier.padding(top = 7.dp),
            fontSize = 12.sp
        )
        if (s.seuilsManques.isNotEmpty()) Text(
            translate("multiration.seuilsNonRespectes", s.seuilsManques.joinToString()), fontSize = 12.sp,
            color = VetNutriColors.HorsLimites
        )
        if (s.seuilsNonRenseignes.isNotEmpty()) Text(
            translate("multiration.echecsDonnees", s.seuilsNonRenseignes.joinToString()), fontSize = 12.sp,
            color = VetNutriColors.Avertissement
        )
        if (s.message.isNotEmpty()) TexteGris(s.message)
    }
}
