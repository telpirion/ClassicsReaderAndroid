package com.ericmschmidt.classicsreader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ericmschmidt.classicsreader.reader.EpubBlock
import com.ericmschmidt.classicsreader.reader.EpubChapterDocument
import com.ericmschmidt.classicsreader.reader.EpubInline
import com.ericmschmidt.classicsreader.reader.EpubParagraphStyle
import com.ericmschmidt.classicsreader.reader.SelectionWordCleaner

private const val LINK_TAG = "epub_href"

/**
 * Pure Compose Multiplatform EPUB 3.3 chapter renderer supporting headings, prose, verse line
 * numbers, drama speakers/stage directions, horizontally scrollable grammar paradigm tables,
 * clickable cross-references, and single-click word dictionary lookup.
 */
@Composable
fun EpubChapterView(
    chapter: EpubChapterDocument,
    listState: LazyListState,
    textSizeSp: Int,
    onLinkClick: (String) -> Unit,
    onLookupWord: ((String) -> Unit)? = null,
    onAddNoteForBlock: ((excerpt: String, anchorId: String?) -> Unit)? = null,
    highlightedAnchorId: String? = null,
    modifier: Modifier = Modifier,
) {
    val bodySize = textSizeSp.coerceIn(12, 36).sp
    val lineHeight = (textSizeSp.coerceIn(12, 36) * 1.6f).sp
    val primaryColor = MaterialTheme.colorScheme.primary
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val highlightBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)

    SelectionContainer {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = modifier.fillMaxSize(),
        ) {
            itemsIndexed(
                items = chapter.blocks,
                key = { idx, block -> "${chapter.filename}:$idx:${block.anchorIds.firstOrNull().orEmpty()}" },
            ) { _, block ->
                val isHighlighted = highlightedAnchorId != null && highlightedAnchorId in block.anchorIds
                val blockModifier = if (isHighlighted) {
                    Modifier
                        .fillMaxWidth()
                        .background(highlightBg, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                } else {
                    Modifier.fillMaxWidth()
                }

                when (block) {
                    is EpubBlock.Heading -> {
                        val headingSp = when (block.level) {
                            1 -> (textSizeSp + 8).coerceAtLeast(24).sp
                            2 -> (textSizeSp + 4).coerceAtLeast(20).sp
                            else -> (textSizeSp + 2).coerceAtLeast(18).sp
                        }
                        val annotated = remember(block.spans, primaryColor, mutedColor) {
                            buildEpubAnnotatedString(block.spans, primaryColor, mutedColor)
                        }
                        Text(
                            text = annotated,
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontSize = headingSp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Serif,
                                lineHeight = (headingSp.value * 1.3f).sp,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = blockModifier.padding(top = if (block.level == 1) 8.dp else 12.dp, bottom = 4.dp),
                        )
                    }

                    is EpubBlock.Paragraph -> {
                        val annotated = remember(block.spans, primaryColor, mutedColor) {
                            buildEpubAnnotatedString(block.spans, primaryColor, mutedColor)
                        }
                        val plainText = remember(annotated) { annotated.text }
                        val paraStyle = when (block.style) {
                            EpubParagraphStyle.SPEAKER -> MaterialTheme.typography.titleSmall.copy(
                                fontSize = bodySize,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Serif,
                            )
                            EpubParagraphStyle.STAGE -> MaterialTheme.typography.bodyMedium.copy(
                                fontSize = (textSizeSp - 1).coerceAtLeast(12).sp,
                                fontStyle = FontStyle.Italic,
                                fontFamily = FontFamily.Serif,
                                color = mutedColor,
                            )
                            else -> MaterialTheme.typography.bodyLarge.copy(
                                fontSize = bodySize,
                                lineHeight = lineHeight,
                                fontFamily = FontFamily.Serif,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        val indentModifier = when (block.style) {
                            EpubParagraphStyle.BLOCKQUOTE -> blockModifier.padding(start = 20.dp)
                            EpubParagraphStyle.LIST_ITEM -> blockModifier.padding(start = 16.dp)
                            else -> blockModifier
                        }

                        Row(
                            modifier = indentModifier,
                            verticalAlignment = Alignment.Top,
                        ) {
                            if (block.style == EpubParagraphStyle.POEM_LINE) {
                                Text(
                                    text = block.lineNumber.orEmpty(),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontSize = 12.sp,
                                        color = mutedColor,
                                    ),
                                    modifier = Modifier
                                        .width(40.dp)
                                        .padding(top = 4.dp, end = 8.dp),
                                )
                            } else if (block.style == EpubParagraphStyle.LIST_ITEM) {
                                Text(
                                    text = "• ",
                                    style = paraStyle,
                                    color = primaryColor,
                                )
                            }

                            @Suppress("DEPRECATION")
                            ClickableText(
                                text = annotated,
                                style = paraStyle,
                                modifier = Modifier.weight(1f),
                                onClick = { offset ->
                                    val link = annotated.getStringAnnotations(LINK_TAG, offset, offset).firstOrNull()
                                    if (link != null) {
                                        onLinkClick(link.item)
                                    } else if (onLookupWord != null) {
                                        val word = extractWordAt(plainText, offset)
                                        val cleaned = SelectionWordCleaner.clean(word)
                                        if (cleaned.length >= 2) {
                                            onLookupWord(cleaned)
                                        }
                                    }
                                },
                            )

                            if (onAddNoteForBlock != null && plainText.length > 4) {
                                Text(
                                    text = "+",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = mutedColor.copy(alpha = 0.6f),
                                    modifier = Modifier
                                        .padding(start = 6.dp, top = 2.dp)
                                        .clickable {
                                            val excerpt = plainText.take(140)
                                            onAddNoteForBlock(excerpt, block.anchorIds.firstOrNull())
                                        }
                                        .padding(horizontal = 4.dp),
                                )
                            }
                        }
                    }

                    is EpubBlock.Table -> {
                        val hScroll = rememberScrollState()
                        val borderColor = MaterialTheme.colorScheme.outlineVariant
                        val headerBg = MaterialTheme.colorScheme.surfaceContainerHigh
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, borderColor),
                            modifier = blockModifier.padding(vertical = 6.dp),
                        ) {
                            Column(modifier = Modifier.horizontalScroll(hScroll)) {
                                for (row in block.rows) {
                                    Row(
                                        modifier = Modifier
                                            .background(
                                                if (row.cells.all { it.isHeader }) headerBg else Color.Transparent,
                                            ),
                                    ) {
                                        for (cell in row.cells) {
                                            val cellText = remember(cell.spans, primaryColor, mutedColor) {
                                                buildEpubAnnotatedString(cell.spans, primaryColor, mutedColor)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .widthIn(min = (110 * cell.colSpan).dp, max = (280 * cell.colSpan).dp)
                                                    .border(0.5.dp, borderColor)
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                            ) {
                                                Text(
                                                    text = cellText,
                                                    style = MaterialTheme.typography.bodyMedium.copy(
                                                        fontSize = (textSizeSp - 2).coerceAtLeast(13).sp,
                                                        fontWeight = if (cell.isHeader) FontWeight.SemiBold else FontWeight.Normal,
                                                        fontFamily = FontFamily.Serif,
                                                    ),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is EpubBlock.Divider -> {
                        HorizontalDivider(modifier = blockModifier.padding(vertical = 8.dp))
                    }
                }
            }
            item { Spacer(Modifier.height(40.dp)) }
        }
    }
}

private fun buildEpubAnnotatedString(
    spans: List<EpubInline>,
    primaryColor: Color,
    mutedColor: Color,
): AnnotatedString = buildAnnotatedString {
    for (inline in spans) {
        when (inline) {
            EpubInline.LineBreak -> append('\n')
            is EpubInline.Run -> {
                val start = length
                val style = SpanStyle(
                    fontWeight = when {
                        inline.bold || inline.isSectionNum -> FontWeight.Bold
                        inline.isMilestone -> FontWeight.SemiBold
                        else -> null
                    },
                    fontStyle = if (inline.italic) FontStyle.Italic else null,
                    baselineShift = when {
                        inline.superscript || inline.isMilestone -> BaselineShift.Superscript
                        inline.subscript -> BaselineShift.Subscript
                        else -> null
                    },
                    fontSize = when {
                        inline.isMilestone || inline.superscript || inline.subscript -> 12.sp
                        else -> androidx.compose.ui.unit.TextUnit.Unspecified
                    },
                    color = when {
                        inline.linkHref != null -> primaryColor
                        inline.isSectionNum -> primaryColor
                        inline.isMilestone -> mutedColor
                        else -> Color.Unspecified
                    },
                    textDecoration = if (inline.linkHref != null) TextDecoration.Underline else null,
                )
                pushStyle(style)
                append(inline.text)
                pop()
                val href = inline.linkHref
                if (href != null) {
                    addStringAnnotation(tag = LINK_TAG, annotation = href, start = start, end = length)
                }
            }
        }
    }
}

private fun extractWordAt(text: String, offset: Int): String {
    if (text.isEmpty()) return ""
    val idx = offset.coerceIn(0, text.lastIndex)
    var start = idx
    while (start > 0 && !text[start - 1].isWhitespace()) start--
    var end = idx
    while (end < text.length && !text[end].isWhitespace()) end++
    return text.substring(start, end)
}
