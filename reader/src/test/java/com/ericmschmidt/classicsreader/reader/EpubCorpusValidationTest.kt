package com.ericmschmidt.classicsreader.reader

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.ericmschmidt.classicsreader.data.WorkInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.text.Normalizer
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/**
 * End-to-end validation test suite verifying that ClassicsReader processes every bundled and
 * pipeline-generated EPUB document cleanly:
 * - EPUB 3.3 archive integrity (uncompressed leading `mimetype`, valid `container.xml`, `content.opf`,
 *   manifest completeness, non-empty spine, `nav.xhtml`, and `toc.ncx`)
 * - Strict well-formed XHTML for every spine chapter, Unicode NFC normalization, zero leaked
 *   Perseus Beta Code in Greek texts, zero unresolved named XML entities, and valid internal TOC links
 * - [AnchorSyncHelper] indexing and bidirectional companion sync between original and translation
 * - [GrammarSectionIndex] resolution on bundled grammars (`allen_and_greenough.epub`, `smyth.epub`)
 * - [EpubReaderViewModel] end-to-end loading, TOC filtering, location saving, section jump, and
 *   lazy companion opening/syncing
 */
class EpubCorpusValidationTest {

    private val repoRoot: File = locateRepoRoot()

    private val newUndergraduatePairs = listOf(
        PairSpec("latin", "VergEcl", "la", expectedMinChapters = 10, workType = WorkInfo.WorkType.POEM),
        PairSpec("latin", "CicCatil", "la", expectedMinChapters = 4, workType = WorkInfo.WorkType.PROSE),
        PairSpec("greek", "PlatoTet1", "grc", expectedMinChapters = 4, workType = WorkInfo.WorkType.PROSE),
        PairSpec("greek", "SophAnt", "grc", expectedMinChapters = 16, workType = WorkInfo.WorkType.POEM),
        PairSpec("greek", "EurBacch", "grc", expectedMinChapters = 13, workType = WorkInfo.WorkType.POEM),
        PairSpec("greek", "HesWD", "grc", expectedMinChapters = 1, workType = WorkInfo.WorkType.POEM),
    )

    @Test
    fun allBundledAndGeneratedEpubsPassArchiveOpfXhtmlAndTocValidation() {
        val epubs = collectAllEpubs()
        assertTrue(
            "Expected at least 22 bundled EPUBs (34 when pipeline dist/ is built), found ${epubs.size}",
            epubs.size >= 22,
        )

        for (epubFile in epubs) {
            val parsed = parseAndValidateEpub(epubFile)
            assertTrue("${epubFile.name}: empty dc:title", parsed.title.isNotBlank())
            assertTrue("${epubFile.name}: empty dc:creator", parsed.author.isNotBlank())
            assertTrue("${epubFile.name}: empty dc:language", parsed.language.isNotBlank())
            assertTrue("${epubFile.name}: empty spine readingOrder", parsed.chapterFilenames.isNotEmpty())
            assertTrue("${epubFile.name}: empty nav.xhtml TOC", parsed.tableOfContents.isNotEmpty())
            assertTrue("${epubFile.name}: totalPositions must be > 0", parsed.totalPositions > 0)

            val flatToc = ReaderFormatting.flattenToc(parsed.tableOfContents)
            assertTrue("${epubFile.name}: flattened TOC empty", flatToc.isNotEmpty())
            for (tocItem in flatToc) {
                val targetFile = tocItem.href.substringBefore('#').substringAfterLast('/')
                val fragment = tocItem.href.substringAfter('#', "")
                assertTrue(
                    "${epubFile.name}: TOC entry '${tocItem.title}' (${tocItem.href}) missing from spine",
                    targetFile in parsed.chapterFilenames,
                )
                if (fragment.isNotEmpty()) {
                    assertTrue(
                        "${epubFile.name}: TOC anchor '#$fragment' not found in $targetFile",
                        parsed.idsByChapter[targetFile]?.contains(fragment) == true,
                    )
                }
            }

            if (epubFile.name in setOf("allen_and_greenough.epub", "smyth.epub", "sanskrit_grammar.epub", "hittite_grammar.epub")) {
                assertTrue("${epubFile.name}: empty grammar sections.json", parsed.sections.isNotEmpty())
                for ((secKey, href) in parsed.sections) {
                    val targetFile = href.substringBefore('#').substringAfterLast('/')
                    val fragment = href.substringAfter('#', "")
                    assertTrue(
                        "${epubFile.name}: sections.json['$secKey']='$href' target file missing",
                        targetFile in parsed.chapterFilenames,
                    )
                    if (fragment.isNotEmpty()) {
                        assertTrue(
                            "${epubFile.name}: sections.json['$secKey']='$href' anchor missing",
                            parsed.idsByChapter[targetFile]?.contains(fragment) == true,
                        )
                    }
                }
                val probe = if (epubFile.name.startsWith("smyth")) "§ 231" else "§ 1"
                assertNotNull(
                    "${epubFile.name}: GrammarSectionIndex.lookup('$probe') returned null",
                    GrammarSectionIndex.lookup(parsed.sections, probe),
                )
            }
        }
    }

    @Test
    fun allSixNewUndergraduatePairsProcessCleanlyThroughReaderViewModelAndAnchorSync() = runBlocking {
        val distDir = File(repoRoot, "tools/content-pipeline/dist")
        if (!distDir.isDirectory) {
            // dist/ is gitignored in CI checkouts where the offline pipeline has not been run yet.
            return@runBlocking
        }

        var validatedPairs = 0
        for (pair in newUndergraduatePairs) {
            val srcFile = File(distDir, "${pair.app}/books/${pair.id}_${pair.sourceLang}.epub")
            val engFile = File(distDir, "${pair.app}/books/${pair.id}_en.epub")
            assertTrue("Missing generated original EPUB: $srcFile", srcFile.isFile)
            assertTrue("Missing generated translation EPUB: $engFile", engFile.isFile)

            val srcPub = parseAndValidateEpub(srcFile)
            val engPub = parseAndValidateEpub(engFile)
            assertTrue(
                "${pair.id}: expected >= ${pair.expectedMinChapters} chapters, got ${srcPub.chapterFilenames.size}",
                srcPub.chapterFilenames.size >= pair.expectedMinChapters,
            )
            assertEquals(
                "${pair.id}: source and translation chapter counts must match",
                srcPub.chapterFilenames.size,
                engPub.chapterFilenames.size,
            )

            val srcIndex = loadAnchorIndex(srcFile)
            val engIndex = loadAnchorIndex(engFile)
            assertEquals(
                "${pair.id}: every source chapter must expose a root book anchor",
                srcPub.chapterFilenames.size,
                srcIndex.chapterRootAnchor.size,
            )
            assertEquals(
                "${pair.id}: every translation chapter must expose a root book anchor",
                engPub.chapterFilenames.size,
                engIndex.chapterRootAnchor.size,
            )

            val sharedAnchors = srcIndex.anchorToChapter.keys.intersect(engIndex.anchorToChapter.keys)
            val sharedInnerAnchors = sharedAnchors.filter { it.contains('-') }
            assertTrue(
                "${pair.id}: expected shared passage anchors, found ${sharedInnerAnchors.size}",
                sharedInnerAnchors.isNotEmpty(),
            )

            // Verify bidirectional AnchorSyncHelper resolution across root & inner anchors.
            for (anchor in (srcIndex.chapterRootAnchor.values.take(4) + sharedInnerAnchors.take(25))) {
                val srcChapter = srcIndex.anchorToChapter[anchor] ?: continue
                val toEng = AnchorSyncHelper.resolveCompanionTarget(
                    sourceChapterFilename = srcChapter,
                    sourceChapterIndex = srcPub.chapterFilenames.indexOf(srcChapter),
                    sourceAnchorId = anchor,
                    sourceProgression = 0.25,
                    sourceRootAnchor = srcIndex.chapterRootAnchor[srcChapter],
                    companionIndex = engIndex,
                    companionChapters = engPub.chapterFilenames,
                )
                assertNotNull("${pair.id}: sync $anchor -> en returned null", toEng)
                assertEquals("${pair.id}: sync $anchor -> en anchor mismatch", anchor, toEng!!.anchorId)
                assertEquals(
                    "${pair.id}: sync $anchor -> en chapter mismatch",
                    engIndex.anchorToChapter[anchor],
                    toEng.chapterFilename,
                )

                val engChapter = engIndex.anchorToChapter.getValue(anchor)
                val toSrc = AnchorSyncHelper.resolveCompanionTarget(
                    sourceChapterFilename = engChapter,
                    sourceChapterIndex = engPub.chapterFilenames.indexOf(engChapter),
                    sourceAnchorId = anchor,
                    sourceProgression = 0.25,
                    sourceRootAnchor = engIndex.chapterRootAnchor[engChapter],
                    companionIndex = srcIndex,
                    companionChapters = srcPub.chapterFilenames,
                )
                assertNotNull("${pair.id}: sync $anchor -> ${pair.sourceLang} returned null", toSrc)
                assertEquals("${pair.id}: sync $anchor -> ${pair.sourceLang} anchor mismatch", anchor, toSrc!!.anchorId)
            }

            verifyReaderViewModelFlow(pair, srcFile, engFile, sharedInnerAnchors.first())
            validatedPairs++
        }
        assertEquals("Expected all 6 new undergraduate pairs to validate", 6, validatedPairs)
    }

    @Test
    fun allBundledBookPairsAndGrammarsProcessCleanlyThroughReaderViewModel() = runBlocking {
        val assetDirs = listOf(
            File(repoRoot, "latinreader/compose/src/main/assets") to "la",
            File(repoRoot, "greekreader/compose/src/main/assets") to "grc",
            File(repoRoot, "sanskritreader/compose/src/main/assets") to "sa",
            File(repoRoot, "hittitereader/compose/src/main/assets") to "hit",
        )
        var pairsChecked = 0
        for ((rootDir, lang) in assetDirs) {
            val booksDir = File(rootDir, "books")
            val origFiles = booksDir.listFiles { f -> f.name.endsWith("_$lang.epub") }?.sortedBy { it.name }.orEmpty()
            for (srcFile in origFiles) {
                val id = srcFile.name.removeSuffix("_$lang.epub")
                val engFile = File(booksDir, "${id}_en.epub")
                assertTrue("Missing bundled translation for $id: $engFile", engFile.isFile)
                val srcIndex = loadAnchorIndex(srcFile)
                val engIndex = loadAnchorIndex(engFile)
                val shared = srcIndex.anchorToChapter.keys.intersect(engIndex.anchorToChapter.keys)
                assertTrue("$id: expected at least one shared anchor with translation", shared.isNotEmpty())
                val sampleAnchor = shared.firstOrNull { it.contains('-') } ?: shared.first()
                val appName = when (lang) {
                    "la" -> "latin"
                    "grc" -> "greek"
                    "sa" -> "sanskrit"
                    else -> "hittite"
                }
                verifyReaderViewModelFlow(
                    pair = PairSpec(appName, id, lang, 1, WorkInfo.WorkType.PROSE),
                    srcFile = srcFile,
                    engFile = engFile,
                    sampleAnchor = sampleAnchor,
                )
                pairsChecked++
            }
        }
        assertEquals("Expected 19 bundled pairs (5 Latin + 5 Greek + 4 Sanskrit + 5 Hittite)", 19, pairsChecked)

        // Verify grammar ViewModel section jump end-to-end on all four bundled grammars.
        val grammars = listOf(
            File(repoRoot, "latinreader/compose/src/main/assets/allen_and_greenough.epub") to "§ 1",
            File(repoRoot, "greekreader/compose/src/main/assets/smyth.epub") to "§ 231",
            File(repoRoot, "sanskritreader/compose/src/main/assets/sanskrit_grammar.epub") to "§ 7",
            File(repoRoot, "hittitereader/compose/src/main/assets/hittite_grammar.epub") to "§ 2",
        )
        for ((grammarFile, query) in grammars) {
            assertTrue("Missing grammar EPUB: $grammarFile", grammarFile.isFile)
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
            try {
                val vm = EpubReaderViewModel(
                    workInfo = WorkInfo(
                        id = "grammar",
                        title = grammarFile.nameWithoutExtension,
                        epubAsset = grammarFile.absolutePath,
                        format = WorkInfo.ContentFormat.EPUB,
                        workType = WorkInfo.WorkType.GRAMMAR,
                        image = 0,
                    ),
                    isTranslation = false,
                    repository = ZipBackedPublicationRepository(),
                    progressStore = ReadingProgressStore(MemoryPrefsDataStore()),
                    onRecordRecentlyRead = {},
                    saveDebounceMs = 0L,
                    mainDispatcher = Dispatchers.Unconfined,
                    externalScope = scope,
                )
                assertFalse("${grammarFile.name}: grammar stayed loading", vm.uiState.value.isLoading)
                assertNull("${grammarFile.name}: error ${vm.uiState.value.errorMessage}", vm.uiState.value.errorMessage)
                assertTrue("${grammarFile.name}: expected section index", vm.uiState.value.hasSectionIndex)
                assertFalse("${grammarFile.name}: grammar must not expose companion", vm.uiState.value.hasCompanion)
                assertTrue("${grammarFile.name}: jumpToSection('$query') failed", vm.jumpToSection(query))
                assertNotNull("${grammarFile.name}: pendingJump missing after section jump", vm.uiState.value.pendingJump)
            } finally {
                scope.cancel()
            }
        }
    }

    private suspend fun verifyReaderViewModelFlow(
        pair: PairSpec,
        srcFile: File,
        engFile: File,
        sampleAnchor: String,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val recentlyRead = mutableListOf<String>()
        try {
            val workInfo = WorkInfo(
                id = pair.id,
                title = pair.id,
                englishTitle = "${pair.id} (EN)",
                epubAsset = srcFile.absolutePath,
                englishEpubAsset = engFile.absolutePath,
                format = WorkInfo.ContentFormat.EPUB,
                isBundled = false,
                workType = pair.workType,
                image = 0,
            )
            val progressStore = ReadingProgressStore(MemoryPrefsDataStore())
            val vm = EpubReaderViewModel(
                workInfo = workInfo,
                isTranslation = false,
                repository = ZipBackedPublicationRepository(),
                progressStore = progressStore,
                onRecordRecentlyRead = { recentlyRead.add(it) },
                saveDebounceMs = 0L,
                mainDispatcher = Dispatchers.Unconfined,
                externalScope = scope,
            )

            val loaded = vm.uiState.value
            assertFalse("${pair.id}: ViewModel stayed loading", loaded.isLoading)
            assertNull("${pair.id}: ViewModel error: ${loaded.errorMessage}", loaded.errorMessage)
            assertNotNull("${pair.id}: ViewModel publication null", loaded.publication)
            assertEquals(listOf(pair.id), recentlyRead)
            assertTrue("${pair.id}: hasCompanion must be true", loaded.hasCompanion)
            assertTrue("${pair.id}: TOC empty", loaded.tocItems.isNotEmpty())
            assertNull("${pair.id}: companion must open lazily", loaded.companionPublication)

            // Persist a real reading location.
            val firstChapter = loaded.publication!!.chapterFilenames.first()
            val locJson = """{"href":"OEBPS/text/$firstChapter","locations":{"position":1,"progression":0.1}}"""
            vm.onLocationChanged(
                ReaderLocation(
                    href = "OEBPS/text/$firstChapter",
                    progression = 0.1,
                    totalProgression = 0.1,
                    position = 1,
                    rawJson = locJson,
                ),
            )
            assertEquals(locJson, progressStore.loadLocatorJson(pair.id, false))

            // Open and sync companion to a real shared passage anchor.
            vm.openOrSyncCompanion(visibleAnchorId = sampleAnchor)
            val synced = vm.uiState.value
            assertNotNull("${pair.id}: companionPublication failed to open", synced.companionPublication)
            assertEquals(
                "${pair.id}: companion target anchor mismatch",
                sampleAnchor,
                synced.companionInitialTarget?.anchorId,
            )

            // Verify TOC filter retains matching title.
            val probe = loaded.tocItems.first().title.take(4)
            vm.onTocFilterChange(probe)
            assertTrue("${pair.id}: filteredTocItems empty for '$probe'", vm.uiState.value.filteredTocItems.isNotEmpty())
        } finally {
            scope.cancel()
        }
    }

    private fun parseAndValidateEpub(epubFile: File): ParsedZipEpub = ZipFile(epubFile).use { zip ->
        val entries = zip.entries().toList()
        assertTrue("${epubFile.name}: empty ZIP archive", entries.isNotEmpty())
        val first = entries.first()
        assertEquals("${epubFile.name}: first ZIP entry must be mimetype", "mimetype", first.name)
        assertEquals("${epubFile.name}: mimetype must be uncompressed (STORED)", ZipEntry.STORED, first.method)
        assertEquals(
            "${epubFile.name}: exact mimetype payload required",
            "application/epub+zip",
            zip.readUtf8(first),
        )

        val containerEntry = zip.getEntry("META-INF/container.xml")
            ?: throw AssertionError("${epubFile.name}: missing META-INF/container.xml")
        val containerDoc = parseXml(zip.readUtf8(containerEntry))
        val rootfile = containerDoc.getElementsByTagNameNS("*", "rootfile").item(0) as? Element
            ?: throw AssertionError("${epubFile.name}: missing rootfile in container.xml")
        val opfPath = rootfile.getAttribute("full-path")
        val opfEntry = zip.getEntry(opfPath)
            ?: throw AssertionError("${epubFile.name}: missing OPF at $opfPath")
        val opfDir = opfPath.substringBeforeLast('/', "")
        val opfDoc = parseXml(zip.readUtf8(opfEntry))

        val title = opfDoc.firstElementText("title")
        val author = opfDoc.firstElementText("creator")
        val language = opfDoc.firstElementText("language")
        assertTrue("${epubFile.name}: missing dc:identifier", opfDoc.firstElementText("identifier").isNotBlank())

        val manifestById = LinkedHashMap<String, Pair<String, String>>()
        val items = opfDoc.getElementsByTagNameNS("*", "item")
        var navPath: String? = null
        var ncxPath: String? = null
        for (i in 0 until items.length) {
            val el = items.item(i) as Element
            val id = el.getAttribute("id")
            val href = el.getAttribute("href")
            val mediaType = el.getAttribute("media-type")
            val resolved = if (opfDir.isEmpty()) href else "$opfDir/$href"
            assertNotNull("${epubFile.name}: manifest item '$id' missing in ZIP ($resolved)", zip.getEntry(resolved))
            manifestById[id] = resolved to mediaType
            if ("nav" in el.getAttribute("properties").split(' ')) navPath = resolved
            if (mediaType == "application/x-dtbncx+xml") ncxPath = resolved
        }
        assertNotNull("${epubFile.name}: missing EPUB 3 nav document in manifest", navPath)
        assertNotNull("${epubFile.name}: missing toc.ncx in manifest", ncxPath)

        // Validate NCX parses cleanly.
        parseXml(zip.readUtf8(zip.getEntry(ncxPath!!)))

        val spineChapters = mutableListOf<String>()
        val idsByChapter = HashMap<String, Set<String>>()
        val itemrefs = opfDoc.getElementsByTagNameNS("*", "itemref")
        var totalChars = 0
        for (i in 0 until itemrefs.length) {
            val idref = (itemrefs.item(i) as Element).getAttribute("idref")
            val (fullPath, mediaType) = manifestById[idref]
                ?: throw AssertionError("${epubFile.name}: spine idref '$idref' missing from manifest")
            assertEquals("${epubFile.name}: spine item $fullPath must be XHTML", "application/xhtml+xml", mediaType)
            val xhtml = zip.readUtf8(zip.getEntry(fullPath))
            assertTrue("${epubFile.name}:$fullPath is not Unicode NFC", Normalizer.isNormalized(xhtml, Normalizer.Form.NFC))
            assertFalse(
                "${epubFile.name}:$fullPath contains unresolved named XML entity",
                RAW_ENTITY_REGEX.containsMatchIn(xhtml),
            )
            val doc = parseXml(xhtml)
            val body = doc.getElementsByTagNameNS("*", "body").item(0) as? Element
                ?: throw AssertionError("${epubFile.name}:$fullPath missing <body>")
            val bodyText = body.textContent.orEmpty().trim()
            assertTrue("${epubFile.name}:$fullPath has empty body", bodyText.isNotEmpty())
            totalChars += bodyText.length

            val ids = HashSet<String>()
            val allNodes = doc.getElementsByTagName("*")
            for (j in 0 until allNodes.length) {
                val node = allNodes.item(j) as Element
                val eid = node.getAttribute("id")
                if (eid.isNotEmpty()) {
                    assertTrue("${epubFile.name}:$fullPath duplicate id='$eid'", ids.add(eid))
                }
            }
            val filename = fullPath.substringAfterLast('/')
            spineChapters.add(filename)
            idsByChapter[filename] = ids

            if (epubFile.name.endsWith("_grc.epub")) {
                val paragraphs = doc.getElementsByTagNameNS("*", "p")
                for (j in 0 until paragraphs.length) {
                    val pText = paragraphs.item(j).textContent.orEmpty()
                    assertFalse(
                        "${epubFile.name}:$fullPath leaked Beta Code in '${pText.take(80)}'",
                        BETA_CODE_REGEX.containsMatchIn(pText),
                    )
                }
            }
        }

        val navDoc = parseXml(zip.readUtf8(zip.getEntry(navPath!!)))
        val tocNav = findTocNav(navDoc)
            ?: throw AssertionError("${epubFile.name}: missing <nav epub:type='toc'> in $navPath")
        val tocItems = parseNavList(tocNav, depth = 0)
        val sections = zip.getEntry("OEBPS/sections.json")?.let { GrammarSectionIndex.parse(zip.readUtf8(it)) }
            ?: emptyMap()
        val estimatedPositions = (totalChars / 1024).coerceAtLeast(spineChapters.size)

        ParsedZipEpub(
            title = title,
            author = author,
            language = language,
            chapterFilenames = spineChapters,
            tableOfContents = tocItems,
            totalPositions = estimatedPositions,
            sections = sections,
            idsByChapter = idsByChapter,
        )
    }

    private fun loadAnchorIndex(epubFile: File): AnchorIndex = ZipFile(epubFile).use { zip ->
        val chapters = HashMap<String, String>()
        val entries = zip.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            if (!entry.isDirectory && entry.name.startsWith("OEBPS/text/") && entry.name.endsWith(".xhtml")) {
                chapters[entry.name.substringAfterLast('/')] = zip.readUtf8(entry)
            }
        }
        AnchorSyncHelper.buildIndex(chapters)
    }

    private fun collectAllEpubs(): List<File> {
        val roots = listOf(
            File(repoRoot, "latinreader/compose/src/main/assets"),
            File(repoRoot, "greekreader/compose/src/main/assets"),
            File(repoRoot, "sanskritreader/compose/src/main/assets"),
            File(repoRoot, "hittitereader/compose/src/main/assets"),
            File(repoRoot, "tools/content-pipeline/dist"),
        )
        return roots
            .filter { it.isDirectory }
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile && it.extension == "epub" }.toList() }
            .sortedBy { it.absolutePath }
    }

    private fun parseXml(xml: String) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
    }.newDocumentBuilder().parse(xml.byteInputStream(Charsets.UTF_8))

    private fun findTocNav(doc: org.w3c.dom.Document): Element? {
        val navs = doc.getElementsByTagNameNS("*", "nav")
        for (i in 0 until navs.length) {
            val el = navs.item(i) as Element
            if (el.getAttribute("id") == "toc" || el.getAttributeNS("http://www.idpf.org/2007/ops", "type") == "toc") {
                return el
            }
        }
        return null
    }

    private fun parseNavList(parent: Element, depth: Int): List<ReaderTocItem> {
        val ol = childElements(parent, "ol").firstOrNull() ?: return emptyList()
        return childElements(ol, "li").mapNotNull { li ->
            val anchor = childElements(li, "a").firstOrNull() ?: return@mapNotNull null
            ReaderTocItem(
                title = anchor.textContent.orEmpty().trim(),
                href = anchor.getAttribute("href"),
                depth = depth,
                children = parseNavList(li, depth + 1),
            )
        }
    }

    private fun childElements(parent: Element, localName: String): List<Element> {
        val out = mutableListOf<Element>()
        var child: Node? = parent.firstChild
        while (child != null) {
            if (child is Element && (child.localName == localName || child.tagName == localName)) {
                out.add(child)
            }
            child = child.nextSibling
        }
        return out
    }

    private fun org.w3c.dom.Document.firstElementText(localName: String): String =
        getElementsByTagNameNS("*", localName).item(0)?.textContent.orEmpty().trim()

    private fun ZipFile.readUtf8(entry: ZipEntry): String =
        getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() }

    private inner class ZipBackedPublicationRepository : PublicationRepository {
        override suspend fun open(source: ReaderSource, loadSections: Boolean): OpenedPublication {
            val file = when (source) {
                is ReaderSource.LocalFile -> File(source.absolutePath)
                is ReaderSource.BundledAsset -> File(source.assetPath)
            }
            return parseAndValidateEpub(file)
        }

        override suspend fun loadAnchorIndex(source: ReaderSource): AnchorIndex {
            val file = when (source) {
                is ReaderSource.LocalFile -> File(source.absolutePath)
                is ReaderSource.BundledAsset -> File(source.assetPath)
            }
            return this@EpubCorpusValidationTest.loadAnchorIndex(file)
        }
    }

    private class ParsedZipEpub(
        override val title: String,
        override val author: String,
        val language: String,
        override val chapterFilenames: List<String>,
        override val tableOfContents: List<ReaderTocItem>,
        override val totalPositions: Int,
        override val sections: Map<String, String>,
        val idsByChapter: Map<String, Set<String>>,
    ) : OpenedPublication {
        override fun close() = Unit
    }

    private class MemoryPrefsDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }

    private data class PairSpec(
        val app: String,
        val id: String,
        val sourceLang: String,
        val expectedMinChapters: Int,
        val workType: Int,
    )

    private companion object {
        val RAW_ENTITY_REGEX = Regex("""&(?!amp;|lt;|gt;|quot;|apos;|#)[A-Za-z][A-Za-z0-9._-]*;""")
        val BETA_CODE_REGEX = Regex("""[*][)(/\\=+|]*[A-Za-z]|[A-Za-z][)(/\\=+|]{1,3}[A-Za-z]?""")

        fun locateRepoRoot(): File {
            var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
            repeat(5) {
                if (File(dir, "settings.gradle").isFile || File(dir, "settings.gradle.kts").isFile) return dir
                dir = dir.parentFile ?: return dir
            }
            throw IllegalStateException("Could not locate repository root from ${System.getProperty("user.dir")}")
        }
    }
}
