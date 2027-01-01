package com.ericmschmidt.classicsreader.reader

/** Semantic paragraph presentation variants emitted by the Classics Reader EPUB 3.3 pipeline. */
enum class EpubParagraphStyle {
    BODY,
    POEM_LINE,
    SPEAKER,
    STAGE,
    BLOCKQUOTE,
    LIST_ITEM,
}

/** Inline styled run inside an [EpubBlock]. */
sealed interface EpubInline {
    data class Run(
        val text: String,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val superscript: Boolean = false,
        val subscript: Boolean = false,
        val isMilestone: Boolean = false,
        val isSectionNum: Boolean = false,
        val linkHref: String? = null,
    ) : EpubInline

    data object LineBreak : EpubInline
}

/** Table cell inside a grammar paradigm table. */
data class EpubTableCell(
    val spans: List<EpubInline>,
    val isHeader: Boolean = false,
    val colSpan: Int = 1,
)

data class EpubTableRow(
    val cells: List<EpubTableCell>,
)

/** Renderable block element in a parsed EPUB chapter, preserving all canonical anchor IDs. */
sealed interface EpubBlock {
    val anchorIds: List<String>

    data class Heading(
        val level: Int,
        val spans: List<EpubInline>,
        override val anchorIds: List<String> = emptyList(),
    ) : EpubBlock

    data class Paragraph(
        val spans: List<EpubInline>,
        val style: EpubParagraphStyle = EpubParagraphStyle.BODY,
        val lineNumber: String? = null,
        override val anchorIds: List<String> = emptyList(),
    ) : EpubBlock

    data class Table(
        val rows: List<EpubTableRow>,
        override val anchorIds: List<String> = emptyList(),
    ) : EpubBlock

    data class Divider(
        override val anchorIds: List<String> = emptyList(),
    ) : EpubBlock
}

/** Parsed EPUB chapter with O(1) lookup from canonical anchor ID (`b1-c2-s3`, `s145`) to block index. */
data class EpubChapterDocument(
    val filename: String,
    val title: String,
    val blocks: List<EpubBlock>,
    val anchorToBlockIndex: Map<String, Int>,
) {
    fun firstAnchorAtOrAfter(blockIndex: Int): String? {
        if (blocks.isEmpty()) return null
        val start = blockIndex.coerceIn(0, blocks.lastIndex)
        for (i in start..blocks.lastIndex) {
            val anchor = blocks[i].anchorIds.firstOrNull()
            if (anchor != null) return anchor
        }
        for (i in start downTo 0) {
            val anchor = blocks[i].anchorIds.firstOrNull()
            if (anchor != null) return anchor
        }
        return null
    }
}
