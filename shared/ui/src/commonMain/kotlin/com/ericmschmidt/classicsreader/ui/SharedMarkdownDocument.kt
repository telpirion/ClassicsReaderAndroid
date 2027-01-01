package com.ericmschmidt.classicsreader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

private sealed interface SharedMdBlock {
    data class Heading(val level: Int, val text: String) : SharedMdBlock
    data class Paragraph(val text: String) : SharedMdBlock
    data class BulletItem(val indentLevel: Int, val text: String) : SharedMdBlock
}

private val MD_HEADING_REGEX = Regex("^(#{1,3})\\s+(.*)$")
private val MD_BULLET_REGEX = Regex("^(\\s*)[*+-]\\s+(.*)$")
private val MD_INLINE_REGEX = Regex("\\*\\*(.+?)\\*\\*|_(.+?)_|\\*(.+?)\\*|\\[([^\\]]+)]\\(((?:[^()]|\\([^()]*\\))+)\\)")

private fun parseSharedMarkdownBlocks(markdown: String): List<SharedMdBlock> {
    val blocks = mutableListOf<SharedMdBlock>()
    val lines = markdown.replace("\r\n", "\n").lines()
    var index = 0
    while (index < lines.size) {
        val rawLine = lines[index]
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) {
            index++
            continue
        }
        val heading = MD_HEADING_REGEX.matchEntire(trimmed)
        if (heading != null) {
            blocks += SharedMdBlock.Heading(heading.groupValues[1].length, heading.groupValues[2].trim())
            index++
            continue
        }
        val bullet = MD_BULLET_REGEX.matchEntire(rawLine)
        if (bullet != null) {
            val indent = bullet.groupValues[1].length / 2
            val buf = StringBuilder(bullet.groupValues[2].trim())
            index++
            while (index < lines.size) {
                val next = lines[index]
                val nextTrim = next.trim()
                if (nextTrim.isEmpty() || MD_HEADING_REGEX.matches(nextTrim) || MD_BULLET_REGEX.matches(next)) break
                buf.append(' ').append(nextTrim)
                index++
            }
            blocks += SharedMdBlock.BulletItem(indent, buf.toString())
            continue
        }
        val buf = StringBuilder(trimmed)
        index++
        while (index < lines.size) {
            val next = lines[index]
            val nextTrim = next.trim()
            if (nextTrim.isEmpty() || MD_HEADING_REGEX.matches(nextTrim) || MD_BULLET_REGEX.matches(next)) break
            buf.append(' ').append(nextTrim)
            index++
        }
        blocks += SharedMdBlock.Paragraph(buf.toString())
    }
    return blocks
}

private fun buildSharedInlineMarkdown(text: String, linkColor: Color): AnnotatedString {
    val linkStyles = TextLinkStyles(
        style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline),
    )
    return buildAnnotatedString {
        var cursor = 0
        for (match in MD_INLINE_REGEX.findAll(text)) {
            if (match.range.first > cursor) append(text.substring(cursor, match.range.first))
            when {
                match.groups[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(match.groupValues[1]) }
                match.groups[2] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(match.groupValues[2]) }
                match.groups[3] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(match.groupValues[3]) }
                match.groups[4] != null -> {
                    val label = match.groupValues[4]
                    val url = match.groupValues[5]
                    withLink(LinkAnnotation.Url(url = url, styles = linkStyles)) { append(label) }
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) append(text.substring(cursor))
    }
}

/** Pure Compose Multiplatform Markdown document viewer for Help & About screens. */
@Composable
fun SharedMarkdownDocument(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseSharedMarkdownBlocks(markdown) }
    val linkColor = MaterialTheme.colorScheme.primary

    SelectionContainer {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            for (block in blocks) {
                when (block) {
                    is SharedMdBlock.Heading -> {
                        val style = when (block.level) {
                            1 -> MaterialTheme.typography.headlineSmall
                            2 -> MaterialTheme.typography.titleLarge
                            else -> MaterialTheme.typography.titleMedium
                        }
                        Text(
                            text = buildSharedInlineMarkdown(block.text, linkColor),
                            style = style,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    is SharedMdBlock.Paragraph -> {
                        Text(
                            text = buildSharedInlineMarkdown(block.text, linkColor),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    is SharedMdBlock.BulletItem -> {
                        Row(modifier = Modifier.padding(start = (block.indentLevel * 16).dp)) {
                            Text(
                                text = "• ",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = buildSharedInlineMarkdown(block.text, linkColor),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}
