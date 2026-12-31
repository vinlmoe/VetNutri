package fr.vetbrain.vetnutri_mp.Export

import fr.vetbrain.vetnutri_mp.Utils.echapperHtml
import fr.vetbrain.vetnutri_mp.Utils.enHtml

/** Écrit en HTML le contenu mis en forme d'un conseil. */
object HtmlSectionParser {

    /** Conseil à insérer dans un document ; son titre n'y figure pas. */
    fun parseSectionToHtmlForExport(section: HtmlSection): String {
        val id = section.id.echapperHtml()
        return """
            <div class='html-section' data-section-id='$id' data-category='${section.category}'>
                <div class='section-content'>
                    ${parseContentToHtml(section.content)}
                </div>
            </div>
        """.trimIndent()
    }

    /** Contenu seul, un bloc par ligne. */
    fun parseContentToHtml(content: RichTextContent): String = content.blocks.joinToString("\n") { bloc ->
        when (bloc) {
            is TextBlock.Paragraph -> "<p>${misEnForme(bloc.text, bloc.formatting)}</p>"
            is TextBlock.Heading -> bloc.level.coerceIn(1, 6).let { "<h$it>${bloc.text.enHtml()}</h$it>" }
            is TextBlock.ListBlock -> liste(bloc)
            is TextBlock.TableBlock -> tableau(bloc)
            // HTML brut : peut venir d'un conseil écrit par quelqu'un d'autre.
            is TextBlock.RawHtml -> AssainisseurHtml.assainir(bloc.html)
        }
    }

    private fun liste(bloc: TextBlock.ListBlock): String {
        val balise = if (bloc.isOrdered) "ol" else "ul"
        return bloc.items.joinToString("\n", "<$balise>", "</$balise>") { "<li>${it.enHtml()}</li>" }
    }

    private fun tableau(bloc: TextBlock.TableBlock): String {
        val entetes = bloc.headers.joinToString("") { "<th>${it.enHtml()}</th>" }
        val lignes = bloc.rows.joinToString("\n") { ligne ->
            ligne.joinToString("", "<tr>", "</tr>") { "<td>${it.enHtml()}</td>" }
        }
        return """
            <table>
                <thead><tr>$entetes</tr></thead>
                <tbody>$lignes</tbody>
            </table>
        """.trimIndent()
    }

    private fun misEnForme(texte: String, forme: TextFormatting): String {
        var html = texte.enHtml()
        if (forme.isBold) html = "<strong>$html</strong>"
        if (forme.isItalic) html = "<em>$html</em>"
        if (forme.isUnderline) html = "<u>$html</u>"
        if (forme.isStrikethrough) html = "<del>$html</del>"
        // Valeur d'un fichier ou d'un conseil partagé : contrôlée avant d'entrer dans un attribut style
        val couleur = AssainisseurHtml.couleurSure(forme.color)?.let { "color: $it" }
        if (couleur != null) html = "<span style='$couleur'>$html</span>"
        if (forme.fontSize != null) {
            val style = listOfNotNull("font-size: ${forme.fontSize}pt", couleur).joinToString("; ")
            html = "<span style='$style'>$html</span>"
        }
        return html
    }
}
