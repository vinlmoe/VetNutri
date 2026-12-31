package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Surface
import androidx.compose.material.Tab
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.AdaptiveTabRow
import fr.vetbrain.vetnutri_mp.Components.BasicAppTextField
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.TexteDiscret
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Fenêtre de choix. [barre] : ce que l'on fait du contenu choisi, en bas de la fenêtre. */
@Composable
internal fun ContenuFenetre(viewModel: ChoixModulesViewModel, barre: @Composable (EtatChoix) -> Unit) {
    val etat by viewModel.etat.collectAsState()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colors.background) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            BoxWithConstraints(Modifier.weight(1f)) {
                val etroit = maxWidth < AppSizes.breakpointWideScreen
                if (maxWidth < AppSizes.breakpointCompact && etat.mode != ModeChoix.ANIMAL) EnDeuxTemps(etat, viewModel)
                else Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (etat.surAliments) ColonneAnalyses(etat, viewModel, Modifier.width(300.dp))
                    else {
                        val seule = etat.mode == ModeChoix.ANIMAL
                        ColonneAnimaux(etat, viewModel, if (seule) Modifier.weight(1f) else Modifier.width(300.dp))
                    }
                    if (etat.mode != ModeChoix.ANIMAL) PanneauElements(etat, viewModel, Modifier.weight(1f), etroit)
                }
            }
            etat.erreur?.let { erreur ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        erreur, color = VetNutriColors.Error, style = MaterialTheme.typography.body2,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = viewModel::oublierErreur) {
                        Icon(Icons.Default.Close, contentDescription = translate("general.close"))
                    }
                }
            }
            barre(etat)
        }
    }
}

/** Écran étroit : l'animal et la consultation d'un côté, le contenu de l'autre. */
@Composable
private fun EnDeuxTemps(etat: EtatChoix, viewModel: ChoixModulesViewModel) {
    var animaux by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val nom = etat.animaux?.firstOrNull { it.id == etat.animal }?.nom.orEmpty()
        val date = etat.consultations.firstOrNull { it.id == etat.consultation }?.date?.let { dateCourte(it) }
        if (!etat.surAliments) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                listOfNotNull(nom, date).filter { it.isNotBlank() }.joinToString(", "), Modifier.weight(1f),
                style = MaterialTheme.typography.subtitle1, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            TextButton(onClick = { animaux = !animaux }) {
                Text(translate(if (animaux) "documents.fenetre.versContenu" else "documents.fenetre.versAnimal"))
            }
        }
        if (animaux && !etat.surAliments) ColonneAnimaux(etat, viewModel, Modifier.fillMaxWidth().weight(1f))
        else PanneauElements(etat, viewModel, Modifier.fillMaxWidth().weight(1f), etroit = true, seul = true)
    }
}

/** Animaux trouvés, et les consultations de celui qui est choisi. */
@Composable
private fun ColonneAnimaux(etat: EtatChoix, viewModel: ChoixModulesViewModel, modifier: Modifier) {
    Column(modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (viewModel.documents.size > 1) DropdownField(
            label = translate("documents.fenetre.remplacer"),
            selectedValue = viewModel.documents.firstOrNull { it.code == etat.remplace },
            options = viewModel.documents, onValueChange = { viewModel.choisirRemplace(it.code) },
            valueToString = { it.libelle }, modifier = Modifier.fillMaxWidth()
        )
        BasicAppTextField(
            value = etat.recherche, onValueChange = viewModel::chercher,
            placeholder = translate("documents.fenetre.chercherAnimal"),
            leadingIcon = Icons.Default.Search, modifier = Modifier.fillMaxWidth()
        )
        Liste(
            etat.trouves.take(ANIMAUX_MAX), etat.animal, { it.id }, { viewModel.choisirAnimal(it.id) },
            Modifier.weight(1.1f)
        ) { a ->
            DeuxLignes(
                a.nom.ifBlank { translate("commun.sansNom") },
                listOf(translate("documents.fenetre.troupeau").takeIf { a.troupeau }, a.race, a.proprietaire, a.dossier)
                    .filterNot { it.isNullOrBlank() }.joinToString(", ")
            )
        }
        val compte = when {
            etat.animaux == null -> translate("documents.fenetre.lecture")
            etat.trouves.isEmpty() -> translate("documents.fenetre.aucunAnimal")
            etat.trouves.size > ANIMAUX_MAX -> translate(
                "documents.fenetre.premiersAnimaux", ANIMAUX_MAX.toString(), etat.trouves.size.toString()
            )
            else -> translate("documents.fenetre.compteAnimaux", etat.trouves.size.toString())
        }
        TexteDiscret(compte)
        Text(translate("documents.fenetre.consultation"), style = MaterialTheme.typography.subtitle2)
        // « Toujours la dernière » suit l'animal : un modèle de lettre se remplit ainsi à chaque visite
        val derniere = Triple(
            "", translate("documents.fenetre.toujoursDerniere"), translate("documents.fenetre.toujoursDerniere.aide")
        ).takeUnless { etat.consultations.isEmpty() || etat.mode == ModeChoix.COPIE }
        val choix = etat.consultations.map { c ->
            val date = c.date?.let { dateCourte(it) } ?: translate("documents.fenetre.sansDate")
            Triple(c.id, date, c.objet.surUneSeuleLigne())
        } + listOfNotNull(derniere)
        Liste(
            choix, etat.consultation, { it.first }, { viewModel.choisirConsultation(it.first) }, Modifier.weight(1f)
        ) { (_, date, objet) -> DeuxLignes(date, objet) }
    }
}

/** Au-delà, la recherche va plus vite que la liste. */
private const val ANIMAUX_MAX = 300

private val EtatChoix.surAliments: Boolean get() = onglet == OngletChoix.ALIMENTS && mode != ModeChoix.ANIMAL

/** À la place des animaux : une analyse d'aliments n'en a pas besoin. */
@Composable
private fun ColonneAnalyses(etat: EtatChoix, viewModel: ChoixModulesViewModel, modifier: Modifier) {
    Column(modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(translate("documents.fenetre.aliments.analyses"), style = MaterialTheme.typography.subtitle2)
        Liste(
            etat.analyses.orEmpty().asReversed(), etat.analyse?.cle, { it.cle }, { viewModel.choisirAnalyse(it.cle) },
            Modifier.weight(1f)
        ) { a ->
            DeuxLignes(
                a.nom.ifBlank { translate("commun.sansNom") },
                translate("documents.fenetre.aliments.compte", (a.aliments + a.groupeB).distinct().size.toString())
            )
        }
        TexteDiscret(translate("documents.fenetre.aliments.origine"))
    }
}

/** Onglets, puis les réglages et l'aperçu de celui qui est ouvert. [seul] : aucune colonne à côté. */
@Composable
private fun PanneauElements(
    etat: EtatChoix, viewModel: ChoixModulesViewModel, modifier: Modifier, etroit: Boolean, seul: Boolean = false
) {
    Column(modifier.fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AdaptiveTabRow(
            etat.onglet.ordinal, OngletChoix.entries.size, backgroundColor = Color.Transparent,
            contentColor = VetNutriColors.PrimaryVariant, minTabWidth = 100.dp
        ) {
            OngletChoix.entries.forEach { o ->
                Tab(
                    etat.onglet == o, onClick = { viewModel.choisirOnglet(o) },
                    text = { Text(translate("documents.fenetre.onglet.${o.name.lowercase()}"), maxLines = 1) }
                )
            }
        }
        when (etat.onglet) {
            OngletChoix.FIGURE ->
                ReglagesPuisApercu(etat, viewModel, etroit, Modifier.weight(1f)) { ReglagesFigure(etat, viewModel) }
            OngletChoix.VALEUR -> ChoixValeur(etat, viewModel, Modifier.weight(1f))
            OngletChoix.TABLEAU -> ReglagesPuisApercu(etat, viewModel, etroit, Modifier.weight(1f)) {
                Reglages {
                    DropdownField(
                        label = translate("documents.fenetre.onglet.tableau"), selectedValue = etat.tableau,
                        options = etat.contenu?.tableaux.orEmpty(),
                        onValueChange = viewModel::choisirTableau, valueToString = { it.libelle },
                        modifier = Modifier.width(280.dp)
                    )
                    if (etat.tableau.parRation) ChoixRation(etat, viewModel)
                }
            }
            OngletChoix.GROUPES -> ChoixGroupes(etat, viewModel, etroit, Modifier.weight(1f))
            OngletChoix.ALIMENTS -> ChoixAliments(etat, viewModel, etroit, seul, Modifier.weight(1f))
        }
    }
}

/**
 * Réglages d'un onglet, et l'aperçu dans la place qui reste. Sur un petit écran, l'ensemble défile : l'aperçu y garde
 * au moins [HAUTEUR_APERCU], quel que soit le nombre de réglages.
 */
@Composable
internal fun ReglagesPuisApercu(
    etat: EtatChoix, viewModel: ChoixModulesViewModel, etroit: Boolean, modifier: Modifier,
    reglages: @Composable () -> Unit
) {
    if (!etroit) Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        reglages()
        Apercu(etat, viewModel, Modifier.weight(1f))
    }
    else BoxWithConstraints(modifier) {
        val place = constraints.maxHeight
        Layout(
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { reglages() }
                Apercu(etat, viewModel, Modifier.fillMaxSize())
            },
            modifier = Modifier.verticalScroll(rememberScrollState())
        ) { (haut, bas), limites ->
            val pose = haut.measure(limites.copy(minHeight = 0))
            val debut = pose.height + 8.dp.roundToPx()
            val hauteur = maxOf(HAUTEUR_APERCU.roundToPx(), place - debut)
            val apercu = bas.measure(Constraints.fixed(limites.maxWidth, hauteur))
            layout(limites.maxWidth, debut + hauteur) {
                pose.place(0, 0)
                apercu.place(0, debut)
            }
        }
    }
}

private val HAUTEUR_APERCU = 320.dp

/**
 * « Copier pour : Word…, LaTeX, R » ; [contenu] : ce qui part vers chacun, [fini] : vrai si le presse-papiers l'a pris.
 */
@Composable
internal fun BoutonsCopie(etat: EtatChoix, contenu: (Destination) -> Copie?, fini: (Boolean) -> Unit) {
    Text(translate("documents.copie.pour"), style = MaterialTheme.typography.body2)
    Destination.entries.forEach { d ->
        OutlinedButton(enabled = etat.sePrete(d), onClick = { contenu(d)?.let { copier(it, fini) } }) {
            Text(d.libelle)
        }
    }
}

/** [refuse] null : rien n'a encore été copié. */
@Composable
internal fun ResultatCopie(refuse: Boolean?, refus: String, modifier: Modifier = Modifier) = Text(
    if (refuse == null) "" else if (refuse) refus else translate("documents.fenetre.copie"), modifier,
    style = MaterialTheme.typography.caption,
    color = if (refuse == true) VetNutriColors.Error else VetNutriColors.PrimaryVariant
)
