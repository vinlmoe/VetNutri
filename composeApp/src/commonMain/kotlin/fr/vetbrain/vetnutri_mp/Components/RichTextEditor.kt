package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.LocalContentAlpha
import androidx.compose.material.LocalContentColor
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Export.RichTextContent
import fr.vetbrain.vetnutri_mp.Export.TextAlignment
import fr.vetbrain.vetnutri_mp.Export.TextBlock
import fr.vetbrain.vetnutri_mp.Export.TextFormatting
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.genUUID

private val ACTIF = Color.Blue
private val FOND_ACTIF = Color.Blue.copy(alpha = 0.1f)
private val ARRONDI = RoundedCornerShape(4.dp)
private val TAILLES = listOf(8, 10, 12, 14, 16, 18, 20, 24, 28, 32, 36)
private val PALETTE = listOf(
    "#000000", "#FF0000", "#00FF00", "#0000FF", "#FFFF00", "#FF00FF",
    "#00FFFF", "#FFA500", "#800080", "#008000", "#000080", "#808080"
)

/**
 * Éditeur d'un texte mis en forme (conseils, notes des documents), bloc par bloc : paragraphes, titres, listes et
 * tableaux. [content] est à l'écran appelant, qui garde ce que [onContentChange] lui rend.
 */
@Composable
fun RichTextEditor(
    content: RichTextContent,
    onContentChange: (RichTextContent) -> Unit,
    modifier: Modifier = Modifier
) {
    var idChoisi by remember { mutableStateOf<String?>(null) }
    val blocs = content.blocks
    fun changer(nouveaux: List<TextBlock>) = onContentChange(content.copy(blocks = nouveaux))
    fun deplacer(de: Int, vers: Int) = changer(blocs.sans(de).toMutableList().apply { add(vers, blocs[de]) })

    Column(modifier) {
        BarreDesBlocs { bloc ->
            changer(blocs + bloc)
            idChoisi = bloc.id
        }
        Spacer(Modifier.height(8.dp))
        val choisi = blocs.indexOfFirst { it.id == idChoisi }
        (blocs.getOrNull(choisi) as? TextBlock.Paragraph)?.let { paragraphe ->
            BarreDeMiseEnForme(paragraphe.formatting) { forme ->
                changer(blocs.avec(choisi, paragraphe.copy(formatting = forme)))
            }
            Spacer(Modifier.height(8.dp))
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).border(1.dp, Color.LightGray, ARRONDI).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (blocs.isEmpty()) item {
                Text(
                    text = translate("richTextEditor.clickToStart"),
                    color = Color.Gray,
                    style = MaterialTheme.typography.body2,
                    modifier = Modifier.padding(16.dp)
                )
            }
            itemsIndexed(blocs) { i, bloc ->
                key(bloc.id) {
                    CadreDeBloc(
                        choisi = i == choisi,
                        onChoisir = { idChoisi = bloc.id },
                        onMonter = { deplacer(i, i - 1) }.takeIf { i > 0 },
                        onDescendre = { deplacer(i, i + 1) }.takeIf { i < blocs.lastIndex },
                        onSupprimer = {
                            changer(blocs.sans(i))
                            idChoisi = null
                        }
                    ) { EditeurDeBloc(bloc) { changer(blocs.avec(i, it)) } }
                }
            }
        }
    }
}

private fun <T> List<T>.avec(rang: Int, element: T): List<T> = mapIndexed { i, e -> if (i == rang) element else e }

private fun <T> List<T>.sans(rang: Int): List<T> = filterIndexed { i, _ -> i != rang }

/** Boutons qui ajoutent un bloc vide à la fin. */
@Composable
private fun BarreDesBlocs(onAjouter: (TextBlock) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(Color.LightGray.copy(alpha = 0.1f)).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BoutonOutil(Icons.Default.TextFields, "richTextEditor.paragraph") {
            onAjouter(TextBlock.Paragraph(genUUID(), text = ""))
        }
        for (niveau in 1..3) IconButton(onClick = { onAjouter(TextBlock.Heading(genUUID(), niveau, text = "")) }) {
            Text("H$niveau", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        BoutonOutil(Icons.AutoMirrored.Default.List, "richTextEditor.list") {
            onAjouter(TextBlock.ListBlock(genUUID(), items = listOf("")))
        }
        BoutonOutil(Icons.Default.FormatListNumbered, "richTextEditor.orderedList") {
            onAjouter(TextBlock.ListBlock(genUUID(), items = listOf(""), isOrdered = true))
        }
        BoutonOutil(Icons.Default.TableChart, "richTextEditor.table") {
            onAjouter(TextBlock.TableBlock(genUUID(), listOf(nomDeColonne(1), nomDeColonne(2)), listOf(listOf("", ""))))
        }
    }
}

private fun nomDeColonne(numero: Int): String = translate("richTextEditor.columnName", numero.toString())

@Composable
private fun BoutonOutil(
    icone: ImageVector,
    cle: String,
    teinte: Color = LocalContentColor.current.copy(alpha = LocalContentAlpha.current),
    onClick: () -> Unit
) = IconButton(onClick = onClick) { Icon(icone, contentDescription = translate(cle), tint = teinte) }

/** Mise en forme du paragraphe choisi : style, alignement, couleur et taille. */
@Composable
private fun BarreDeMiseEnForme(forme: TextFormatting, onChange: (TextFormatting) -> Unit) {
    @Composable
    fun Bascule(icone: ImageVector, cle: String, active: Boolean, nouvelle: TextFormatting) =
        BoutonOutil(icone, cle, if (active) ACTIF else Color.Gray) { onChange(nouvelle) }

    @Composable
    fun Alignement(icone: ImageVector, cle: String, alignement: TextAlignment) =
        Bascule(icone, cle, forme.alignment == alignement, forme.copy(alignment = alignement))

    Row(
        modifier = Modifier.fillMaxWidth().background(FOND_ACTIF).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Bascule(Icons.Default.FormatBold, "richTextEditor.bold", forme.isBold, forme.copy(isBold = !forme.isBold))
        Bascule(
            Icons.Default.FormatItalic, "richTextEditor.italic", forme.isItalic, forme.copy(isItalic = !forme.isItalic)
        )
        Bascule(
            Icons.Default.FormatUnderlined, "richTextEditor.underline",
            forme.isUnderline, forme.copy(isUnderline = !forme.isUnderline)
        )
        Bascule(
            Icons.Default.FormatStrikethrough, "richTextEditor.strikethrough",
            forme.isStrikethrough, forme.copy(isStrikethrough = !forme.isStrikethrough)
        )
        Separateur()
        Alignement(Icons.AutoMirrored.Default.FormatAlignLeft, "richTextEditor.alignLeft", TextAlignment.LEFT)
        Alignement(Icons.Default.FormatAlignCenter, "richTextEditor.alignCenter", TextAlignment.CENTER)
        Alignement(Icons.AutoMirrored.Default.FormatAlignRight, "richTextEditor.alignRight", TextAlignment.RIGHT)
        Separateur()
        BoutonMenu(
            options = PALETTE,
            aucune = "richTextEditor.noColor",
            onChoix = { onChange(forme.copy(color = it)) },
            bouton = {
                Icon(
                    Icons.Default.ColorLens,
                    contentDescription = translate("richTextEditor.color"),
                    tint = if (forme.color != null) ACTIF else Color.Gray
                )
            }
        ) { couleur ->
            Box(Modifier.size(20.dp).background(Color(couleur.drop(1).toLong(16) or 0xFF000000)))
            Spacer(Modifier.width(8.dp))
            Text(couleur)
        }
        BoutonMenu(
            options = TAILLES,
            aucune = "richTextEditor.defaultSize",
            onChoix = { onChange(forme.copy(fontSize = it)) },
            bouton = {
                Text(
                    text = (forme.fontSize ?: 12).toString(),
                    fontSize = 14.sp,
                    color = if (forme.fontSize != null) ACTIF else Color.Gray
                )
            }
        ) { taille ->
            Text(translate("auto.components.richtexteditor.arg_pt", taille.toString()), fontSize = taille.sp)
        }
    }
}

@Composable
private fun Separateur() = Box(Modifier.width(1.dp).height(24.dp).background(Color.Gray))

/** Bouton qui déroule des [options], après celle ([aucune], clé de traduction) qui revient à la valeur par défaut. */
@Composable
private fun <T> BoutonMenu(
    options: List<T>,
    aucune: String,
    onChoix: (T?) -> Unit,
    bouton: @Composable () -> Unit,
    option: @Composable (T) -> Unit
) {
    var ouvert by remember { mutableStateOf(false) }
    fun choisir(valeur: T?) {
        onChoix(valeur)
        ouvert = false
    }
    Box {
        IconButton(onClick = { ouvert = true }, content = bouton)
        MenuListe(ouvert, onFermer = { ouvert = false }) {
            DropdownMenuItem(onClick = { choisir(null) }) { Text(translate(aucune), color = Color.Gray) }
            options.forEach { valeur -> DropdownMenuItem(onClick = { choisir(valeur) }) { option(valeur) } }
        }
    }
}

/** Cadre d'un bloc ; choisi, il montre de quoi le déplacer et le supprimer. */
@Composable
private fun CadreDeBloc(
    choisi: Boolean,
    onChoisir: () -> Unit,
    onMonter: (() -> Unit)?,
    onDescendre: (() -> Unit)?,
    onSupprimer: () -> Unit,
    contenu: @Composable () -> Unit
) {
    Column(
        Modifier.fillMaxWidth()
            .background(if (choisi) FOND_ACTIF else Color.Transparent, ARRONDI)
            .border(1.dp, if (choisi) ACTIF else Color.LightGray, ARRONDI)
            .clickable(onClick = onChoisir)
            .padding(8.dp)
    ) {
        contenu()
        if (choisi) Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row {
                onMonter?.let { BoutonOutil(Icons.Default.KeyboardArrowUp, "richTextEditor.moveUp", ACTIF, it) }
                onDescendre?.let { BoutonOutil(Icons.Default.KeyboardArrowDown, "richTextEditor.moveDown", ACTIF, it) }
            }
            BoutonOutil(Icons.Default.Delete, General.DELETE, VetNutriColors.Error, onSupprimer)
        }
    }
}

@Composable
private fun EditeurDeBloc(bloc: TextBlock, onChange: (TextBlock) -> Unit) {
    when (bloc) {
        is TextBlock.Paragraph -> ChampDeBloc(
            valeur = bloc.text,
            indication = translate("richTextEditor.paragraphPlaceholder"),
            style = TextStyle(fontSize = 14.sp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp)
        ) { onChange(bloc.copy(text = it)) }
        is TextBlock.Heading -> EditeurDeTitre(bloc, onChange)
        is TextBlock.ListBlock -> EditeurDeListe(bloc, onChange)
        is TextBlock.TableBlock -> EditeurDeTableau(bloc, onChange)
        is TextBlock.RawHtml -> Text(
            translate("richTextEditor.rawHtmlBlock"),
            color = Color.Gray,
            style = MaterialTheme.typography.caption
        )
    }
}

/** Texte sans cadre ; [indication] en gris tant qu'il est vide. */
@Composable
private fun ChampDeBloc(
    valeur: String,
    indication: String,
    style: TextStyle,
    modifier: Modifier,
    tailleIndication: TextUnit = TextUnit.Unspecified,
    onChange: (String) -> Unit
) = BasicTextField(
    value = valeur,
    onValueChange = onChange,
    modifier = modifier,
    textStyle = style,
    decorationBox = { champ ->
        if (valeur.isEmpty()) Text(indication, color = Color.Gray, fontSize = tailleIndication)
        champ()
    }
)

@Composable
private fun EditeurDeTitre(bloc: TextBlock.Heading, onChange: (TextBlock) -> Unit) {
    val niveau = bloc.level.toString()
    val taille = when (bloc.level) {
        1 -> 24.sp
        2 -> 20.sp
        3 -> 18.sp
        else -> 16.sp
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(translate("auto.components.richtexteditor.h_arg", niveau), fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        ChampDeBloc(
            valeur = bloc.text,
            indication = translate("richTextEditor.headingPlaceholder", niveau),
            style = TextStyle(fontSize = taille, fontWeight = FontWeight.Bold),
            modifier = Modifier.weight(1f).heightIn(min = 40.dp)
        ) { onChange(bloc.copy(text = it)) }
    }
}

@Composable
private fun TitreDeBloc(cle: String) =
    Text(translate(cle), fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))

@Composable
private fun EditeurDeListe(bloc: TextBlock.ListBlock, onChange: (TextBlock) -> Unit) {
    fun changer(items: List<String>) = onChange(bloc.copy(items = items))
    Column(Modifier.fillMaxWidth()) {
        TitreDeBloc(if (bloc.isOrdered) "richTextEditor.orderedList" else "richTextEditor.bulletList")
        bloc.items.forEachIndexed { i, element ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text(if (bloc.isOrdered) "${i + 1}." else "•", modifier = Modifier.padding(end = 8.dp))
                ChampDeBloc(
                    valeur = element,
                    indication = translate("richTextEditor.listItemPlaceholder"),
                    style = TextStyle(fontSize = 14.sp),
                    modifier = Modifier.weight(1f)
                ) { changer(bloc.items.avec(i, it)) }
                if (bloc.items.size > 1) IconButton(
                    onClick = { changer(bloc.items.sans(i)) },
                    modifier = Modifier.size(24.dp)
                ) { Icon(Icons.Default.Close, translate(General.DELETE), tint = VetNutriColors.Error) }
            }
        }
        TextButton(onClick = { changer(bloc.items + "") }, modifier = Modifier.padding(top = 8.dp)) {
            Icon(Icons.Default.Add, translate(General.ADD))
            Spacer(Modifier.width(4.dp))
            Text(translate("richTextEditor.addItem"))
        }
    }
}

@Composable
private fun EditeurDeTableau(bloc: TextBlock.TableBlock, onChange: (TextBlock) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        TitreDeBloc("richTextEditor.table")
        LigneDeTableau(bloc.headers, "richTextEditor.header", FontWeight.Bold) { onChange(bloc.copy(headers = it)) }
        bloc.rows.forEachIndexed { i, ligne ->
            LigneDeTableau(ligne, "richTextEditor.cell") { onChange(bloc.copy(rows = bloc.rows.avec(i, it))) }
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = {
                    val entetes = bloc.headers + nomDeColonne(bloc.headers.size + 1)
                    onChange(bloc.copy(headers = entetes, rows = bloc.rows.map { it + "" }))
                }
            ) {
                Icon(Icons.Default.Add, translate("richTextEditor.addColumn"))
                Text(translate("richTextEditor.column"))
            }
            TextButton(onClick = { onChange(bloc.copy(rows = bloc.rows.plusElement(bloc.headers.map { "" }))) }) {
                Icon(Icons.Default.Add, translate("richTextEditor.addRow"))
                Text(translate("richTextEditor.row"))
            }
        }
    }
}

/** Cellules d'une ligne, à largeurs égales ; [indication] est la clé du texte des cellules vides. */
@Composable
private fun LigneDeTableau(
    cellules: List<String>,
    indication: String,
    graisse: FontWeight? = null,
    onChange: (List<String>) -> Unit
) {
    Row(Modifier.fillMaxWidth()) {
        cellules.forEachIndexed { i, cellule ->
            ChampDeBloc(
                valeur = cellule,
                indication = translate(indication),
                style = TextStyle(fontSize = 12.sp, fontWeight = graisse),
                modifier = Modifier.weight(1f).border(1.dp, Color.LightGray).padding(4.dp),
                tailleIndication = 12.sp
            ) { onChange(cellules.avec(i, it)) }
        }
    }
}
