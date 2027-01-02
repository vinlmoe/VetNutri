package fr.vetbrain.vetnutri_mp.Export

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** L'identifiant d'une section est échappé : pas d'attribut injecté à l'export. */
class HtmlSectionParserTest {

    @Test
    fun identifiantEchappe() {
        val section = HtmlSection(
            id = "x' onmouseover='alert(1)",
            title = "Conseil",
            content = RichTextContent()
        )
        val html = HtmlSectionParser.parseSectionToHtmlForExport(section)
        assertFalse("' onmouseover=" in html, html)
        assertTrue("data-section-id='x&#39; onmouseover=&#39;alert(1)'" in html, html)
    }
}
