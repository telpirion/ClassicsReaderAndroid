package com.ericmschmidt.classicsreader.desktop

import com.ericmschmidt.classicsreader.reader.AnchorIndex
import com.ericmschmidt.classicsreader.reader.AnchorSyncHelper
import com.ericmschmidt.classicsreader.reader.EpubBlock
import com.ericmschmidt.classicsreader.reader.EpubChapterDocument
import com.ericmschmidt.classicsreader.reader.EpubInline
import com.ericmschmidt.classicsreader.reader.EpubParagraphStyle
import com.ericmschmidt.classicsreader.reader.EpubTableCell
import com.ericmschmidt.classicsreader.reader.EpubTableRow
import com.ericmschmidt.classicsreader.reader.GrammarSectionIndex
import com.ericmschmidt.classicsreader.reader.OpenedPublication
import com.ericmschmidt.classicsreader.reader.PublicationRepository
import com.ericmschmidt.classicsreader.reader.ReaderSource
import com.ericmschmidt.classicsreader.reader.ReaderTocItem
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/** Desktop [OpenedPublication] retaining chapter hrefs and on-demand parsed [EpubChapterDocument]s. */
class DesktopOpenedPublication(
    private val epubFile: File,
    private val opfDir: String,
    override val title: String,
    override val author: String,
    private val spineHrefs: List<String>,
    override val tableOfContents: List<ReaderTocItem>,
    override val sections: Map<String, String>,
) : OpenedPublication {

    override val chapterFilenames: List<String> =
        spineHrefs.map { it.substringBefore('#').substringAfterLast('/') }

    override val totalPositions: Int = spineHrefs.size.coerceAtLeast(1)

    private val chapterCache = ConcurrentHashMap<String, EpubChapterDocument>()

    fun chapterIndexFor(filenameOrHref: String): Int {
        val clean = filenameOrHref.substringBefore('#').substringAfterLast('/')
        return chapterFilenames.indexOf(clean)
    }

    suspend fun loadChapter(
        index: Int,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): EpubChapterDocument = withContext(ioDispatcher) {
        val safeIdx = index.coerceIn(0, spineHrefs.lastIndex)
        val relHref = spineHrefs[safeIdx]
        val filename = chapterFilenames[safeIdx]
        chapterCache[filename]?.let { return@withContext it }

        val entryPath = resolveZipPath(opfDir, relHref)
        val rawXhtml = ZipFile(epubFile).use { zf ->
            val entry = zf.getEntry(entryPath)
                ?: error("Missing chapter entry '$entryPath' in ${epubFile.name}")
            zf.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
        }
        val parsed = DesktopEpubXhtmlParser.parseChapter(filename = filename, xhtml = rawXhtml)
        chapterCache[filename] = parsed
        parsed
    }

    override fun close() {
        chapterCache.clear()
    }
}

/**
 * Pure-JVM Desktop [PublicationRepository] that parses EPUB 3.3 archives directly (`ZipFile` + DOM),
 * resolving bundled classpath resources into a local cache dir and opening downloaded books directly.
 */
class DesktopPublicationRepository(
    private val cacheDir: File,
    private val openBundledAsset: (String) -> InputStream?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PublicationRepository {

    private val copyMutex = Mutex()
    private val anchorCache = ConcurrentHashMap<String, AnchorIndex>()

    override suspend fun open(source: ReaderSource, loadSections: Boolean): DesktopOpenedPublication =
        withContext(ioDispatcher) {
            val file = resolveFile(source)
            ZipFile(file).use { zf ->
                val opfPath = resolveOpfPath(zf)
                val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
                val opfDoc = parseXml(zf.readEntryText(opfPath))

                val title = firstTextByLocalName(opfDoc, "title").ifBlank { file.nameWithoutExtension }
                val author = firstTextByLocalName(opfDoc, "creator")

                val manifestById = HashMap<String, Pair<String, String>>()
                var navHref: String? = null
                val itemNodes = opfDoc.getElementsByTagName("*")
                for (i in 0 until itemNodes.length) {
                    val el = itemNodes.item(i) as? Element ?: continue
                    if (el.localName != "item" && el.tagName != "item") continue
                    val id = el.getAttribute("id")
                    val href = el.getAttribute("href")
                    val props = el.getAttribute("properties")
                    if (id.isNotBlank() && href.isNotBlank()) {
                        manifestById[id] = href to props
                        if (props.split(' ').contains("nav")) {
                            navHref = href
                        }
                    }
                }

                val spineHrefs = ArrayList<String>()
                for (i in 0 until itemNodes.length) {
                    val el = itemNodes.item(i) as? Element ?: continue
                    if (el.localName != "itemref" && el.tagName != "itemref") continue
                    val idref = el.getAttribute("idref")
                    val href = manifestById[idref]?.first ?: continue
                    spineHrefs.add(href)
                }

                val toc = navHref?.let { href ->
                    val navZipPath = resolveZipPath(opfDir, href)
                    zf.getEntry(navZipPath)?.let {
                        parseNavToc(zf.readEntryText(navZipPath))
                    }
                }.orEmpty().ifEmpty {
                    spineHrefs.mapIndexed { idx, href ->
                        ReaderTocItem(
                            title = "Chapter ${idx + 1}",
                            href = href,
                            depth = 0,
                        )
                    }
                }

                val sections = if (loadSections) {
                    val secPath = resolveZipPath(opfDir, "sections.json")
                    val entry = zf.getEntry(secPath) ?: zf.getEntry("OEBPS/sections.json")
                    if (entry != null) {
                        GrammarSectionIndex.parse(zf.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText())
                    } else {
                        emptyMap()
                    }
                } else {
                    emptyMap()
                }

                DesktopOpenedPublication(
                    epubFile = file,
                    opfDir = opfDir,
                    title = title,
                    author = author,
                    spineHrefs = spineHrefs,
                    tableOfContents = toc,
                    sections = sections,
                )
            }
        }

    override suspend fun loadAnchorIndex(source: ReaderSource): AnchorIndex = withContext(ioDispatcher) {
        anchorCache[source.cacheKey]?.let { return@withContext it }
        val file = resolveFile(source)
        val chapters = LinkedHashMap<String, String>()
        ZipFile(file).use { zf ->
            val entries = zf.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory) continue
                val name = entry.name
                if (name.endsWith(".xhtml", ignoreCase = true) && !name.endsWith("nav.xhtml", ignoreCase = true)) {
                    val filename = name.substringAfterLast('/')
                    chapters[filename] = zf.getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
                }
            }
        }
        AnchorSyncHelper.buildIndex(chapters).also { anchorCache[source.cacheKey] = it }
    }

    private suspend fun resolveFile(source: ReaderSource): File = when (source) {
        is ReaderSource.LocalFile -> {
            val file = File(source.absolutePath)
            require(file.isFile) { "EPUB file not found: ${source.absolutePath}" }
            file
        }
        is ReaderSource.BundledAsset -> copyMutex.withLock {
            cacheDir.mkdirs()
            val safeName = source.assetPath.replace('/', '_').replace('\\', '_')
            val cached = File(cacheDir, safeName)
            val tmp = File(cacheDir, "$safeName.tmp")
            val stream = openBundledAsset(source.assetPath)
                ?: error("Bundled EPUB asset not found: ${source.assetPath}")
            val bytes = stream.use { it.readBytes() }
            if (cached.isFile && cached.length() == bytes.size.toLong()) {
                return@withLock cached
            }
            FileOutputStream(tmp).use { fos ->
                fos.write(bytes)
                fos.fd.sync()
            }
            if (cached.exists()) cached.delete()
            if (!tmp.renameTo(cached)) {
                cached.writeBytes(bytes)
                tmp.delete()
            }
            cached
        }
    }

    private fun resolveOpfPath(zf: ZipFile): String {
        val containerText = zf.readEntryText("META-INF/container.xml")
        val doc = parseXml(containerText)
        val nodes = doc.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val el = nodes.item(i) as? Element ?: continue
            if (el.localName == "rootfile" || el.tagName == "rootfile") {
                val path = el.getAttribute("full-path")
                if (path.isNotBlank()) return path
            }
        }
        return "OEBPS/content.opf"
    }

    private fun parseNavToc(navXhtml: String): List<ReaderTocItem> {
        val doc = parseXml(navXhtml)
        val navs = doc.getElementsByTagName("*")
        var tocOl: Element? = null
        for (i in 0 until navs.length) {
            val el = navs.item(i) as? Element ?: continue
            if (el.localName == "nav" || el.tagName == "nav") {
                val epubType = el.getAttribute("epub:type").ifBlank { el.getAttributeNS("http://www.idpf.org/2007/ops", "type") }
                if (epubType.contains("toc") || tocOl == null) {
                    tocOl = firstDirectChild(el, "ol") ?: firstDescendant(el, "ol")
                    if (epubType.contains("toc")) break
                }
            }
        }
        return if (tocOl != null) parseOlItems(tocOl, depth = 0) else emptyList()
    }

    private fun parseOlItems(ol: Element, depth: Int): List<ReaderTocItem> {
        val out = ArrayList<ReaderTocItem>()
        var node = ol.firstChild
        while (node != null) {
            val li = node as? Element
            if (li != null && (li.localName == "li" || li.tagName == "li")) {
                val link = firstDirectChild(li, "a")
                val childOl = firstDirectChild(li, "ol")
                val children = if (childOl != null) parseOlItems(childOl, depth + 1) else emptyList()
                val label = link?.textContent?.trim()?.replace(Regex("\\s+"), " ")
                    ?: firstDirectChild(li, "span")?.textContent?.trim().orEmpty()
                val href = link?.getAttribute("href").orEmpty()
                if (label.isNotBlank()) {
                    out.add(ReaderTocItem(title = label, href = href, depth = depth, children = children))
                } else {
                    out.addAll(children)
                }
            }
            node = node.nextSibling
        }
        return out
    }

    private fun ZipFile.readEntryText(path: String): String {
        val entry = getEntry(path) ?: error("Missing '$path' in EPUB archive")
        return getInputStream(entry).bufferedReader(Charsets.UTF_8).readText()
    }
}

/** Semantic XHTML -> [EpubChapterDocument] parser for Classics Reader EPUB 3.3 books & grammars. */
object DesktopEpubXhtmlParser {
    private val wsRegex = Regex("\\s+")

    fun parseChapter(filename: String, xhtml: String): EpubChapterDocument {
        val doc = parseXml(xhtml)
        val title = firstTextByLocalName(doc, "title")
        val body = firstElementByLocalName(doc, "body") ?: doc.documentElement
        val blocks = ArrayList<EpubBlock>()
        val anchorToBlock = LinkedHashMap<String, Int>()

        fun emitBlock(block: EpubBlock) {
            val idx = blocks.size
            blocks.add(block)
            for (id in block.anchorIds) {
                anchorToBlock.putIfAbsent(id, idx)
            }
        }

        fun walkBlock(element: Element, inheritedAnchors: List<String>) {
            val tag = (element.localName ?: element.tagName).lowercase()
            val ownId = element.getAttribute("id").trim().takeIf { it.isNotEmpty() }
            val anchors = if (ownId != null) inheritedAnchors + ownId else inheritedAnchors

            when (tag) {
                "h1", "h2", "h3", "h4", "h5", "h6" -> {
                    val level = tag.substring(1).toIntOrNull() ?: 2
                    val (spans, innerAnchors, _) = collectInlines(element)
                    if (spans.isNotEmpty()) {
                        emitBlock(EpubBlock.Heading(level = level, spans = spans, anchorIds = anchors + innerAnchors))
                    }
                }
                "p", "li" -> {
                    val cls = element.getAttribute("class").lowercase()
                    val style = when {
                        tag == "li" -> EpubParagraphStyle.LIST_ITEM
                        "line" in cls -> EpubParagraphStyle.POEM_LINE
                        "speaker" in cls -> EpubParagraphStyle.SPEAKER
                        "stage" in cls -> EpubParagraphStyle.STAGE
                        else -> EpubParagraphStyle.BODY
                    }
                    val (spans, innerAnchors, lineNum) = collectInlines(element)
                    if (spans.isNotEmpty() || lineNum != null) {
                        emitBlock(
                            EpubBlock.Paragraph(
                                spans = spans,
                                style = style,
                                lineNumber = lineNum,
                                anchorIds = anchors + innerAnchors,
                            ),
                        )
                    }
                }
                "blockquote" -> {
                    val hasBlockChildren = hasDirectBlockChild(element)
                    if (hasBlockChildren) {
                        walkChildren(element, anchors)
                    } else {
                        val (spans, innerAnchors, lineNum) = collectInlines(element)
                        if (spans.isNotEmpty()) {
                            emitBlock(
                                EpubBlock.Paragraph(
                                    spans = spans,
                                    style = EpubParagraphStyle.BLOCKQUOTE,
                                    lineNumber = lineNum,
                                    anchorIds = anchors + innerAnchors,
                                ),
                            )
                        }
                    }
                }
                "table" -> {
                    val rows = parseTableRows(element)
                    val tableAnchors = anchors + collectAllIds(element)
                    if (rows.isNotEmpty()) {
                        emitBlock(EpubBlock.Table(rows = rows, anchorIds = tableAnchors.distinct()))
                    }
                }
                "hr" -> emitBlock(EpubBlock.Divider(anchorIds = anchors))
                "script", "style", "head" -> Unit
                else -> {
                    if (hasDirectBlockChild(element)) {
                        walkChildren(element, anchors)
                    } else {
                        val (spans, innerAnchors, lineNum) = collectInlines(element)
                        if (spans.isNotEmpty()) {
                            emitBlock(
                                EpubBlock.Paragraph(
                                    spans = spans,
                                    style = EpubParagraphStyle.BODY,
                                    lineNumber = lineNum,
                                    anchorIds = anchors + innerAnchors,
                                ),
                            )
                        }
                    }
                }
            }
        }

        walkChildren(body, emptyList()) { child, anc -> walkBlock(child, anc) }

        val resolvedTitle = title.ifBlank {
            blocks.firstOrNull { it is EpubBlock.Heading }?.let { h ->
                (h as EpubBlock.Heading).spans.filterIsInstance<EpubInline.Run>().joinToString("") { it.text }
            }.orEmpty().ifBlank { filename }
        }
        return EpubChapterDocument(
            filename = filename,
            title = resolvedTitle,
            blocks = blocks,
            anchorToBlockIndex = anchorToBlock,
        )
    }

    private fun walkChildren(
        parent: Element,
        inheritedAnchors: List<String>,
        visit: ((Element, List<String>) -> Unit)? = null,
    ) {
        var child = parent.firstChild
        var pendingAnchors = inheritedAnchors
        while (child != null) {
            if (child is Element) {
                visit?.invoke(child, pendingAnchors)
                pendingAnchors = emptyList()
            }
            child = child.nextSibling
        }
    }

    private fun hasDirectBlockChild(el: Element): Boolean {
        val blockTags = setOf("div", "section", "article", "header", "main", "p", "h1", "h2", "h3", "h4", "h5", "h6", "table", "ul", "ol", "li", "blockquote", "hr")
        var child = el.firstChild
        while (child != null) {
            if (child is Element) {
                val tag = (child.localName ?: child.tagName).lowercase()
                if (tag in blockTags) return true
            }
            child = child.nextSibling
        }
        return false
    }

    private data class InlineResult(
        val spans: List<EpubInline>,
        val anchorIds: List<String>,
        val lineNumber: String?,
    )

    private fun collectInlines(root: Element): InlineResult {
        val spans = ArrayList<EpubInline>()
        val anchors = ArrayList<String>()
        var lineNumber: String? = null

        fun walk(
            node: Node,
            bold: Boolean,
            italic: Boolean,
            sup: Boolean,
            sub: Boolean,
            milestone: Boolean,
            secNum: Boolean,
            href: String?,
        ) {
            when (node.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val raw = node.textContent.orEmpty()
                    val collapsed = wsRegex.replace(raw, " ")
                    if (collapsed.isNotEmpty()) {
                        spans.add(
                            EpubInline.Run(
                                text = collapsed,
                                bold = bold,
                                italic = italic,
                                superscript = sup,
                                subscript = sub,
                                isMilestone = milestone,
                                isSectionNum = secNum,
                                linkHref = href,
                            ),
                        )
                    }
                }
                Node.ELEMENT_NODE -> {
                    val el = node as Element
                    val tag = (el.localName ?: el.tagName).lowercase()
                    val cls = el.getAttribute("class").lowercase()
                    val id = el.getAttribute("id").trim()
                    if (id.isNotEmpty()) anchors.add(id)

                    if (tag == "br") {
                        spans.add(EpubInline.LineBreak)
                        return
                    }
                    if (tag == "span" && "line-num" in cls) {
                        lineNumber = el.textContent?.trim()?.takeIf { it.isNotEmpty() }
                        return
                    }

                    val nextBold = bold || tag == "b" || tag == "strong"
                    val nextItalic = italic || tag == "i" || tag == "em" || tag == "cite"
                    val nextSup = sup || tag == "sup"
                    val nextSub = sub || tag == "sub"
                    val nextMilestone = milestone || "milestone" in cls
                    val nextSecNum = secNum || "sec-num" in cls
                    val nextHref = if (tag == "a") el.getAttribute("href").ifBlank { href } else href

                    var child = el.firstChild
                    while (child != null) {
                        walk(child, nextBold, nextItalic, nextSup, nextSub, nextMilestone, nextSecNum, nextHref)
                        child = child.nextSibling
                    }
                }
            }
        }

        var child = root.firstChild
        while (child != null) {
            walk(child, bold = false, italic = false, sup = false, sub = false, milestone = false, secNum = false, href = null)
            child = child.nextSibling
        }

        // Trim leading/trailing whitespace on the outer runs cleanly.
        if (spans.isNotEmpty()) {
            val first = spans.first()
            if (first is EpubInline.Run) {
                val trimmed = first.text.trimStart()
                if (trimmed.isEmpty()) spans.removeAt(0) else spans[0] = first.copy(text = trimmed)
            }
        }
        if (spans.isNotEmpty()) {
            val last = spans.last()
            if (last is EpubInline.Run) {
                val trimmed = last.text.trimEnd()
                if (trimmed.isEmpty()) spans.removeAt(spans.lastIndex) else spans[spans.lastIndex] = last.copy(text = trimmed)
            }
        }

        return InlineResult(spans = spans, anchorIds = anchors, lineNumber = lineNumber)
    }

    private fun parseTableRows(table: Element): List<EpubTableRow> {
        val rows = ArrayList<EpubTableRow>()
        val trNodes = table.getElementsByTagName("*")
        for (i in 0 until trNodes.length) {
            val el = trNodes.item(i) as? Element ?: continue
            val tag = (el.localName ?: el.tagName).lowercase()
            if (tag != "tr") continue
            val cells = ArrayList<EpubTableCell>()
            var child = el.firstChild
            while (child != null) {
                if (child is Element) {
                    val cTag = (child.localName ?: child.tagName).lowercase()
                    if (cTag == "th" || cTag == "td") {
                        val (spans, _, _) = collectInlines(child)
                        val colSpan = child.getAttribute("colspan").toIntOrNull()?.coerceAtLeast(1) ?: 1
                        cells.add(EpubTableCell(spans = spans, isHeader = cTag == "th", colSpan = colSpan))
                    }
                }
                child = child.nextSibling
            }
            if (cells.isNotEmpty()) rows.add(EpubTableRow(cells))
        }
        return rows
    }

    private fun collectAllIds(el: Element): List<String> {
        val ids = ArrayList<String>()
        val nodes = el.getElementsByTagName("*")
        for (i in 0 until nodes.length) {
            val item = nodes.item(i) as? Element ?: continue
            val id = item.getAttribute("id").trim()
            if (id.isNotEmpty()) ids.add(id)
        }
        return ids
    }
}

private fun resolveZipPath(dir: String, href: String): String {
    val cleanHref = href.substringBefore('#').trimStart('/')
    return if (dir.isBlank()) cleanHref else "$dir/$cleanHref"
}

private fun parseXml(xml: String): Document {
    val cleaned = xml.replace(Regex("<!DOCTYPE[^>]*>", RegexOption.IGNORE_CASE), "")
    val factory = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", false)
        setFeature("http://xml.org/sax/features/external-general-entities", false)
        setFeature("http://xml.org/sax/features/external-parameter-entities", false)
        setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
        isXIncludeAware = false
        isExpandEntityReferences = false
    }
    return factory.newDocumentBuilder().parse(ByteArrayInputStream(cleaned.toByteArray(Charsets.UTF_8)))
}

private fun firstElementByLocalName(doc: Document, name: String): Element? {
    val nodes = doc.getElementsByTagName("*")
    for (i in 0 until nodes.length) {
        val el = nodes.item(i) as? Element ?: continue
        if (el.localName.equals(name, ignoreCase = true) || el.tagName.equals(name, ignoreCase = true)) {
            return el
        }
    }
    return null
}

private fun firstTextByLocalName(doc: Document, name: String): String =
    firstElementByLocalName(doc, name)?.textContent?.trim().orEmpty()

private fun firstDirectChild(parent: Element, name: String): Element? {
    var child = parent.firstChild
    while (child != null) {
        if (child is Element && (child.localName.equals(name, ignoreCase = true) || child.tagName.equals(name, ignoreCase = true))) {
            return child
        }
        child = child.nextSibling
    }
    return null
}

private fun firstDescendant(parent: Element, name: String): Element? {
    val nodes = parent.getElementsByTagName("*")
    for (i in 0 until nodes.length) {
        val el = nodes.item(i) as? Element ?: continue
        if (el.localName.equals(name, ignoreCase = true) || el.tagName.equals(name, ignoreCase = true)) {
            return el
        }
    }
    return null
}
