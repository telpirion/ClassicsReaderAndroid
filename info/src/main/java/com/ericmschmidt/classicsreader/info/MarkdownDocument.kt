package com.ericmschmidt.classicsreader.info

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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

internal sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class BulletItem(val indentLevel: Int, val text: String) : MarkdownBlock
}

private val HEADING_REGEX = Regex("^(#{1,3})\\s+(.*)$")
private val BULLET_REGEX = Regex("^(\\s*)[*+-]\\s+(.*)$")
private val INLINE_TOKEN_REGEX = Regex("\\*\\*(.+?)\\*\\*|_(.+?)_|\\*(.+?)\\*|\\[([^\\]]+)]\\(((?:[^()]|\\([^()]*\\))+)\\)")

internal fun parseMarkdownBlocks(markdown: String): List<MarkdownBlock> {
    val blocks = mutableListOf<MarkdownBlock>()
    val lines = markdown.replace("\r\n", "\n").lines()
    var index = 0

    while (index < lines.size) {
        val rawLine = lines[index]
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty()) {
            index++
            continue
        }

        val headingMatch = HEADING_REGEX.matchEntire(trimmed)
        if (headingMatch != null) {
            blocks += MarkdownBlock.Heading(
                level = headingMatch.groupValues[1].length,
                text = headingMatch.groupValues[2].trim(),
            )
            index++
            continue
        }

        val bulletMatch = BULLET_REGEX.matchEntire(rawLine)
        if (bulletMatch != null) {
            val indentLevel = bulletMatch.groupValues[1].length / 2
            val buffer = StringBuilder(bulletMatch.groupValues[2].trim())
            index++
            while (index < lines.size) {
                val nextRaw = lines[index]
                val nextTrimmed = nextRaw.trim()
                if (nextTrimmed.isEmpty() ||
                    HEADING_REGEX.matches(nextTrimmed) ||
                    BULLET_REGEX.matches(nextRaw)
                ) {
                    break
                }
                buffer.append(' ').append(nextTrimmed)
                index++
            }
            blocks += MarkdownBlock.BulletItem(indentLevel, buffer.toString())
            continue
        }

        val buffer = StringBuilder(trimmed)
        index++
        while (index < lines.size) {
            val nextRaw = lines[index]
            val nextTrimmed = nextRaw.trim()
            if (nextTrimmed.isEmpty() ||
                HEADING_REGEX.matches(nextTrimmed) ||
                BULLET_REGEX.matches(nextRaw)
            ) {
                break
            }
            buffer.append(' ').append(nextTrimmed)
            index++
        }
        blocks += MarkdownBlock.Paragraph(buffer.toString())
    }

    return blocks
}

internal fun buildInlineMarkdown(text: String, linkColor: Color): AnnotatedString {
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = linkColor,
            textDecoration = TextDecoration.Underline,
        ),
    )
    return buildAnnotatedString {
        var cursor = 0
        for (match in INLINE_TOKEN_REGEX.findAll(text)) {
            if (match.range.first > cursor) {
                append(text.substring(cursor, match.range.first))
            }
            when {
                match.groups[1] != null -> {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(match.groupValues[1])
                    }
                }
                match.groups[2] != null -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(match.groupValues[2])
                    }
                }
                match.groups[3] != null -> {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(match.groupValues[3])
                    }
                }
                match.groups[4] != null -> {
                    val label = match.groupValues[4]
                    val url = match.groupValues[5].trim()
                    if (url.startsWith("https://") || url.startsWith("http://")) {
                        withLink(LinkAnnotation.Url(url = url, styles = linkStyles)) {
                            append(label)
                        }
                    } else {
                        append(label)
                    }
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            append(text.substring(cursor))
        }
    }
}

/**
 * Lightweight Compose renderer for the simple Markdown documents shipped in `:info`.
 * Supports headings (`#`–`###`), wrapped paragraphs, nested bullets (`*`, `+`, `-`),
 * `**bold**`, `_italic_` / `*italic*`, and HTTP(S) links.
 */
@Composable
fun MarkdownDocument(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val linkColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.headlineMedium
                        2 -> MaterialTheme.typography.titleLarge
                        else -> MaterialTheme.typography.titleMedium
                    }
                    val topPadding = if (block.level == 1) 0.dp else 8.dp
                    Text(
                        text = buildInlineMarkdown(block.text, linkColor),
                        style = style,
                        modifier = Modifier.padding(top = topPadding),
                    )
                }
                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = buildInlineMarkdown(block.text, linkColor),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                is MarkdownBlock.BulletItem -> {
                    val bullet = if (block.indentLevel == 0) "•" else "◦"
                    Row(
                        modifier = Modifier.padding(start = (block.indentLevel * 16 + 4).dp),
                    ) {
                        Text(
                            text = "$bullet  ",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = buildInlineMarkdown(block.text, linkColor),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            }
        }
    }
}
