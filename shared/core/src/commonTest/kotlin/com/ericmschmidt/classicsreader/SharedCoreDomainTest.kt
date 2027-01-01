package com.ericmschmidt.classicsreader

import com.ericmschmidt.classicsreader.data.DictionaryQueryNormalizer
import com.ericmschmidt.classicsreader.data.ParsedDictionaryQuery
import com.ericmschmidt.classicsreader.reader.AnchorSyncHelper
import com.ericmschmidt.classicsreader.reader.GrammarSectionIndex
import com.ericmschmidt.classicsreader.reader.ReaderWorkspaceState
import com.ericmschmidt.classicsreader.reader.WorkspacePanel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SharedCoreDomainTest {

    @Test
    fun normalizerHandlesLatinGreekSanskritAndHittite() {
        assertEquals("amo", DictionaryQueryNormalizer.normalizeHeadword("amō", isGreek = false))
        assertEquals("λογοσ", DictionaryQueryNormalizer.normalizeHeadword("λόγος", isGreek = true))
        assertEquals("धर्म", DictionaryQueryNormalizer.normalizeHeadword("धर्म।", isGreek = true))
        assertEquals("𒈗", DictionaryQueryNormalizer.normalizeHeadword("𒈗", isGreek = true))

        val stem = DictionaryQueryNormalizer.parse("amab-", isGreek = false)
        assertIs<ParsedDictionaryQuery.PartialStem>(stem)
        assertEquals("amab", stem.lookupKey)

        val upper = DictionaryQueryNormalizer.prefixUpperBound("𒈗")
        assertTrue(upper > "𒈗")
    }

    @Test
    fun anchorSyncAndGrammarIndexWorkInCommonMain() {
        val sections = GrammarSectionIndex.parse("""{"145a": "text/ch010.xhtml#s145a", "145": "text/ch010.xhtml#s145"}""")
        assertEquals("text/ch010.xhtml#s145a", GrammarSectionIndex.lookup(sections, "§ 145 a"))
        assertEquals("text/ch010.xhtml#s145", GrammarSectionIndex.lookup(sections, "145z"))

        val index = AnchorSyncHelper.buildIndex(mapOf("ch001.xhtml" to """<h1 id="b1">Book 1</h1><p id="b1-c1-s1">Text</p>"""))
        val target = AnchorSyncHelper.resolveCompanionTarget(
            sourceChapterFilename = "ch001.xhtml",
            sourceChapterIndex = 0,
            sourceAnchorId = "b1-c1-s1",
            sourceProgression = 0.2,
            sourceRootAnchor = "b1",
            companionIndex = index,
            companionChapters = listOf("ch001.xhtml"),
        )
        assertEquals("ch001.xhtml", target?.chapterFilename)
        assertEquals("b1-c1-s1", target?.anchorId)
    }

    @Test
    fun workspaceStateKeepsSourcePinnedAndTogglesSupportingPanels() {
        var ws = ReaderWorkspaceState(activeWorkId = "CaesarBG")
        assertTrue(ws.isVisible(WorkspacePanel.SOURCE))
        assertFalse(ws.isVisible(WorkspacePanel.TRANSLATION))

        ws = ws.togglePanel(WorkspacePanel.TRANSLATION).togglePanel(WorkspacePanel.DICTIONARY)
        assertTrue(ws.isVisible(WorkspacePanel.TRANSLATION))
        assertTrue(ws.isVisible(WorkspacePanel.DICTIONARY))

        // SOURCE panel cannot be toggled off.
        ws = ws.togglePanel(WorkspacePanel.SOURCE).closePanel(WorkspacePanel.SOURCE)
        assertTrue(ws.isVisible(WorkspacePanel.SOURCE))
    }
}
