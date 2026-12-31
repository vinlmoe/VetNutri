package fr.vetbrain.vetnutri_mp.Export

import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.serialization.Serializable

/** Conseil mis en forme, réutilisable d'un document à l'autre. */
@Serializable
data class HtmlSection(
    val id: String,
    val title: String,
    val content: RichTextContent,
    val category: SectionCategory = SectionCategory.GENERAL,
    val tags: List<String> = emptyList(),
    val createdAt: Instant = Clock.System.now(),
    val updatedAt: Instant = Clock.System.now(),
    val isTemplate: Boolean = false,
    val priority: Int = 0,
    val isActive: Boolean = true,
    val targetSpecies: List<String> = emptyList(),
    val targetAgeGroups: List<String> = emptyList(),
    val usageCount: Int = 0,
    val lastUsed: Instant? = null
)

/** Catégorie d'un conseil ; son nom est écrit dans les exports. */
@Serializable
enum class SectionCategory {
    GENERAL,
    INTRODUCTION,
    CONCLUSION,
    CONSEILS,
    RECOMMANDATIONS,
    NOTES,
    CUSTOM,
    CONSEIL_NUTRITIONNEL,
    CONSEIL_HYGIENE,
    CONSEIL_COMPORTEMENT,
    CONSEIL_SANTE,
    CONSEIL_REPRODUCTION,
    CONSEIL_ALIMENTATION,
    CONSEIL_ACTIVITE,
    CONSEIL_PREVENTION
}

/** Texte mis en forme, bloc par bloc. */
@Serializable
data class RichTextContent(val blocks: List<TextBlock> = emptyList())

/** Bloc d'un texte mis en forme. */
@Serializable
sealed class TextBlock {
    abstract val id: String

    /** Paragraphe, dont la mise en forme vaut pour tout le texte. */
    @Serializable
    data class Paragraph(
        override val id: String,
        val text: String,
        val formatting: TextFormatting = TextFormatting()
    ) : TextBlock()

    /** Titre, de niveau 1 à 6 (h1 à h6). */
    @Serializable
    data class Heading(override val id: String, val level: Int, val text: String) : TextBlock()

    /** Liste à puces ou numérotée. */
    @Serializable
    data class ListBlock(
        override val id: String,
        val items: List<String>,
        val isOrdered: Boolean = false
    ) : TextBlock()

    /** Tableau à une ligne d'en-têtes. */
    @Serializable
    data class TableBlock(
        override val id: String,
        val headers: List<String>,
        val rows: List<List<String>>
    ) : TextBlock()

    /** HTML d'un import, assaini à l'écriture du document. */
    @Serializable
    data class RawHtml(override val id: String, val html: String) : TextBlock()
}

/** Mise en forme d'un paragraphe. [fontSize] en points et [color] en hexadécimal ; null : valeur par défaut. */
@Serializable
data class TextFormatting(
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val isStrikethrough: Boolean = false,
    val fontSize: Int? = null,
    val color: String? = null,
    val alignment: TextAlignment = TextAlignment.LEFT
)

/** Alignement d'un paragraphe. */
@Serializable
enum class TextAlignment {
    LEFT,
    CENTER,
    RIGHT,
    JUSTIFY
}
