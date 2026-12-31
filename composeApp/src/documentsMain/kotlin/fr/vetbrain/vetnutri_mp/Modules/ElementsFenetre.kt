package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.AlertDialog
import androidx.compose.material.Checkbox
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BasicAppTextField
import fr.vetbrain.vetnutri_mp.Components.ConfirmDialog
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.enNombre

/** Titre et [detail] d'un élément de liste, coupés s'ils sont trop longs. */
@Composable
internal fun DeuxLignes(titre: String, detail: String) {
    Text(
        titre, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium, maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
    if (detail.isNotBlank()) Text(
        detail, style = MaterialTheme.typography.caption, color = Color.DarkGray, maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/** Liste encadrée où un élément est choisi ; elle se place sur lui à l'ouverture. */
@Composable
internal fun <T> Liste(
    elements: List<T>, choisi: String?, cle: (T) -> String, choisir: (T) -> Unit, modifier: Modifier = Modifier,
    ligne: @Composable (T) -> Unit
) {
    val defilement = rememberLazyListState()
    LaunchedEffect(elements.size, choisi) {
        val rang = elements.indexOfFirst { cle(it) == choisi }
        val visibles = defilement.layoutInfo.visibleItemsInfo.map { it.index }
        if (rang >= 0 && rang !in visibles.drop(1).dropLast(1)) defilement.scrollToItem(maxOf(0, rang - 2))
    }
    Encadre(modifier) {
        LazyColumn(Modifier.fillMaxSize().padding(end = 8.dp), state = defilement) {
            items(elements, key = { cle(it) }) { e ->
                val actif = cle(e) == choisi
                Column(
                    Modifier.fillMaxWidth().fondDuChoix(actif)
                        .semantics { selected = actif }.clickable(role = Role.RadioButton) { choisir(e) }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) { ligne(e) }
            }
        }
        VerticalScrollbar(rememberScrollbarAdapter(defilement), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
    }
}

/** Fond teinté de l'élément choisi. */
internal fun Modifier.fondDuChoix(choisi: Boolean): Modifier =
    if (choisi) background(VetNutriColors.Primary.copy(alpha = 0.16f)) else this

/** Cadre blanc d'une liste ou de l'aperçu. */
@Composable
internal fun Encadre(modifier: Modifier, contenu: @Composable BoxScope.() -> Unit) =
    Box(modifier.fillMaxWidth().background(Color.White).border(1.dp, Color.LightGray), content = contenu)

/** Réglages côte à côte, à la ligne quand la place manque. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Reglages(contenu: @Composable () -> Unit) =
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) { contenu() }

/**
 * Nombre positif. Ce qui n'en est pas un reste dans le champ, signalé, sans rien changer au graphique ; [siVide] : le
 * champ peut rester vide.
 */
@Composable
internal fun ChampNombre(valeur: Double?, cle: Any, siVide: String? = null, choisir: (Double?) -> Unit) {
    var texte by remember(cle) { mutableStateOf(valeur?.let { nombre(it, 2, zeros = false) }.orEmpty()) }
    fun lire(x: String): Double? = x.enNombre()?.takeIf { it.isFinite() && (it > 0 || it == 0.0 && siVide == null) }
    BasicAppTextField(
        texte, { saisi ->
            texte = saisi
            val lu = lire(saisi)
            if (lu != null || saisi.isBlank() && siVide != null) choisir(lu)
        },
        Modifier.width(78.dp), placeholder = siVide,
        isError = if (texte.isBlank()) siVide == null else lire(texte) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
}

/** Bouton qui ouvre une liste avec recherche, où cocher une ou plusieurs valeurs. */
@Composable
internal fun ChoixDesValeurs(
    libelle: String, proposees: List<ValeurProposee>, choisies: List<String>, maximum: Int, aucune: String = "",
    choisir: (List<String>) -> Unit
) {
    var ouvert by remember { mutableStateOf(false) }
    val resume = choisies.mapNotNull { cle ->
        proposees.firstOrNull { it.cle == cle }?.libelle
    }.joinToString(", ").ifEmpty { aucune }
    OutlinedButton(onClick = { ouvert = true }, modifier = Modifier.widthIn(max = 320.dp)) {
        val texte = if (resume.isEmpty()) libelle else "$libelle${deuxPoints()} $resume"
        Text(texte, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (!ouvert) return
    var recherche by remember { mutableStateOf("") }
    val index = remember(proposees) { proposees.map { it to Recherche.indexer(it.libelle, it.cle) } }
    val mots = Recherche.mots(recherche)
    AlertDialog(
        onDismissRequest = { ouvert = false },
        title = { Text(libelle) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicAppTextField(
                    recherche, { recherche = it }, Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                    placeholder = translate("documents.fenetre.chercherValeur"), leadingIcon = Icons.Default.Search
                )
                LazyColumn(Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(max = 380.dp)) {
                    val trouvees = index.filter { (_, texte) -> Recherche.correspond(mots, texte) }.map { it.first }
                    items(trouvees, key = { it.cle }) { v ->
                        val cochee = v.cle in choisies
                        val possible = cochee || maximum == 1 || choisies.size < maximum
                        val basculer = {
                            choisir(
                                if (maximum == 1) listOf(v.cle) else if (cochee) choisies - v.cle else choisies + v.cle
                            )
                            if (maximum == 1) ouvert = false
                        }
                        Row(
                            Modifier.fillMaxWidth().clickable(
                                enabled = possible, onClick = basculer
                            ).padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (maximum > 1) Checkbox(cochee, { basculer() }, enabled = possible)
                            Text(
                                v.libelle, style = MaterialTheme.typography.body2,
                                fontWeight = if (cochee) FontWeight.Bold else null,
                                modifier = Modifier.padding(vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row {
                if (maximum > 1 && choisies.isNotEmpty()) {
                    TextButton(onClick = { choisir(emptyList()) }) { Text(translate("documents.fenetre.toutDecocher")) }
                }
                TextButton(onClick = { ouvert = false }) { Text(translate("general.close")) }
            }
        }
    )
}

private val BLANCS = Regex("\\s+")

/** Texte tenant sur une ligne. */
internal fun String.surUneSeuleLigne(): String = replace(BLANCS, " ")

/** Dialogue qui confirme une suppression, tant que [ouvert]. */
@Composable
internal fun ConfirmerSuppression(
    ouvert: Boolean, titre: String, message: String, fermer: () -> Unit, supprimer: () -> Unit
) {
    if (ouvert) ConfirmDialog(
        title = titre, message = message, onConfirm = { fermer(); supprimer() }, onDismiss = fermer,
        confirmText = translate("general.delete"), isDestructive = true
    )
}

/** Bouton « Supprimer ». */
@Composable
internal fun BoutonSupprimer(onClick: () -> Unit) =
    TextButton(onClick) { Text(translate("general.delete"), color = VetNutriColors.Error) }
