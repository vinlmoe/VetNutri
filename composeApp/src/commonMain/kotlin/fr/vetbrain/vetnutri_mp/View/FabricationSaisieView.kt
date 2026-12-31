package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BoutonPrincipal
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.FlowRow
import fr.vetbrain.vetnutri_mp.Components.Interrupteur
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.MatiereSaisie
import fr.vetbrain.vetnutri_mp.Data.ModeEnergie
import fr.vetbrain.vetnutri_mp.Data.ModeFormule
import fr.vetbrain.vetnutri_mp.Data.ParametresExploration
import fr.vetbrain.vetnutri_mp.Data.ParametresFabrication
import fr.vetbrain.vetnutri_mp.Data.humiditeMatiere
import fr.vetbrain.vetnutri_mp.Data.rangEtape
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import fr.vetbrain.vetnutri_mp.ViewModel.FabricationAlimentViewModel
import fr.vetbrain.vetnutri_mp.ViewModel.nomEtape

/** Première étape : espèce et référentiels des animaux à nourrir, et leurs besoins particuliers. */
@Composable
internal fun EtapeAnimaux(viewModel: FabricationAlimentViewModel, p: ParametresFabrication, largeur: Dp) {
    val references by viewModel.references.collectAsState()
    fun ignorerOptimax(ignorer: Boolean) = viewModel.modifierAnimaux { it.copy(ignorerOptimax = ignorer) }
    DeuxPanneaux(
        largeur >= AppSizes.breakpointWideScreen, 0.5f,
        gauche = {
            Panneau {
                Aide(translate("fabrication.animauxAide"))
                EditeurAnimaux(p.animaux, references, onEspece = { viewModel.choisirEspece(it) }) {
                    viewModel.modifierAnimaux(it)
                }
            }
        },
        droite = {
            Panneau {
                EditeurBesoins(p.animaux, references) { viewModel.modifierAnimaux(it) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { ignorerOptimax(!p.animaux.ignorerOptimax) }
                ) {
                    Text(translate("multiration.ignorerOptimax"), fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Interrupteur(p.animaux.ignorerOptimax, ::ignorerOptimax)
                }
            }
        }
    )
}

/** À partir de cette largeur, les matières premières se saisissent dans un tableau. */
private val largeurTableau = 660.dp

/** Deuxième étape : matières premières, ce que le calcul cherche et réglages du lot. */
@Composable
internal fun EtapeMatieres(
    viewModel: FabricationAlimentViewModel,
    p: ParametresFabrication,
    exploration: ParametresExploration?,
    largeur: Dp
) {
    val revision by viewModel.revision.collectAsState()
    if (largeur >= 1100.dp) DeuxPanneaux(
        true, 0.7f,
        gauche = { Panneau { ListeMatieres(viewModel, p, exploration, revision) } },
        droite = {
            Panneau { ChoixFormule(viewModel, p) }
            Panneau { ReglagesLot(viewModel, p, revision) }
        }
    )
    else ColonneDefilante(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        Panneau { ChoixFormule(viewModel, p) }
        Panneau { ListeMatieres(viewModel, p, exploration, revision) }
        Panneau { ReglagesLot(viewModel, p, revision) }
    }
}

/** Ce que le calcul cherche : chaque choix dit ce qu'il fait. */
@Composable
private fun ChoixFormule(viewModel: FabricationAlimentViewModel, p: ParametresFabrication) {
    TitreSection(translate("fabrication.mode.titre"))
    ModeFormule.entries.forEach { m ->
        val choisi = p.mode == m
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                .selectable(selected = choisi, role = Role.RadioButton) { viewModel.modifier { it.copy(mode = m) } }
                .padding(vertical = 4.dp)
        ) {
            RadioButton(
                selected = choisi,
                onClick = null,
                colors = RadioButtonDefaults.colors(selectedColor = VetNutriColors.Primary),
                modifier = Modifier.padding(top = 2.dp, end = 8.dp)
            )
            Column {
                Text(
                    translate("fabrication.modeFormule.${m.name}"),
                    fontSize = 14.sp, fontWeight = if (choisi) FontWeight.Bold else FontWeight.Normal
                )
                if (choisi) Aide(translate("fabrication.modeFormule.${m.name}.aide"))
            }
        }
    }
}

/** Taille du lot, marge de sécurité et façon de calculer l'énergie. */
@Composable
private fun ReglagesLot(viewModel: FabricationAlimentViewModel, p: ParametresFabrication, revision: Int) {
    TitreSection(translate("fabrication.lotTitre"))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ChampMesure(
            translate("fabrication.tailleLot"), p.tailleLot, revision, Modifier.weight(1f),
            invalide = p.tailleLot <= 0.0
        ) { v -> viewModel.modifier { it.copy(tailleLot = v ?: Double.NaN) } }
        ChampMesure(
            translate("fabrication.marge"), p.margeSecurite, revision, Modifier.weight(1f),
            invalide = p.margeSecurite < 0.0
        ) { v -> viewModel.modifier { it.copy(margeSecurite = v ?: Double.NaN) } }
    }
    Aide(translate("fabrication.margeAide"))
    TitreSection(translate("fabrication.energieTitre"))
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        ModeEnergie.entries.forEach { m ->
            PuceFiltre(translate("fabrication.energie.${m.name}"), p.energie == m, {
                viewModel.modifier { it.copy(energie = m) }
            })
        }
    }
    Aide(translate("fabrication.energie.${p.energie.name}.aide"))
}

/** Matières premières choisies, en tableau ou en cartes selon la place, et de quoi en ajouter. */
@Composable
private fun ListeMatieres(
    viewModel: FabricationAlimentViewModel,
    p: ParametresFabrication,
    exploration: ParametresExploration?,
    revision: Int
) {
    var ajout by remember { mutableStateOf(false) }

    TitreSection(translate("fabrication.matieres"), aide = translate("fabrication.matieresAide"))
    FlowRow(mainAxisSpacing = 6.dp, crossAxisSpacing = 6.dp) {
        BoutonPrincipal(onClick = { ajout = true }) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(translate("fabrication.ajouterMatieres"), fontSize = 13.sp)
        }
        // Seulement quand l'exploration a quelque chose à donner
        if (exploration != null && exploration.listes.values.any { it.isNotEmpty() })
            OutlinedButton(onClick = { viewModel.reprendreExploration(exploration) }) {
                Text(translate("fabrication.reprendreExploration"), fontSize = 13.sp)
            }
    }
    if (p.matieres.isEmpty()) Text(
        translate("fabrication.aucuneMatiere"),
        fontSize = 13.sp, color = couleurDiscrete(), modifier = Modifier.padding(vertical = 12.dp)
    )
    else {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val tableau = maxWidth >= largeurTableau
            Column(verticalArrangement = Arrangement.spacedBy(if (tableau) 0.dp else 8.dp)) {
                if (tableau) EnTeteMatieres(p.mode)
                p.matieres.forEach { m ->
                    if (tableau) LigneMatiere(viewModel, p, m, revision) else CarteMatiere(viewModel, p, m, revision)
                }
            }
        }
        TotalParts(p)
    }

    if (ajout) {
        val aliments by viewModel.aliments.collectAsState(initial = emptyList())
        DialogueChoixAliments(
            titre = translate("fabrication.ajouterMatieres"),
            aliments = aliments,
            espece = null,
            choisis = p.matieres.map { it.aliment },
            onAjouter = { viewModel.ajouterMatiere(it) },
            onRetirer = { viewModel.retirerMatiere(it.uuid) },
            onDismiss = { ajout = false }
        )
    }
}

/** Somme des parts saisies : dit tout de suite si la recette dépasse 100 % ou reste incomplète. */
@Composable
private fun TotalParts(p: ParametresFabrication) {
    val minimum = p.matieres.sumOf { it.min?.takeIf(Double::isFinite) ?: 0.0 }
    val souhaite = p.matieres.sumOf { it.cible?.takeIf(Double::isFinite) ?: 0.0 }
    if (p.mode != ModeFormule.MOINDRE_COUT && souhaite > 0.0) Text(
        translate(
            if (p.mode == ModeFormule.RECETTE_FIXE) "fabrication.totalRecette" else "fabrication.totalSouhaite",
            nombreCourt(souhaite, 2)
        ),
        fontSize = 13.sp
    )
    if (p.mode != ModeFormule.RECETTE_FIXE && minimum > 100.0)
        LigneEtat(Icons.Default.Warning, translate("fabrication.erreur.minimumsTropHauts"), MaterialTheme.colors.error)
}

/** Valeurs chiffrées d'une matière première, les mêmes dans le tableau et sur les cartes. */
private enum class ColonneMatiere(
    val valeur: (MatiereSaisie) -> Double?,
    val changer: (MatiereSaisie, Double?) -> MatiereSaisie
) {
    MIN({ it.min }, { m, v -> m.copy(min = v) }),
    MAX({ it.max }, { m, v -> m.copy(max = v) }),
    CIBLE({ it.cible }, { m, v -> m.copy(cible = v) }),
    PRIX({ it.prix }, { m, v -> m.copy(prix = v) });

    val libelle: String
        get() = translate("fabrication.${name.lowercase()}")

    fun invalide(m: MatiereSaisie, mode: ModeFormule): Boolean = when (this) {
        MIN, MAX -> !m.valable
        CIBLE -> false
        PRIX -> mode == ModeFormule.MOINDRE_COUT && m.prix == null
    }

    companion object {
        /** Colonnes utiles à ce que le calcul cherche. */
        fun pour(mode: ModeFormule): List<ColonneMatiere> = when (mode) {
            ModeFormule.RECETTE_FIXE -> listOf(CIBLE, PRIX)
            ModeFormule.MOINDRE_COUT -> listOf(MIN, MAX, PRIX)
            ModeFormule.PROCHE_RECETTE -> entries
        }
    }
}

private val largeurNombre = 82.dp
private val largeurEtape = 178.dp

/** Titres des colonnes du tableau des matières premières. */
@Composable
private fun EnTeteMatieres(mode: ModeFormule) {
    @Composable
    fun titre(texte: String, modifier: Modifier, alignement: TextAlign) =
        Text(texte, fontSize = 12.sp, color = couleurDiscrete(), textAlign = alignement, modifier = modifier)
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        titre(translate("fabrication.matiere"), Modifier.weight(1f), TextAlign.Start)
        ColonneMatiere.pour(mode).forEach { titre(it.libelle, Modifier.width(largeurNombre), TextAlign.End) }
        titre(translate("fabrication.etapeEntree"), Modifier.width(largeurEtape), TextAlign.Start)
        Spacer(Modifier.width(40.dp))
    }
    Divider()
}

/** Humidité et protéines de la fiche : une humidité absente fausse le bilan d'eau. */
@Composable
private fun CompositionMatiere(m: MatiereSaisie) {
    val humidite = humiditeMatiere(m.aliment)
    Text(
        listOfNotNull(
            if (humidite == null) translate("fabrication.humiditeInconnue")
            else translate("fabrication.humiditeValeur", nombreCourt(humidite, 1)),
            m.aliment.valMap[NutrientMain.PROTEINE]?.value?.let {
                translate("fabrication.proteinesValeur", nombreCourt(it, 1))
            }
        ).joinToString(", "),
        fontSize = 11.sp, color = if (humidite == null) VetNutriColors.Avertissement else couleurDiscrete()
    )
}

/** Étape du procédé où la matière [m] entre dans le mélange. */
@Composable
private fun ChoixEtapeEntree(
    viewModel: FabricationAlimentViewModel,
    p: ParametresFabrication,
    m: MatiereSaisie,
    libelle: String,
    modifier: Modifier
) {
    if (p.procede.etapes.isEmpty()) return
    DropdownField(
        label = libelle,
        selectedValue = p.procede.etapes[p.rangEtape(m)],
        options = p.procede.etapes,
        onValueChange = { e -> viewModel.modifierMatiere(m.aliment.uuid) { it.copy(etapeId = e.id) } },
        valueToString = { e -> "${p.procede.etapes.indexOf(e) + 1}. ${nomEtape(e)}" },
        modifier = modifier
    )
}

@Composable
private fun BoutonRetirer(modifier: Modifier = Modifier, onClick: () -> Unit) =
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            Icons.Default.Close,
            contentDescription = translate("commun.retirer"),
            modifier = Modifier.size(18.dp)
        )
    }

/** Une matière première dans le tableau. */
@Composable
private fun LigneMatiere(
    viewModel: FabricationAlimentViewModel,
    p: ParametresFabrication,
    m: MatiereSaisie,
    revision: Int
) {
    val id = m.aliment.uuid
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                m.nom, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            CompositionMatiere(m)
        }
        ColonneMatiere.pour(p.mode).forEach { c ->
            key(c) {
                CelluleMesure(
                    "${c.libelle}, ${m.nom}", c.valeur(m), "$id-$revision",
                    Modifier.width(largeurNombre), c.invalide(m, p.mode)
                ) { v -> viewModel.modifierMatiere(id) { c.changer(it, v) } }
            }
        }
        ChoixEtapeEntree(viewModel, p, m, "", Modifier.width(largeurEtape))
        BoutonRetirer(Modifier.size(40.dp)) { viewModel.retirerMatiere(id) }
    }
    Divider()
}

/** Une matière première sur un petit écran. */
@Composable
private fun CarteMatiere(
    viewModel: FabricationAlimentViewModel,
    p: ParametresFabrication,
    m: MatiereSaisie,
    revision: Int
) {
    val id = m.aliment.uuid
    CarteFilet(m.valable) {
        Column(
            Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(m.nom, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    CompositionMatiere(m)
                }
                BoutonRetirer { viewModel.retirerMatiere(id) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ColonneMatiere.pour(p.mode).forEach { c ->
                    key(c) {
                        ChampMesure(
                            c.libelle, c.valeur(m), "$id-$revision", Modifier.weight(1f),
                            facultatif = true, invalide = c.invalide(m, p.mode)
                        ) { v -> viewModel.modifierMatiere(id) { c.changer(it, v) } }
                    }
                }
            }
            ChoixEtapeEntree(viewModel, p, m, translate("fabrication.etapeEntree"), Modifier.fillMaxWidth())
        }
    }
}
