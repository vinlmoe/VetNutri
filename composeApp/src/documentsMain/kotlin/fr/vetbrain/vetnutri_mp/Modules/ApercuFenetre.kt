package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.Divider
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Repère de l'aperçu, pour les essais. */
internal const val APERCU = "apercu"

/** L'image prend, dans la largeur du panneau, la place qu'elle aura dans la page. */
@Composable
internal fun Apercu(
    etat: EtatChoix, viewModel: ChoixModulesViewModel, modifier: Modifier
) = Encadre(modifier.testTag(APERCU)) {
    val defilement = rememberScrollState()
    when (val a = etat.apercu) {
        Apercu.Attente -> CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp))
        is Apercu.Message -> Text(
            a.texte, Modifier.align(Alignment.Center).padding(24.dp).widthIn(max = 420.dp), color = Color.Gray,
            textAlign = TextAlign.Center, style = MaterialTheme.typography.body2
        )
        is Apercu.Image -> BoxWithConstraints(Modifier.fillMaxSize().verticalScroll(defilement).padding(12.dp)) {
            Image(
                a.image, a.figure.description,
                Modifier.width(maxWidth * (etat.largeur / viewModel.largeurMax).toFloat()),
                contentScale = ContentScale.FillWidth
            )
        }
        is Apercu.Tableau ->
            Box(Modifier.fillMaxSize().verticalScroll(defilement).padding(12.dp)) { TableauMontre(a.tableau) }
        is Apercu.Texte -> Unit
    }
    VerticalScrollbar(rememberScrollbarAdapter(defilement), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
}

/** Ce qui ne se coupe pas : un mot, ou un seul caractère chinois avec sa parenthèse. */
private val MOT_ENTIER = Regex("（?[\u2E80-\u9FFF]）?|（?[^ \n（\u2E80-\u9FFF]+")

/** Tableau tel qu'un document le montrera : ses colonnes se serrent, puis défilent, sans couper un mot. */
@Composable
private fun TableauMontre(t: TableauModule) = SelectionContainer {
    val (petit, courant) = MaterialTheme.typography.caption to MaterialTheme.typography.body2
    val mesure = rememberTextMeasurer()
    val densite = LocalDensity.current
    // Largeur de chaque colonne : celle de son texte, et au moins celle de son mot le plus long
    fun largeursEn(style: TextStyle): Pair<List<Dp>, List<Dp>> {
        val gras = style.copy(fontWeight = FontWeight.Bold)
        fun large(x: String) = with(densite) { mesure.measure(x, gras, softWrap = false).size.width.toDp() } + 2.dp
        val colonnes = t.colonnes.mapIndexed { j, c -> (listOf(c.entete) + t.lignes.map { it.cellules[j] }).distinct() }
        val mots = colonnes.map { c -> c.flatMap { texte -> MOT_ENTIER.findAll(texte).map { it.value } }.distinct() }
        return colonnes.map { c -> c.maxOf { large(it) } } to mots.map { c -> c.maxOf { large(it) } }
    }
    val polices by policesArrivees.collectAsState()
    val possibles = remember(t, petit, courant, densite, polices) {
        listOf(courant, petit).drop(if (t.colonnes.size > 6) 1 else 0).map { it to largeursEn(it) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val ecarts = 10.dp * (t.colonnes.size - 1)
        val place = maxWidth - ecarts
        fun total(x: List<Dp>) = x.fold(0.dp) { a, b -> a + b }
        // Petits caractères si les autres ne tiennent pas ; s'ils ne suffisent pas (téléphone), le tableau défile
        val (style, mesurees) = possibles.firstOrNull { total(it.second.second) <= place } ?: possibles.last()
        val (textes, mots) = mesurees
        val (naturelle, moindre) = total(textes) to total(mots)
        val part = if (naturelle <= place) 1f else ((place - moindre) / (naturelle - moindre)).coerceIn(0f, 1f)
        val defile = moindre > place
        val largeurs = textes.indices.map {
            if (defile) minOf(textes[it], maxOf(mots[it], 130.dp)) else mots[it] + (textes[it] - mots[it]) * part
        }
        val largeur = when {
            defile -> Modifier.horizontalScroll(rememberScrollState()).width(total(largeurs) + ecarts)
            part < 1f -> Modifier.fillMaxWidth()
            else -> Modifier.width(maxOf(naturelle + ecarts, minOf(maxWidth, 320.dp)))
        }
        Column(largeur) {
            @Composable
            fun rangee(cellules: List<String>, style: TextStyle) = Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                cellules.forEachIndexed { j, x ->
                    val cale = if (t.colonnes[j].aDroite) TextAlign.End else TextAlign.Start
                    Text(x, Modifier.width(largeurs[j]), style = style, textAlign = cale)
                }
            }
            Text(t.titre, style = MaterialTheme.typography.subtitle2, modifier = Modifier.padding(bottom = 6.dp))
            Divider(color = Color.DarkGray)
            if (t.avecEntetes) {
                rangee(t.colonnes.map { it.entete }, style.copy(fontWeight = FontWeight.Bold))
                Divider(color = Color.DarkGray)
            }
            t.lignes.forEachIndexed { i, l ->
                t.intertitre(i)?.let {
                    Text(it, style = style.copy(fontStyle = FontStyle.Italic), modifier = Modifier.padding(top = 6.dp))
                }
                rangee(l.cellules, if (l.gras) style.copy(fontWeight = FontWeight.Bold) else style)
            }
            Divider(color = Color.DarkGray)
            t.notes.forEach {
                Text(it, style = MaterialTheme.typography.caption, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
