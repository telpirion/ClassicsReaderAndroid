package com.ericmschmidt.classicsreader.info

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownDocumentTest {

    @Test
    fun parseMarkdownBlocks_handlesHeadingsWrappedParagraphsAndNestedBullets() {
        val sample = """
            # Help

            First line
            second line.

            ## Usage
            * Tap **next**
              wrapped bullet.
              + Nested item
        """.trimIndent()

        val blocks = parseMarkdownBlocks(sample)
        assertEquals(
            listOf(
                MarkdownBlock.Heading(1, "Help"),
                MarkdownBlock.Paragraph("First line second line."),
                MarkdownBlock.Heading(2, "Usage"),
                MarkdownBlock.BulletItem(0, "Tap **next** wrapped bullet."),
                MarkdownBlock.BulletItem(1, "Nested item"),
            ),
            blocks,
        )
    }

    @Test
    fun buildInlineMarkdown_stylesBoldItalicAndHttpsLinksOnly() {
        val parsed = buildInlineMarkdown(
            text = "See _Latin_ and **Greek** at [Perseus](https://www.perseus.tufts.edu) or [bad](javascript:alert(1)).",
            linkColor = Color.Blue,
        )

        assertEquals("See Latin and Greek at Perseus or bad.", parsed.text)
        assertTrue(parsed.spanStyles.any { it.item.fontStyle == FontStyle.Italic })
        assertTrue(parsed.spanStyles.any { it.item.fontWeight == FontWeight.Bold })
        val links = parsed.getLinkAnnotations(0, parsed.length)
        assertEquals(1, links.size)
        assertEquals("https://www.perseus.tufts.edu", (links.single().item as LinkAnnotation.Url).url)
    }
}
