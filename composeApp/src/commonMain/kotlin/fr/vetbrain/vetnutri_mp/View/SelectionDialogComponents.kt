package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.Button
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.vetbrain.vetnutri_mp.Components.ChampRecherche
import fr.vetbrain.vetnutri_mp.Components.IconButtonWithTooltip
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.FoodSearchFilters
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Chart
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.messageLisible
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation

/**
 * Éléments proposés par une [FenetreSelection] et ceux que l'utilisateur a choisis. La lecture ([lire]) attend la
 * première ouverture ; [cleErreur] est la clé du message d'échec.
 */
@Stable
internal class SelectionChargee<T>(private val cleErreur: String, private val lire: suspend () -> List<T>) {
    var elements by mutableStateOf<List<T>>(emptyList())
        private set
    var enCours by mutableStateOf(false)
        private set
    var erreur by mutableStateOf<String?>(null)
        private set
    var visible by mutableStateOf(false)
        private set

    /** Identifiants choisis. */
    var choisis by mutableStateOf<Set<String>>(emptySet())

    /** Montre la fenêtre et lit les éléments s'ils ne l'ont pas encore été. */
    suspend fun ouvrir() {
        visible = true
        if (elements.isNotEmpty() || enCours) return
        enCours = true
        erreur = null
        try {
            elements = lire()
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            erreur = translate(cleErreur, e.messageLisible())
        } finally {
            enCours = false
        }
    }

    /** Ferme la fenêtre ; les éléments lus et les choix restent. */
    fun fermer() {
        visible = false
    }
}

/** Fenêtre plein écran d'une sélection : attente, erreur ou message [vide], puis [contenu] s'il y a de quoi choisir. */
@Composable
internal fun <T> FenetreSelection(
    selection: SelectionChargee<T>,
    attente: String,
    vide: String,
    contenu: @Composable (List<T>) -> Unit
) {
    if (!selection.visible) return
    Dialog(onDismissRequest = selection::fermer, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colors.background)) {
            val erreur = selection.erreur
            when {
                selection.enCours -> ColonneCentree {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(attente)
                }
                erreur != null -> MessageEtFermeture(erreur, selection::fermer, MaterialTheme.colors.error)
                selection.elements.isEmpty() -> MessageEtFermeture(vide, selection::fermer)
                else -> contenu(selection.elements)
            }
            IconButton(onClick = selection::fermer, modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                Icon(Icons.Default.Close, contentDescription = translate("general.close"))
            }
        }
    }
}

@Composable
private fun MessageEtFermeture(message: String, onFermer: () -> Unit, couleur: Color = Color.Unspecified) =
    ColonneCentree {
        Text(message, color = couleur)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onFermer) { Text(translate("general.close")) }
    }

@Composable
private fun ColonneCentree(contenu: @Composable () -> Unit) = Column(
    modifier = Modifier.fillMaxSize().padding(24.dp),
    verticalArrangement = Arrangement.Center,
    horizontalAlignment = Alignment.CenterHorizontally
) { contenu() }

/** [FenetreSelection] d'aliments, avec leur recherche ; [onValider] suit le bouton [action]. */
@Composable
internal fun FenetreSelectionAliments(
    selection: SelectionChargee<AlimentEv>,
    action: String,
    onValider: () -> Unit = {}
) {
    // Gardés d'une ouverture à l'autre
    var filtres by remember { mutableStateOf(FoodSearchFilters()) }
    FenetreSelection(
        selection = selection,
        attente = translate("animalDetail.loadingFoods"),
        vide = translate("auto.view.excelimportexportcomponents.aucun_aliment_disponible")
    ) { aliments ->
        val initiaux = remember(aliments) { aliments.filter { it.uuid in selection.choisis } }
        AnalyseSelectionAlimentsView(
            aliments = aliments,
            onPrimaryAction = {
                selection.choisis = it.uuids()
                selection.fermer()
                onValider()
            },
            primaryActionLabel = action,
            alimentsInitialementSelectionnes = initiaux,
            onSelectionChanged = { selection.choisis = it.uuids() },
            filtersInitial = filtres,
            onFiltersChange = { filtres = it },
            modifier = Modifier.fillMaxSize().padding(16.dp)
        )
    }
}

private fun List<AlimentEv>.uuids(): Set<String> = mapTo(mutableSetOf()) { it.uuid }

/** Ligne d'un [PanneauSelection]. */
internal data class SelectionItem(val id: String, val title: String, val subtitle: String? = null)

private class LigneProposee<T>(val source: T, val item: SelectionItem) {
    val texte = Recherche.indexer(item.title, item.subtitle)
}

/**
 * Choix de plusieurs [elements] : recherche, [filtres] de l'appelant ([accepte] applique leur valeur), éléments
 * disponibles et choisis. Rien n'est transmis avant [onValider]. À placer dans une [FenetreSelection], dont le bouton
 * de fermeture occupe le coin en haut à droite.
 */
@Composable
internal fun <T> PanneauSelection(
    titre: String,
    elements: List<T>,
    element: (T) -> SelectionItem,
    dejaChoisis: Set<String>,
    accepte: (T) -> Boolean,
    onValider: (Set<String>) -> Unit,
    onAnnuler: () -> Unit,
    filtres: @Composable () -> Unit = {}
) {
    var choisis by remember { mutableStateOf(dejaChoisis) }
    var recherche by remember { mutableStateOf("") }
    val lignes = remember(elements) { elements.map { LigneProposee(it, element(it)) } }
    val convient by rememberUpdatedState(accepte)
    val disponibles by remember(lignes) {
        derivedStateOf {
            val mots = Recherche.mots(recherche)
            lignes.filter { it.item.id !in choisis && convient(it.source) && Recherche.correspond(mots, it.texte) }
                .map { it.item }
        }
    }
    val retenus by remember(lignes) { derivedStateOf { lignes.filter { it.item.id in choisis }.map { it.item } } }
    val boutons = BoutonsTout(
        onAjouter = { choisis = choisis + disponibles.map { it.id } },
        onRetirer = { choisis = emptySet() },
        ajoutPossible = disponibles.isNotEmpty(),
        retraitPossible = choisis.isNotEmpty()
    )

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Hauteur et marge du bouton de fermeture de la fenêtre
        Box(Modifier.height(48.dp).padding(end = 48.dp), contentAlignment = Alignment.CenterStart) {
            Text(titre, style = MaterialTheme.typography.h6, fontWeight = FontWeight.Bold)
        }
        ChampRecherche(recherche, { recherche = it }, translate("general.search"))
        filtres()
        BoxWithConstraints(Modifier.weight(1f)) {
            val listeDisponibles = @Composable { modifier: Modifier ->
                val titre = "${translate("selection.disponibles")} (${disponibles.size})"
                CarteSelection(titre, disponibles, true, modifier) {
                    choisis = choisis + it.id
                }
            }
            val listeChoisis = @Composable { modifier: Modifier ->
                CarteSelection(translate("selection.selectionnes", "${retenus.size}"), retenus, false, modifier) {
                    choisis = choisis - it.id
                }
            }
            if (maxWidth < 700.dp) {
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    listeDisponibles(Modifier)
                    BoutonsToutEnColonne(boutons)
                    listeChoisis(Modifier)
                }
            } else {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listeDisponibles(Modifier.weight(1f))
                    BoutonsToutEnColonne(boutons)
                    listeChoisis(Modifier.weight(1f))
                }
            }
        }
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onAnnuler) { Text(translate(General.CANCEL)) }
            Button(onClick = { onValider(choisis) }) { Text(translate("selection.valider")) }
        }
    }
}

@Composable
private fun CarteSelection(
    titre: String,
    items: List<SelectionItem>,
    ajout: Boolean,
    modifier: Modifier,
    onClick: (SelectionItem) -> Unit
) = Card(modifier.fillMaxWidth()) {
    Column(Modifier.padding(AppSizes.paddingSmall)) {
        TitreDeListe(titre)
        Spacer(Modifier.height(AppSizes.paddingSmall))
        LazyColumn(
            modifier = Modifier.heightIn(min = 180.dp, max = 360.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(items, key = { it.id }) { item ->
                LigneSelection(item.title, item.subtitle?.ifBlank { null }, ajout, onClick = { onClick(item) })
            }
        }
    }
}

@Composable
internal fun TitreDeListe(texte: String) =
    Text(texte, style = MaterialTheme.typography.subtitle2, fontWeight = FontWeight.Bold)

/** Élément d'une liste à deux colonnes, disponibles et choisis : son bouton l'ajoute ([ajout]) ou le retire. */
@Composable
internal fun LigneSelection(
    titre: String,
    sousTitre: String?,
    ajout: Boolean,
    onClick: () -> Unit,
    styleSousTitre: TextStyle = MaterialTheme.typography.caption
) = Card(Modifier.fillMaxWidth(), elevation = AppSizes.elevationSmall) {
    Row(Modifier.padding(AppSizes.paddingSmall / 2), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                titre,
                style = MaterialTheme.typography.body2,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            sousTitre?.let { Text(it, style = styleSousTitre, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        val libelle = translate(if (ajout) General.ADD else "commun.retirer")
        IconButtonWithTooltip(
            imageVector = if (ajout) Icons.Default.Add else Icons.Default.Remove,
            contentDescription = libelle,
            tooltip = libelle,
            onClick = onClick
        )
    }
}

/** Ce que font « Tout ajouter » et « Tout retirer », et s'ils ont de quoi faire. */
internal class BoutonsTout(
    val onAjouter: () -> Unit,
    val onRetirer: () -> Unit,
    val ajoutPossible: Boolean,
    val retraitPossible: Boolean
)

@Composable
internal fun BoutonsToutEnColonne(boutons: BoutonsTout) = Column(
    modifier = Modifier.padding(vertical = AppSizes.paddingMedium),
    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally
) {
    BoutonTout(ajout = true, boutons)
    BoutonTout(ajout = false, boutons)
}

/** « Tout ajouter » ou « Tout retirer ». */
@Composable
internal fun BoutonTout(
    ajout: Boolean,
    boutons: BoutonsTout,
    modifier: Modifier = Modifier,
    tailleIcone: Dp = AppSizes.iconSizeMedium
) = Button(
    onClick = if (ajout) boutons.onAjouter else boutons.onRetirer,
    enabled = if (ajout) boutons.ajoutPossible else boutons.retraitPossible,
    modifier = modifier
) {
    Icon(
        if (ajout) Icons.Default.Add else Icons.Default.Remove,
        contentDescription = null,
        modifier = Modifier.size(tailleIcone)
    )
    Spacer(Modifier.width(4.dp))
    Text(translate(if (ajout) Chart.ADD_ALL else Chart.REMOVE_ALL), style = MaterialTheme.typography.caption)
}
