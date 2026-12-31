package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.NutrientResolver
import fr.vetbrain.vetnutri_mp.ExcelPlatform.saveCsvFileForExport
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.Csv
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.NutrientComparison
import fr.vetbrain.vetnutri_mp.ViewModel.CrossConsultationAnalysisViewModel.NutrientStat
import kotlin.math.abs
import kotlinx.coroutines.launch

/** Écart relatif (%) des moyennes au-delà duquel il est mis en avant. */
private const val ECART_NOTABLE = 10.0

/** Nutriment comparé, avec son nom traduit et son unité. */
private class LigneStatistique(val comparaison: NutrientComparison) {
    private val nutriment = NutrientResolver.AllNutrientResolver(comparaison.label)
    val nom: String = nutriment?.let { nomTraduitNutriment(it) } ?: comparaison.label
    val unite: String = uniteLisible(nutriment?.unite ?: "")
    val index: String = Recherche.indexer(nom, comparaison.label)
}

/**
 * Statistiques des nutriments : rations actuelles et proposées côte à côte, écart relatif des
 * moyennes, recherche, export CSV.
 */
@Composable
internal fun StatistiquesNutriments(
    viewModel: CrossConsultationAnalysisViewModel,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val selection by viewModel.selectedIds.collectAsState()
    var requete by remember { mutableStateOf("") }
    val lignes = remember(selection) {
        viewModel.compareNutrientStats().map(::LigneStatistique).sortedBy { it.nom.lowercase() }
    }
    val visibles = remember(lignes, requete) {
        val mots = Recherche.mots(requete)
        lignes.filter { Recherche.correspond(mots, it.index) }
    }

    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            ChampRecherche(
                requete, { requete = it }, translate("crossConsultation.rechercherNutriment"), Modifier.weight(1f)
            )
            Spacer(Modifier.width(6.dp))
            BoutonExport(lignes)
        }
        Text(
            translate("crossConsultation.statsAide"), fontSize = 11.sp, color = couleurDiscrete(),
            modifier = Modifier.padding(bottom = 6.dp)
        )

        if (lignes.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    translate(
                        "auto.view.crossconsultationresultsview." +
                            "aucune_donnee_disponible_selectionnez_des_ration"
                    ),
                    color = couleurDiscrete(), style = MaterialTheme.typography.body2
                )
            }
            return@Column
        }

        if (!compact) EnTeteDuTableau()
        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            items(visibles, key = { it.comparaison.label }) { ligne ->
                if (compact) LigneCompacte(ligne) else LigneDuTableau(ligne)
                Divider(color = VetNutriColors.Filet, thickness = 0.5.dp)
            }
        }
    }
}

@Composable
private fun BoutonExport(lignes: List<LigneStatistique>) {
    val scope = rememberCoroutineScope()
    TextButton(
        onClick = { scope.launch { saveCsvFileForExport(csvDesStatistiques(lignes), "statistiques_nutriments.csv") } },
        enabled = lignes.isNotEmpty()
    ) {
        Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text(translate("auto.view.crossconsultationresultsview.exporter_statistiques_csv"), fontSize = 12.sp)
    }
}

@Composable
private fun EnTeteDuTableau() {
    Row(
        modifier = Modifier.fillMaxWidth()
            .background(VetNutriColors.Primary.copy(alpha = 0.08f), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
            .padding(vertical = 6.dp, horizontal = 8.dp)
    ) {
        EnTeteDeColonne(translate("nutrientComponents.columnNutrient"), 2.4f)
        EnTeteDeColonne(translate("crossConsultation.colActuelles"), 2.4f, couleurActuelle)
        EnTeteDeColonne(translate("crossConsultation.colProposees"), 2.4f, couleurProposee)
        EnTeteDeColonne(translate("crossConsultation.colEcart"), 1f, alignement = TextAlign.End)
    }
}

@Composable
private fun RowScope.EnTeteDeColonne(
    texte: String,
    poids: Float,
    couleur: Color = Color.Unspecified,
    alignement: TextAlign = TextAlign.Start
) {
    Text(
        texte, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = couleur, textAlign = alignement,
        modifier = Modifier.weight(poids)
    )
}

@Composable
private fun LigneDuTableau(ligne: LigneStatistique) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(2.4f)) {
            Text(ligne.nom, fontSize = 12.sp, maxLines = 2)
            if (ligne.unite.isNotBlank()) Text(ligne.unite, fontSize = 10.sp, color = couleurDiscrete())
        }
        CelluleStatistique(ligne.comparaison.actual, Modifier.weight(2.4f))
        CelluleStatistique(ligne.comparaison.proposed, Modifier.weight(2.4f))
        TexteEcart(ligne.comparaison.ecartPourcent, Modifier.weight(1f))
    }
}

/** Sur téléphone : les deux groupes l'un sous l'autre, repérés par leur couleur. */
@Composable
private fun LigneCompacte(ligne: LigneStatistique) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (ligne.unite.isBlank()) ligne.nom else "${ligne.nom} (${ligne.unite})",
                fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f)
            )
            TexteEcart(ligne.comparaison.ecartPourcent)
        }
        listOf(
            couleurActuelle to ligne.comparaison.actual,
            couleurProposee to ligne.comparaison.proposed
        ).forEach { (couleur, statistiques) ->
            Row {
                Box(Modifier.padding(top = 4.dp).size(8.dp).background(couleur, RoundedCornerShape(2.dp)))
                Spacer(Modifier.width(6.dp))
                CelluleStatistique(statistiques, Modifier.weight(1f))
            }
        }
    }
}

/** « moyenne ± ET (n) » puis « médiane · min–max » sur une seconde ligne. */
@Composable
private fun CelluleStatistique(s: NutrientStat?, modifier: Modifier) {
    Column(modifier) {
        if (s == null) {
            Text("—", fontSize = 12.sp, color = couleurDiscrete())
            return@Column
        }
        Text("${formaterStatistique(s.mean)} ± ${formaterStatistique(s.stdDev)}  (n=${s.count})", fontSize = 12.sp)
        Text(
            translate(
                "crossConsultation.medianeMinMax",
                formaterStatistique(s.median), formaterStatistique(s.min), formaterStatistique(s.max)
            ),
            fontSize = 10.sp, color = couleurDiscrete()
        )
    }
}

/**
 * Écart des moyennes, sans rouge ni vert : une baisse peut être l'objectif (phosphore d'un
 * insuffisant rénal…).
 */
@Composable
private fun TexteEcart(ecart: Double?, modifier: Modifier = Modifier) {
    val notable = ecart != null && abs(ecart) > ECART_NOTABLE
    Text(
        ecart?.let { (if (it > 0) "+" else "") + pourcent(nombreCourt(it, 0)) } ?: "—",
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        color = if (notable) VetNutriColors.PrimaryVariant else couleurDiscrete(),
        textAlign = TextAlign.End,
        modifier = modifier
    )
}

/** Deux décimales sous 10, une au-delà. */
internal fun formaterStatistique(v: Double): String = nombreCourt(v, if (v < 10.0) 2 else 1)

/** Colonnes de l'export pour un groupe de rations. */
private val COLONNES_STATISTIQUES: List<Pair<String, (NutrientStat) -> Any>> = listOf(
    "n" to { it.count },
    "moyenne" to { it.mean },
    "ecart_type" to { it.stdDev },
    "mediane" to { it.median },
    "min" to { it.min },
    "max" to { it.max }
)

/** Une ligne par nutriment, valeurs non arrondies ; cellules vides pour un groupe sans valeur. */
private fun csvDesStatistiques(lignes: List<LigneStatistique>): String {
    fun colonnes(prefixe: String) = COLONNES_STATISTIQUES.map { (nom, _) -> "${prefixe}_$nom" }
    fun cellules(s: NutrientStat?) = COLONNES_STATISTIQUES.map { (_, lire) -> s?.let(lire)?.toString().orEmpty() }
    val entete =
        listOf("nutriment", "unite") + colonnes("actuelles") + colonnes("proposees") + "ecart_moyennes_pourcent"
    return buildString {
        appendLine(entete.joinToString(";"))
        lignes.forEach { l ->
            val ligne = listOf(l.nom, l.unite) + cellules(l.comparaison.actual) + cellules(l.comparaison.proposed) +
                l.comparaison.ecartPourcent?.toString().orEmpty()
            appendLine(ligne.joinToString(";") { Csv.champ(it) })
        }
    }
}
