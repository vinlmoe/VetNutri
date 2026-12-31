package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BasicAppTextField
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

private fun couleurDuGroupe(rang: Int): Color = PALETTE[rang % PALETTE.size]

/** Onglet des groupes : les rations à ranger, les valeurs comparées, et l'aperçu. */
@Composable
internal fun ChoixGroupes(etat: EtatChoix, viewModel: ChoixModulesViewModel, etroit: Boolean, modifier: Modifier) {
    val c = etat.comparaison
    var supprimer by remember { mutableStateOf(false) }
    ReglagesPuisApercu(etat, viewModel, etroit, modifier) {
        Reglages {
            if (etat.comparaisons.isNotEmpty()) {
                val nouvelle = translate("documents.fenetre.groupes.nouvelle")
                DropdownField(
                    label = translate("documents.fenetre.groupes.comparaison"), selectedValue = c.cle,
                    options = listOf("") + etat.comparaisons.map { it.cle },
                    onValueChange = viewModel::choisirComparaison,
                    valueToString = { cle -> etat.comparaisons.firstOrNull { it.cle == cle }?.nom ?: nouvelle },
                    modifier = Modifier.width(220.dp)
                )
            }
            BasicAppTextField(
                c.nom, viewModel::nommerComparaison, Modifier.width(230.dp),
                placeholder = translate("documents.groupes.titre")
            )
            if (c.cle.isNotEmpty()) BoutonSupprimer { supprimer = true }
            if (!etat.groupesEnTableau) Largeur(etat, viewModel)
        }
        if (etroit) {
            RationsARanger(etat, viewModel, Modifier.fillMaxWidth().height(230.dp))
            GroupesARemplir(c, etat.groupe, viewModel, Modifier.fillMaxWidth())
        } else Row(Modifier.height(210.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RationsARanger(etat, viewModel, Modifier.weight(1.2f))
            GroupesARemplir(c, etat.groupe, viewModel, Modifier.weight(1f).verticalScroll(rememberScrollState()))
        }
        val proposees = remember { viewModel.valeursComparables() }
        Reglages {
            ChoixDesValeurs(
                translate("documents.fenetre.groupes.valeurs"), proposees, etat.valeursGroupes, VALEURS_MAX,
                choisir = viewModel::choisirValeursGroupes
            )
            DropdownField(
                label = translate("documents.fenetre.groupes.expression"), selectedValue = etat.expression,
                options = EXPRESSIONS, onValueChange = viewModel::choisirExpression,
                valueToString = { translate("documents.fenetre.expression.${it.cle}") },
                modifier = Modifier.width(290.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                PuceFiltre(
                    translate("documents.fenetre.onglet.figure"), !etat.groupesEnTableau,
                    { viewModel.montrerEnTableau(false) }
                )
                PuceFiltre(
                    translate("documents.fenetre.onglet.tableau"), etat.groupesEnTableau,
                    { viewModel.montrerEnTableau(true) }
                )
            }
        }
    }
    ConfirmerSuppression(
        supprimer, translate("documents.fenetre.groupes.supprimer"),
        translate("documents.fenetre.groupes.supprimer.aide", c.nom),
        fermer = { supprimer = false }, supprimer = viewModel::oublierComparaison
    )
}

/** Groupes de la comparaison ; celui de rang [choisi] reçoit les rations. */
@Composable
private fun GroupesARemplir(
    c: Comparaison, choisi: Int, viewModel: ChoixModulesViewModel, modifier: Modifier
) = Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(translate("documents.fenetre.groupes.remplir"), style = MaterialTheme.typography.caption)
    c.groupes.forEachIndexed { i, g -> key(c.cle, i) { LigneGroupe(i, g, choisi == i, viewModel) } }
    if (c.groupes.size < GROUPES_MAX) Row(
        Modifier.fillMaxWidth().fondDuChoix(choisi == c.groupes.size)
            .clickable { viewModel.choisirGroupe(c.groupes.size) }.padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp),
            tint = VetNutriColors.PrimaryVariant
        )
        Text(
            translate("documents.fenetre.groupes.nouveau"), Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.body2
        )
    }
}

/** Façons d'exprimer un apport que propose la fenêtre. */
private val EXPRESSIONS = listOf(
    Expression.DENSITE, Expression.ENTRETIEN, Expression.JOUR, Expression.KG, Expression.KG_METABOLIQUE,
    Expression.MATIERE_SECHE
)

/** Un clic range la ration dans le groupe que l'on remplit ; sa couleur dit où elle est. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RationsARanger(etat: EtatChoix, viewModel: ChoixModulesViewModel, modifier: Modifier) {
    val proposees = remember(etat.rations, etat.tousLesTrouves, etat.animal, etat.trouves, etat.rechercheRation) {
        etat.rationsProposees
    }
    val ou = etat.comparaison.groupes.flatMapIndexed { i, g -> g.rations.map { it to i } }.toMap()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PuceFiltre(
                translate("documents.fenetre.groupes.deLAnimal"), !etat.tousLesTrouves,
                { viewModel.montrerRationsTrouvees(false) }
            )
            PuceFiltre(
                translate("documents.fenetre.groupes.desTrouves"), etat.tousLesTrouves,
                { viewModel.montrerRationsTrouvees(true) }
            )
        }
        BasicAppTextField(
            etat.rechercheRation, viewModel::chercherRation, Modifier.fillMaxWidth(),
            placeholder = translate("documents.fenetre.groupes.chercher"), leadingIcon = Icons.Default.Search
        )
        val defilement = rememberLazyListState()
        val rien = if (etat.rations == null) "documents.fenetre.lecture" else "documents.fenetre.groupes.aucuneRation"
        Encadre(Modifier.weight(1f)) {
            if (proposees.isEmpty()) TexteDiscret(translate(rien), modifier = Modifier.align(Alignment.Center))
            LazyColumn(Modifier.fillMaxSize().padding(end = 8.dp), state = defilement) {
                items(proposees, key = { it.id }) { r ->
                    val groupe = ou[r.id]
                    Row(
                        Modifier.fillMaxWidth().semantics { selected = groupe != null }.clickable {
                            viewModel.basculerRation(r.id)
                        }.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Pastille(groupe)
                        val nom = r.nom.ifBlank { translate("commun.sansNom") }
                        val animal = if (etat.tousLesTrouves) r.animal else ""
                        Text(
                            listOf(animal, dateCourte(r.date), nom).filter { it.isNotBlank() }.joinToString(", "),
                            Modifier.padding(start = 8.dp), style = MaterialTheme.typography.body2, maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(defilement), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

/** Rond de la couleur du groupe ; vide hors de tout groupe. */
@Composable
private fun Pastille(groupe: Int?) = Box(
    Modifier.size(12.dp).clip(CircleShape).background(groupe?.let { couleurDuGroupe(it) } ?: Color.Transparent)
        .border(1.dp, groupe?.let { couleurDuGroupe(it) } ?: Color.Gray, CircleShape)
)

/** Groupe à renommer, à choisir ou à retirer. */
@Composable
private fun LigneGroupe(rang: Int, groupe: GroupeRations, actif: Boolean, viewModel: ChoixModulesViewModel) {
    // Le champ garde ce qui est tapé, même un nom vide ou déjà pris, qui n'est pas enregistré
    var nom by remember { mutableStateOf(groupe.nom) }
    LaunchedEffect(groupe.nom) { if (nom.trim() != groupe.nom) nom = groupe.nom }
    Row(
        Modifier.fillMaxWidth().fondDuChoix(actif)
            .semantics { selected = actif }
            .clickable(role = Role.RadioButton) { viewModel.choisirGroupe(rang) }.padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Pastille(rang)
        BasicAppTextField(nom, { nom = it; viewModel.nommerGroupe(rang, it) }, Modifier.weight(1f))
        Text(groupe.rations.size.toString(), style = MaterialTheme.typography.caption)
        IconButton(onClick = { viewModel.retirerGroupe(rang) }, modifier = Modifier.size(32.dp)) {
            Icon(
                Icons.Default.Close, contentDescription = translate("documents.fenetre.groupes.retirer", groupe.nom),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}
