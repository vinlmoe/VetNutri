package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BasicNumberTextField
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.EntreesPrevision
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.Intervalle
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ModePrevision
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.PropositionRation
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ReglagesPrevisionPoids
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.ResultatPrevision
import fr.vetbrain.vetnutri_mp.Data.PoidsChien.SemainesAtteinte
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.GraphFormattingUtils
import fr.vetbrain.vetnutri_mp.Utils.enTexte
import fr.vetbrain.vetnutri_mp.ViewModel.EtatPrevision
import fr.vetbrain.vetnutri_mp.ViewModel.PrevisionPoidsViewModel
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.plus

private val couleurAvertissement = Color(0xFFE65100)

/** Poids (kg) à une décimale. */
internal fun poidsPrevu(v: Double): String = GraphFormattingUtils.formatDecimal(v, 1)

/** Énergie (kcal) sans décimale. */
internal fun energiePrevue(v: Double): String = GraphFormattingUtils.formatDecimal(v, 0)

/** Date du [jour] du suivi. */
private fun EntreesPrevision.dateDuJour(jour: Int): String = (debut + DatePeriod(days = jour)).enTexte()

/**
 * Prévision du poids du chien adulte (modèle chien-v2), sous la courbe de poids : bouton
 * d'activation et de réglage, puis, module actif, bande de prévision, besoin apparent, ration
 * proposée (jamais appliquée) et niveaux de déficit. En mode silencieux, les calculs sont faits et
 * journalisés sans être montrés.
 */
@Composable
fun PrevisionPoidsChienView(
    viewModel: PrevisionPoidsViewModel,
    animal: AnimalEv?,
    onEnregistrerConsultation: (ConsultationEv) -> Unit,
    modifier: Modifier = Modifier
) {
    if (animal == null || animal.estTroupeau || animal.getEspece() != Espece.CHIEN) return
    val reglages by viewModel.reglages.collectAsState()
    val etat by viewModel.etat.collectAsState()
    val semaines by viewModel.semainesCible.collectAsState()
    var dialogueReglages by remember { mutableStateOf(false) }
    var dialogueRations by remember { mutableStateOf(false) }

    LaunchedEffect(animal, reglages, semaines) { viewModel.calculer(animal) }

    if (dialogueReglages) DialogueReglagesPrevision(reglages, onDismiss = { dialogueReglages = false }) {
        viewModel.modifierReglages(it)
        dialogueReglages = false
    }
    if (dialogueRations) DialogueRationsSuivi(animal, onDismiss = { dialogueRations = false }) { c, selection ->
        onEnregistrerConsultation(c.copy(selectionPrevisionPoids = selection))
    }

    Card(modifier = modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
        Column(
            modifier = Modifier.padding(AppSizes.paddingMedium),
            verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = translate("prevision.title"),
                    style = MaterialTheme.typography.h6,
                    color = VetNutriColors.Primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                if (reglages.afficher) TextButton(onClick = { dialogueRations = true }) {
                    Text(translate("prevision.rations.button"))
                }
                OutlinedButton(onClick = { dialogueReglages = true }) {
                    Icon(Icons.Default.Settings, contentDescription = null)
                    Spacer(Modifier.width(AppSizes.paddingSmall))
                    Text(translate(if (reglages.calculer) "prevision.settings" else "prevision.enable"))
                }
            }
            when {
                !reglages.calculer -> NotePrevision(translate("prevision.off"))
                !reglages.afficher -> NotePrevision(translate("prevision.silent"))
                else -> {
                    Text(
                        text = translate("prevision.experimental"),
                        style = MaterialTheme.typography.caption,
                        fontWeight = FontWeight.Bold,
                        color = VetNutriColors.HorsLimites
                    )
                    ContenuPrevision(etat, reglages, semaines, onSemaines = viewModel::choisirSemainesCible)
                }
            }
        }
    }
}

/** Petite précision sous un titre ou un chiffre. */
@Composable
internal fun NotePrevision(texte: String) = Text(texte, style = MaterialTheme.typography.caption)

/** Phrase du résultat ; [alerte] : en rouge. */
@Composable
private fun Phrase(texte: String, alerte: Boolean = false) = Text(
    text = texte,
    style = MaterialTheme.typography.body2,
    color = if (alerte) VetNutriColors.HorsLimites else Color.Unspecified
)

/** Calcul en cours, refus et ses motifs, erreur, ou résultat. */
@Composable
private fun ContenuPrevision(
    etat: EtatPrevision,
    reglages: ReglagesPrevisionPoids,
    semaines: Int,
    onSemaines: (Int) -> Unit
) = when (etat) {
    EtatPrevision.Inactif -> Unit
    EtatPrevision.Calcul -> Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(AppSizes.paddingSmall))
        Phrase(translate("prevision.computing"))
    }
    is EtatPrevision.Erreur ->
        Text(translate("prevision.error", etat.message), color = VetNutriColors.HorsLimites)
    is EtatPrevision.Refus -> Column {
        Text(translate("prevision.refused"), fontWeight = FontWeight.Bold, color = VetNutriColors.HorsLimites)
        etat.preparation.motifs.forEach { Phrase("• " + translate("prevision.refus.${it.name}")) }
        if (etat.preparation.detail.isNotBlank()) NotePrevision(etat.preparation.detail)
    }
    is EtatPrevision.Resultat -> ResultatPrevisionView(etat.resultat, reglages, semaines, onSemaines)
}

/** Avertissements, ration en cours, graphique, besoin apparent, objectif, proposition et niveaux de déficit. */
@Composable
private fun ResultatPrevisionView(
    r: ResultatPrevision,
    reglages: ReglagesPrevisionPoids,
    semaines: Int,
    onSemaines: (Int) -> Unit
) {
    val e = r.entrees
    val perte = e.mode == ModePrevision.PERTE_DE_POIDS
    var montrerProposition by remember(r) { mutableStateOf(false) }
    r.avertissements.forEach {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, contentDescription = null, Modifier.size(16.dp), tint = couleurAvertissement)
            Spacer(Modifier.width(4.dp))
            NotePrevision(translate("prevision.warning.${it.name}"))
        }
    }
    Phrase(
        translate(
            if (perte) "prevision.mode.loss" else "prevision.mode.maintenance",
            e.debut.enTexte(), poidsPrevu(e.chien.poidsInitial), poidsPrevu(e.poidsVise)
        )
    )
    Text(
        text = translate(
            "prevision.currentRation",
            e.dateDuJour(e.jourConsultation),
            e.nomsRationsFutures.ifBlank { "—" },
            energiePrevue(e.rations.last().kcalParJour)
        ),
        style = MaterialTheme.typography.body2,
        fontWeight = FontWeight.Bold
    )
    GraphiquePrevision(r, montrerProposition)
    BesoinApparent(r)
    r.peseesHorsIntervalle.forEach {
        Phrase(translate("prevision.observance", e.dateDuJour(it.jour), poidsPrevu(it.poids)), alerte = true)
    }
    if (perte) ObjectifDePerte(r.atteinte, semaines, onSemaines)

    // Une proposition au clinicien, jamais appliquée
    BoutonPrincipal(translate("prevision.propose")) { montrerProposition = true }
    if (montrerProposition) {
        when {
            r.estimationDesactivee != null || r.peseesUtilisees.isEmpty() ->
                Phrase(translate("prevision.propose.noWeighing"))
            r.proposition != null -> RationProposee(r.proposition, e, reglages.plancherKcalParKgMetabolique)
        }
        r.proposition?.controleImpossible?.let {
            Phrase(translate("prevision.propose.nonControle", it), alerte = true)
        }
    }
    TableauDeficits(r)
}

/** Besoin énergétique que le poids observé laisse supposer, ou pourquoi il n'est pas estimé. */
@Composable
private fun BesoinApparent(r: ResultatPrevision) =
    Card(backgroundColor = VetNutriColors.Primary.copy(alpha = 0.08f), elevation = 0.dp) {
        Column(Modifier.padding(AppSizes.paddingSmall).fillMaxWidth()) {
            Text(translate("prevision.need.title"), fontWeight = FontWeight.Bold)
            if (r.estimationDesactivee != null) {
                Phrase(translate("prevision.need.disabled", r.estimationDesactivee), alerte = true)
            } else {
                val besoin = with(r.besoinApparent) { listOf(moyenne, bas, haut).map { energiePrevue(it) } }
                Phrase(
                    translate("prevision.need.value", *besoin.toTypedArray(), r.peseesUtilisees.size.toString())
                )
                if (r.peseesUtilisees.isEmpty()) NotePrevision(translate("prevision.need.priorOnly"))
            }
            NotePrevision(translate("prevision.need.note"))
        }
    }

/** Délai visé, en [semaines], et celui dans lequel le poids visé serait atteint avec la ration en cours. */
@Composable
private fun ObjectifDePerte(atteinte: SemainesAtteinte?, semaines: Int, onSemaines: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Phrase(translate("prevision.targetWeeks"))
        Spacer(Modifier.width(AppSizes.paddingSmall))
        var texte by remember(semaines) { mutableStateOf(semaines.toString()) }
        BasicNumberTextField(
            value = texte,
            onValueChange = {
                texte = it
                it.toIntOrNull()?.let(onSemaines)
            },
            modifier = Modifier.width(80.dp),
            allowDecimals = false
        )
    }
    if (atteinte != null) Phrase(
        when {
            atteinte.auPlusTot == null -> translate("prevision.reach.beyond")
            atteinte.auPlusTard == null -> translate("prevision.reach.from", atteinte.auPlusTot.toString())
            else -> translate("prevision.reach.between", atteinte.auPlusTot.toString(), atteinte.auPlusTard.toString())
        }
    )
}

/** Ration proposée, ou ce qui l'empêche : sous le [plancher] (kcal/kg de poids métabolique), carences. */
@Composable
private fun RationProposee(p: PropositionRation, e: EntreesPrevision, plancher: Double) = Column {
    if (p.bloquee) {
        Text(
            text = translate("prevision.propose.blocked", energiePrevue(p.kcalParJour)),
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.HorsLimites
        )
        if (p.sousPlancher) Phrase(
            translate("prevision.propose.floor", energiePrevue(p.plancherKcal), energiePrevue(plancher)), alerte = true
        )
        if (p.carences.isNotEmpty())
            Phrase(translate("prevision.propose.deficits", p.carences.joinToString(", ")), alerte = true)
        if (e.mode == ModePrevision.PERTE_DE_POIDS) Phrase(translate("prevision.propose.lengthen"))
    } else {
        Text(
            text = translate(
                "prevision.propose.value",
                energiePrevue(p.kcalParJour), e.dateDuJour(p.jourDebut),
                poidsPrevu(p.poidsCible), e.dateDuJour(p.jourCible)
            ),
            fontWeight = FontWeight.Bold
        )
        NotePrevision(translate("prevision.propose.validate"))
    }
}

/** Tableau des niveaux de déficit (choix initial), chien de besoin de population. */
@Composable
private fun TableauDeficits(r: ResultatPrevision) {
    fun poids(iv: Intervalle) = "${poidsPrevu(iv.moyenne)} [${poidsPrevu(iv.bas)}–${poidsPrevu(iv.haut)}]"

    @Composable
    fun ligne(cellules: List<String>, graisse: FontWeight? = null) = Row(Modifier.fillMaxWidth()) {
        cellules.forEach {
            Text(it, Modifier.weight(1f), style = MaterialTheme.typography.caption, fontWeight = graisse)
        }
    }

    Text(translate("prevision.deficits.title"), fontWeight = FontWeight.Bold)
    NotePrevision(
        r.entrees.besoinSansDeficit?.let { translate("prevision.deficits.note", energiePrevue(it)) }
            ?: translate("prevision.deficits.noteEi0")
    )
    ligne(
        listOf(
            translate("prevision.deficits.share"), translate("unite.kcalParJour"), translate("prevision.deficits.loss"),
            "S12", "S26", "S52"
        ),
        FontWeight.Bold
    )
    r.niveauxDeficit.forEach { niveau ->
        ligne(
            listOf(
                energiePrevue(niveau.fractionBesoin * 100),
                energiePrevue(niveau.kcalParJour),
                GraphFormattingUtils.formatDecimal(niveau.perteSemaines1a4, 2),
                poids(niveau.poidsSemaine12),
                poids(niveau.poidsSemaine26),
                poids(niveau.poidsSemaine52)
            )
        )
    }
}
