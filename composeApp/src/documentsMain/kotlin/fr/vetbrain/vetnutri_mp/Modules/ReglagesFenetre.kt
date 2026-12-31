package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Slider
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BasicAppTextField
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.LigneACocher
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.cle
import kotlin.math.roundToInt
import kotlinx.datetime.LocalDate

/** Quel graphique, de quelle ration, de quels nutriments, et sa largeur. */
@Composable
internal fun ReglagesFigure(etat: EtatChoix, viewModel: ChoixModulesViewModel) = Reglages {
    val c = etat.contenu
    DropdownField(
        label = translate("documents.fenetre.onglet.figure"), selectedValue = etat.figure,
        options = c?.figures.orEmpty(), onValueChange = viewModel::choisirFigure,
        valueToString = { it.libelle }, modifier = Modifier.width(270.dp)
    )
    if (etat.figure == NomFigure.EVOLUTION) {
        ChoixDesValeurs(
            translate("documents.fenetre.suivie"), c?.suivies.orEmpty().map { ValeurProposee(it.cle, it.description) },
            listOfNotNull(etat.suivie), 1
        ) { viewModel.choisirSuivie(it.last()) }
    }
    if (etat.figure.parRation) {
        ChoixDesValeurs(
            translate("documents.fenetre.nutriments"), c?.nutriments.orEmpty(), etat.nutriments, Int.MAX_VALUE,
            translate("documents.fenetre.principaux"), viewModel::choisirNutriments
        )
        ChoixRation(etat, viewModel)
    }
    if (etat.figure == NomFigure.POIDS && c != null) AjoutsPoids(etat, c, viewModel)
    Largeur(etat, viewModel)
}

/** Courbes de croissance, et cône de perte ou de prise de poids. */
@Composable
private fun AjoutsPoids(etat: EtatChoix, c: ContenuDossier, viewModel: ChoixModulesViewModel) {
    val poids = etat.poids
    if (c.courbes.isNotEmpty()) {
        LigneACocher(
            translate("documents.fenetre.poids.croissance"), poids.croissance,
            { viewModel.reglerPoids(poids.copy(croissance = it)) }
        )
        if (poids.croissance) {
            val automatique = remember(c) { c.dossier.courbeAutomatique }
            DropdownField(
                label = translate("documents.fenetre.poids.courbe"), selectedValue = poids.courbe.orEmpty(),
                options = listOf("") + c.courbes.map { it.cle },
                onValueChange = { viewModel.reglerPoids(poids.copy(courbe = it.ifEmpty { null })) },
                valueToString = { cle ->
                    if (cle.isEmpty()) translate(
                        "documents.fenetre.poids.automatique", automatique?.let { translate(it.description) }.orEmpty()
                    )
                    else c.courbes.firstOrNull { it.cle == cle }?.let { translate(it.description) }.orEmpty()
                },
                modifier = Modifier.width(250.dp)
            )
        }
    }
    LigneACocher(
        translate("documents.fenetre.poids.cone"), poids.cone, { viewModel.reglerPoids(poids.copy(cone = it)) }
    )
    if (!poids.cone) return
    val plusGrand = c.dossier.pesees.maxOf { it.poids }
    fun nommer(p: Pesee?) =
        p?.let { "${dateCourte(it.date)}, ${avecUnite(poidsLisible(it.poids, plusGrand), "kg")}" }.orEmpty()
    DropdownField(
        label = translate("documents.fenetre.poids.depart"), selectedValue = poids.depart?.toString().orEmpty(),
        options = listOf("") + c.dossier.pesees.map { it.date.toString() },
        onValueChange = { viewModel.reglerPoids(poids.copy(depart = if (it.isEmpty()) null else LocalDate.parse(it))) },
        valueToString = { date ->
            if (date.isEmpty()) translate(
                "documents.fenetre.poids.departAutomatique", nommer(c.dossier.departDuCone(null))
            )
            else nommer(c.dossier.departDuCone(LocalDate.parse(date)))
        },
        modifier = Modifier.width(270.dp)
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val style = MaterialTheme.typography.body2
        Text(translate("documents.fenetre.poids.de"), style = style)
        ChampNombre(poids.min, Unit) { v -> v?.let { viewModel.reglerPoids(poids.copy(min = it)) } }
        Text(translate("documents.fenetre.poids.a"), style = style)
        ChampNombre(poids.max, Unit) { v -> v?.let { viewModel.reglerPoids(poids.copy(max = it)) } }
        Text(translate("documents.fenetre.poids.parSemaine"), style = style)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        val ideal = c.dossier.consultation.idealWeight?.takeIf { it > 0 }
        Text(translate("documents.fenetre.poids.objectif"), style = MaterialTheme.typography.body2)
        // Vide : le cône s'arrête au bout de six mois
        val objectif = if (poids.sansObjectif) null else poids.objectif ?: ideal
        ChampNombre(objectif, c.dossier.consultation.uuid, translate("documents.fenetre.poids.aucun")) { v ->
            viewModel.reglerPoids(poids.copy(objectif = v?.takeIf { it != ideal }, sansObjectif = v == null))
        }
        Text("kg", style = MaterialTheme.typography.body2)
    }
}

/** Largeur de la figure dans le document. */
@Composable
internal fun Largeur(etat: EtatChoix, viewModel: ChoixModulesViewModel) {
    val valeur = avecUnite(nombre(etat.largeur, 1, zeros = false), "cm")
    Column(Modifier.width(220.dp)) {
        Text(translate("documents.fenetre.largeur", valeur), style = MaterialTheme.typography.caption)
        Slider(
            etat.largeur.toFloat(), { viewModel.choisirLargeur((it * 2).roundToInt() / 2.0) },
            valueRange = 6f..viewModel.largeurMax.toFloat(),
            modifier = Modifier.height(24.dp)
        )
    }
}

/** La première ration est la principale. Un seul choix possible : rien à montrer. */
@Composable
internal fun ChoixRation(etat: EtatChoix, viewModel: ChoixModulesViewModel) {
    val rations = etat.contenu?.dossier?.rations.orEmpty()
    if (rations.size < 2) return
    DropdownField(
        label = translate("documents.fenetre.ration"), selectedValue = etat.ration, options = rations.indices.toList(),
        onValueChange = viewModel::choisirRation,
        valueToString = { rations.getOrNull(it)?.name?.ifBlank { null } ?: translate("commun.sansNom") },
        modifier = Modifier.width(220.dp)
    )
}

/** Valeur à insérer, parmi celles de la consultation. */
@Composable
internal fun ChoixValeur(etat: EtatChoix, viewModel: ChoixModulesViewModel, modifier: Modifier) {
    val valeurs = remember(etat.contenu, etat.rechercheValeur, etat.ration) { etat.valeursProposees }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Reglages {
            BasicAppTextField(
                value = etat.rechercheValeur, onValueChange = viewModel::chercherValeur,
                placeholder = translate("documents.fenetre.chercherValeur"),
                leadingIcon = Icons.Default.Search, modifier = Modifier.width(300.dp)
            )
            ChoixRation(etat, viewModel)
        }
        Liste(valeurs, etat.valeur, { it.cle }, { viewModel.choisirValeur(it.cle) }, Modifier.weight(1f)) { v ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                @Composable
                fun cellule(texte: String, poids: FontWeight? = null) = Text(
                    texte, Modifier.weight(1f), style = MaterialTheme.typography.body2, fontWeight = poids,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                cellule(v.description)
                cellule(v.texte.orEmpty().surUneSeuleLigne(), FontWeight.Medium)
            }
        }
        // Un texte de plusieurs lignes se lit en entier avant d'être inséré
        (etat.apercu as? Apercu.Texte)?.takeIf { '\n' in it.texte || it.texte.length > 60 }?.let {
            Encadre(Modifier.heightIn(max = 180.dp)) {
                SelectionContainer(Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
                    Text(it.texte, style = MaterialTheme.typography.body2)
                }
            }
        }
    }
}
