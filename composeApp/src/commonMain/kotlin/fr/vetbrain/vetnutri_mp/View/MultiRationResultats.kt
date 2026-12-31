package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.Bandeau
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.ResultatExploration
import fr.vetbrain.vetnutri_mp.Data.SyntheseCombinaison
import fr.vetbrain.vetnutri_mp.Data.SyntheseExploration
import fr.vetbrain.vetnutri_mp.Data.formaterQuantite
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.ExcelPlatform.saveCsvFileForExport
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.ViewModel.MultiRationViewModel
import kotlinx.coroutines.launch

/** Messages, chiffres clés, puis carte, combinaisons et courbes en onglets ; mode d'emploi avant tout calcul. */
@Composable
internal fun PanneauResultats(viewModel: MultiRationViewModel, modifier: Modifier) {
    val resultat by viewModel.resultat.collectAsState()
    var onglet by remember { mutableStateOf(0) }

    BoxWithConstraints(modifier) {
        val etroit = maxWidth < AppSizes.breakpointCompact
        val carteEtDetail = maxWidth >= LARGEUR_DETAIL + 480.dp && onglet == 0
        val r = resultat
        if (r == null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Bandeaux(viewModel, avecResultat = false)
                EtatInitial()
            }
            return@BoxWithConstraints
        }

        // Téléphone : une seule colonne qui défile ; sinon seul le contenu de l'onglet défile
        val defilement = if (etroit) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(Modifier.fillMaxSize().then(defilement)) {
            Bandeaux(viewModel, avecResultat = true)
            EnteteResultats(viewModel, r)
            OngletsMultiration(
                titres = listOf("carte", "combinaisons", "courbes").map { translate("multiration.resultats.$it") },
                choisi = onglet,
                onChoisir = { onglet = it },
                fond = MaterialTheme.colors.background,
                largeurMinimale = 120.dp
            )
            Divider()
            when {
                etroit -> Column(Modifier.padding(top = 8.dp)) {
                    ContenuOnglet(viewModel, r, onglet) { onglet = 0 }
                }
                carteEtDetail -> CarteEtDetail(viewModel, Modifier.weight(1f).fillMaxWidth())
                else -> Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 8.dp)
                ) { ContenuOnglet(viewModel, r, onglet) { onglet = 0 } }
            }
        }
    }
}

/** Contenu de l'[onglet] sur une colonne ; [onVoirCarte] revient à la carte, limitée à une combinaison. */
@Composable
private fun ContenuOnglet(
    viewModel: MultiRationViewModel,
    r: ResultatExploration,
    onglet: Int,
    onVoirCarte: () -> Unit
) {
    when (onglet) {
        0 -> CarteExploration(viewModel)
        1 -> OngletCombinaisons(viewModel) { combinaison ->
            viewModel.filtrerCombinaison(combinaison)
            onVoirCarte()
        }
        else -> CourbesMultiration(r)
    }
}

/** Calcul en cours, erreur, message, et rappel quand la configuration n'est plus celle du résultat affiché. */
@Composable
private fun Bandeaux(viewModel: MultiRationViewModel, avecResultat: Boolean) {
    val p by viewModel.parametres.collectAsState()
    val parametresDuResultat by viewModel.parametresDuResultat.collectAsState()
    val erreur by viewModel.erreur.collectAsState()
    val message by viewModel.message.collectAsState()
    val progression by viewModel.progression.collectAsState()

    // La configuration, qui montre aussi la progression, est dans un autre onglet sur petit écran
    progression?.let { enCours ->
        CarteFilet(modifier = Modifier.padding(vertical = 4.dp)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(translate("multiration.calculEnCours"), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                BarreProgressionCalcul(enCours, viewModel::annulerCalcul)
            }
        }
    }
    erreur?.let {
        Bandeau(it, MaterialTheme.colors.error, Icons.Default.Warning, onClose = viewModel::effacerErreur)
    }
    message?.let {
        Bandeau(it, VetNutriColors.Conforme, Icons.Default.CheckCircle, onClose = viewModel::effacerMessage)
    }
    if (avecResultat && parametresDuResultat != null && parametresDuResultat != p) Bandeau(
        translate("multiration.parametresModifies"), VetNutriColors.Avertissement, Icons.Default.Warning,
        action = translate("multiration.recalculer") to viewModel::lancerCalcul,
        actionActive = progression == null && problemesDuCalcul(viewModel, p).isEmpty()
    )
}

/** Premier affichage, avant tout calcul : les trois étapes. */
@Composable
private fun EtatInitial() = CarteFilet(modifier = Modifier.padding(vertical = 8.dp)) {
    Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.GridOn, contentDescription = null, Modifier.size(32.dp), VetNutriColors.Primary)
            Spacer(Modifier.width(12.dp))
            Text(translate("multiration.vide.titre"), style = MaterialTheme.typography.h6)
        }
        (1..3).forEach { etape ->
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(VetNutriColors.Primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "$etape", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = VetNutriColors.PrimaryVariant
                    )
                }
                Text(
                    translate("multiration.vide.etape$etape"), Modifier.padding(start = 12.dp, top = 3.dp),
                    fontSize = 13.sp
                )
            }
        }
    }
}

/** Indicateurs clés du résultat et exports. */
@Composable
private fun EnteteResultats(viewModel: MultiRationViewModel, r: ResultatExploration) {
    val synthese by viewModel.synthese.collectAsState()
    val scope = rememberCoroutineScope()
    fun verdict(reussites: Int) = if (reussites > 0) VetNutriColors.Conforme else VetNutriColors.HorsLimites

    FlowRow(Modifier.padding(vertical = 6.dp), mainAxisSpacing = 8.dp, crossAxisSpacing = 8.dp) {
        val total = r.scenarios.size
        Indicateur(translate("multiration.kpi.scenarios"), formaterEntier(total.toLong()), null)
        Indicateur(
            translate("multiration.kpi.conformes"),
            formaterEntier(synthese.scenariosConformes.toLong()),
            partEnPourcent(synthese.scenariosConformes, total),
            verdict(synthese.scenariosConformes)
        )
        Indicateur(
            translate("multiration.kpi.cases"),
            "${synthese.casesEquilibrables} / ${synthese.cases}",
            partEnPourcent(synthese.casesEquilibrables, synthese.cases),
            verdict(synthese.casesEquilibrables)
        )
        synthese.combinaisons.firstOrNull()?.let { meilleure ->
            Indicateur(
                translate("multiration.kpi.meilleure"),
                "${meilleure.casesConformes} / ${meilleure.cases}",
                translate("multiration.kpi.meilleureDetail", meilleure.combinaison.toString())
            )
        }
    }
    val ignores = r.configuration.besoinsIgnores
    if (ignores.isNotEmpty()) {
        val noms = ignores.joinToString { label ->
            NutrientResolver.AllNutrientResolver(label)?.let { nomTraduitNutriment(it) } ?: label
        }
        Aide(translate("multiration.besoinsIgnores", noms))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        PetitBouton(translate("multiration.exporterScenarios"), Icons.Default.FileDownload) {
            scope.launch { saveCsvFileForExport(viewModel.csvScenarios(), "exploration-scenarios.csv") }
        }
        PetitBouton(translate("multiration.exporterCarte"), Icons.Default.FileDownload) {
            scope.launch { saveCsvFileForExport(viewModel.csvCases(), "exploration-carte.csv") }
        }
    }
}

/** Seuils les plus manqués, puis classement des combinaisons d'aliments. */
@Composable
private fun OngletCombinaisons(viewModel: MultiRationViewModel, onVoirSurCarte: (Int) -> Unit) {
    val synthese by viewModel.synthese.collectAsState()
    var conformesSeulement by remember { mutableStateOf(false) }
    val combinaisons = remember(synthese, conformesSeulement) {
        synthese.combinaisons.filter { !conformesSeulement || it.casesConformes > 0 }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (synthese.seuilsFrequents.isNotEmpty()) SeuilsFrequents(synthese)
        TitreSection(translate("multiration.combinaisons.titre")) {
            PuceFiltre(
                translate("multiration.combinaisons.conformesSeulement"), conformesSeulement,
                onClick = { conformesSeulement = !conformesSeulement }
            )
        }
        Aide(translate("multiration.combinaisons.aide"))
        if (combinaisons.isEmpty()) TexteGris(translate("multiration.combinaisons.aucune"))
        ListeParPages(combinaisons, cle = synthese) { i, c -> CarteCombinaison(i + 1, c, onVoirSurCarte) }
    }
}

/** Une combinaison : aliments, part des cases conformes, poids et K possibles, seuils qui la limitent. */
@Composable
private fun CarteCombinaison(rang: Int, c: SyntheseCombinaison, onVoirSurCarte: (Int) -> Unit) = CarteFilet {
    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top) {
        Text(
            "$rang", Modifier.width(32.dp), couleurDiscrete(), fontSize = 16.sp, fontWeight = FontWeight.Bold
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            FlowRow(mainAxisSpacing = 4.dp, crossAxisSpacing = 4.dp) {
                c.aliments.forEachIndexed { i, nom ->
                    if (i > 0) Signe("+")
                    Text(
                        nom,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .background(MaterialTheme.colors.onSurface.copy(alpha = 0.05f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
            CouvertureDesCases(c)
            if (c.poidsConformes.isNotEmpty()) TexteGris(
                translate("multiration.combinaisons.plages", plage(c.poidsConformes), plage(c.kConformes)),
                taille = 11.sp
            )
            if (c.casesSousReserve > 0) Text(
                translate("multiration.combinaisons.sousReserve", c.casesSousReserve.toString()),
                fontSize = 11.sp, color = VetNutriColors.Avertissement
            )
            if (c.seuilsLimitants.isNotEmpty() && c.casesConformes < c.cases) {
                val seuils = c.seuilsLimitants.joinToString { (seuil, cases) -> "$seuil ($cases)" }
                Text(
                    translate("multiration.combinaisons.limitee", seuils), fontSize = 11.sp,
                    color = VetNutriColors.HorsLimites
                )
            }
        }
        PetitBouton(translate("multiration.combinaisons.voirCarte"), Icons.Default.GridOn) {
            onVoirSurCarte(c.combinaison)
        }
    }
}

/** Barre et part des cases où la combinaison respecte tous les seuils. */
@Composable
private fun CouvertureDesCases(c: SyntheseCombinaison) = Row(verticalAlignment = Alignment.CenterVertically) {
    val couleur = when (c.casesConformes) {
        0 -> VetNutriColors.HorsLimites
        c.cases -> VetNutriColors.Conforme
        else -> VetNutriColors.Primary
    }
    LinearProgressIndicator(
        progress = c.tauxConformite.toFloat(),
        color = couleur,
        backgroundColor = couleur.copy(alpha = 0.15f),
        modifier = Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp))
    )
    Spacer(Modifier.width(8.dp))
    Text(
        translate(
            "multiration.combinaisons.couverture", c.casesConformes.toString(), c.cases.toString(),
            partEnPourcent(c.casesConformes, c.cases) ?: pourcent(0)
        ),
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    )
}

/** Seuils qui font le plus souvent échouer les rations : ce qu'il faut corriger en priorité. */
@Composable
private fun SeuilsFrequents(synthese: SyntheseExploration) = CarteFilet {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TitreSection(translate("multiration.seuilsFrequents.titre"))
        val total = synthese.scenariosNonConformes
        Aide(translate("multiration.seuilsFrequents.aide", formaterEntier(total.toLong())))
        val max = synthese.seuilsFrequents.first().scenarios.coerceAtLeast(1)
        synthese.seuilsFrequents.take(8).forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.seuil, Modifier.width(170.dp), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Box(Modifier.weight(1f).height(10.dp)) {
                    Box(
                        Modifier.fillMaxHeight().fillMaxWidth(s.scenarios.toFloat() / max)
                            .clip(RoundedCornerShape(3.dp)).background(VetNutriColors.HorsLimites.copy(alpha = 0.75f))
                    )
                }
                Text(
                    "${s.scenarios} (${partEnPourcent(s.scenarios, total) ?: pourcent(0)})", Modifier.width(90.dp),
                    couleurDiscrete(), fontSize = 11.sp, textAlign = TextAlign.End
                )
            }
        }
    }
}

/** « 5–30 », ou la seule valeur ; [valeurs] triées. */
private fun plage(valeurs: List<Double>): String {
    if (valeurs.isEmpty()) return "—"
    return setOf(valeurs.first(), valeurs.last()).joinToString("–", transform = ::formaterQuantite)
}
