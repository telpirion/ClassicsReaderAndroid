package com.ericmschmidt.classicsreader.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderHelpersTest {

    @Test
    fun legacyProgressParser_parsesValidNonZeroAndRejectsInvalid() {
        assertEquals(2 to 14, LegacyProgressParser.parse("2,14"))
        assertEquals(0 to 5, LegacyProgressParser.parse(" 0 , 5 "))
        assertEquals(3 to 0, LegacyProgressParser.parse("3,0"))

        assertNull(LegacyProgressParser.parse(null))
        assertNull(LegacyProgressParser.parse(""))
        assertNull(LegacyProgressParser.parse("0,0"))
        assertNull(LegacyProgressParser.parse("0, 0"))
        assertNull(LegacyProgressParser.parse("-1,2"))
        assertNull(LegacyProgressParser.parse("1,-2"))
        assertNull(LegacyProgressParser.parse("1,2,3"))
        assertNull(LegacyProgressParser.parse("abc,2"))
    }

    @Test
    fun grammarSectionIndex_parsesNormalizesAndFallsBackToLeadingDigits() {
        val sections = GrammarSectionIndex.parse(
            """
            {
              "145": "text/ch010.xhtml#s145",
              "145a": "text/ch010.xhtml#s145a",
              "19": "text/ch002.xhtml#s19",
              "s832": "text/ch004.xhtml#s832"
            }
            """.trimIndent(),
        )

        assertEquals("text/ch010.xhtml#s145a", GrammarSectionIndex.lookup(sections, "§ 145 a"))
        assertEquals("text/ch010.xhtml#s145", GrammarSectionIndex.lookup(sections, "145."))
        assertEquals("text/ch002.xhtml#s19", GrammarSectionIndex.lookup(sections, "19a"))
        assertEquals("text/ch004.xhtml#s832", GrammarSectionIndex.lookup(sections, "832"))
        assertEquals("text/ch004.xhtml#s832", GrammarSectionIndex.lookup(sections, "S832"))
        assertNull(GrammarSectionIndex.lookup(sections, "99999"))
        assertNull(GrammarSectionIndex.lookup(sections, "   "))
        assertTrue(GrammarSectionIndex.parse("not json").isEmpty())
    }

    @Test
    fun anchorSyncHelper_walksExactParentRootAndFallback() {
        val companionIndex = AnchorSyncHelper.buildIndex(
            mapOf(
                "ch001.xhtml" to """<section id="b1"><div id="b1-c2"><span id="b1-c2-s3"/></div></section>""",
                "ch002.xhtml" to """<section id="b2"><div id="b2-c1"/></section>""",
            ),
        )
        val companionChapters = listOf("ch001.xhtml", "ch002.xhtml")

        // Exact match
        val exact = AnchorSyncHelper.resolveCompanionTarget(
            sourceChapterFilename = "ch001.xhtml",
            sourceChapterIndex = 0,
            sourceAnchorId = "b1-c2-s3",
            sourceProgression = 0.4,
            sourceRootAnchor = "b1",
            companionIndex = companionIndex,
            companionChapters = companionChapters,
        )
        assertEquals(CompanionTarget("ch001.xhtml", "b1-c2-s3", null), exact)

        // Walk up b1-c2-s99 -> b1-c2
        val parent = AnchorSyncHelper.resolveCompanionTarget(
            sourceChapterFilename = "ch001.xhtml",
            sourceChapterIndex = 0,
            sourceAnchorId = "b1-c2-s99",
            sourceProgression = 0.4,
            sourceRootAnchor = "b1",
            companionIndex = companionIndex,
            companionChapters = companionChapters,
        )
        assertEquals(CompanionTarget("ch001.xhtml", "b1-c2", 0.4), parent)

        // Livy 4-vs-2 spine: source ch003 has root b2 -> companion ch002
        val livyRoot = AnchorSyncHelper.resolveCompanionTarget(
            sourceChapterFilename = "ch003.xhtml",
            sourceChapterIndex = 2,
            sourceAnchorId = null,
            sourceProgression = 0.25,
            sourceRootAnchor = "b2",
            companionIndex = companionIndex,
            companionChapters = companionChapters,
        )
        assertEquals(CompanionTarget("ch002.xhtml", null, 0.25), livyRoot)

        // Root anchor near start of chapter keeps anchorId
        val livyRootStart = AnchorSyncHelper.resolveCompanionTarget(
            sourceChapterFilename = "ch003.xhtml",
            sourceChapterIndex = 2,
            sourceAnchorId = null,
            sourceProgression = 0.0,
            sourceRootAnchor = "b2",
            companionIndex = companionIndex,
            companionChapters = companionChapters,
        )
        assertEquals(CompanionTarget("ch002.xhtml", "b2", 0.0), livyRootStart)

        // Fallback when no anchor matches: clamped chapter index + progression
        val fallback = AnchorSyncHelper.resolveCompanionTarget(
            sourceChapterFilename = "ch009.xhtml",
            sourceChapterIndex = 8,
            sourceAnchorId = "b9-c1",
            sourceProgression = 0.75,
            sourceRootAnchor = "b9",
            companionIndex = companionIndex,
            companionChapters = companionChapters,
        )
        assertEquals(CompanionTarget("ch002.xhtml", null, 0.75), fallback)
    }

    @Test
    fun anchorSyncHelper_extractsAnchorFromFragmentsOrCssSelector() {
        assertEquals("b1-c2-s3", AnchorSyncHelper.extractAnchorId(listOf("#b1-c2-s3")))
        assertEquals("b1-c2", AnchorSyncHelper.extractAnchorId(listOf("page=4", "cssSelector=section#b1 > div#b1-c2 > p:nth-child(2)")))
        assertEquals("s832", AnchorSyncHelper.extractAnchorId(emptyList(), cssSelector = "section#s832"))
        assertNull(AnchorSyncHelper.extractAnchorId(listOf("page=2"), cssSelector = "body > p:nth-child(1)"))
    }

    @Test
    fun selectionWordCleaner_trimsPunctuationAndTakesFirstToken() {
        assertEquals("Gallia", SelectionWordCleaner.clean("  “Gallia,” est  "))
        assertEquals("λόγος", SelectionWordCleaner.clean("λόγος·"))
        assertEquals("arma", SelectionWordCleaner.clean("(arma)"))
        assertEquals("", SelectionWordCleaner.clean("  ...  "))
        assertEquals("", SelectionWordCleaner.clean(null))
    }

    @Test
    fun readerFormatting_scalesFontFlattensTocAndFormatsPosition() {
        assertEquals(1.0, ReaderFormatting.fontSizeMultiplier(18), 0.001)
        assertEquals(12.0 / 18.0, ReaderFormatting.fontSizeMultiplier(8), 0.001)
        assertEquals(42.0 / 18.0, ReaderFormatting.fontSizeMultiplier(60), 0.001)

        val toc = listOf(
            ReaderTocItem(
                title = "Part I: Letters",
                href = "text/ch001.xhtml",
                depth = 0,
                children = listOf(
                    ReaderTocItem("Alphabet", "text/ch001.xhtml#s1", depth = 1),
                    ReaderTocItem("Vowels", "text/ch001.xhtml#s5", depth = 1),
                ),
            ),
            ReaderTocItem("Part II: Verbs", "text/ch002.xhtml", depth = 0),
        )
        assertEquals(4, ReaderFormatting.flattenToc(toc).size)
        assertEquals(listOf("Vowels"), ReaderFormatting.flattenToc(toc, "vow").map { it.title })

        assertEquals(
            "Page 3 of 120 · 25%",
            ReaderFormatting.formatPosition(
                ReaderLocation(href = "ch001.xhtml", position = 3, totalProgression = 0.256),
                totalPositions = 120,
            ),
        )
        assertEquals("", ReaderFormatting.formatPosition(null, 10))
        assertEquals("Page 1 of 100 · 0%", ReaderFormatting.formatProgressionPreview(0.0, 100))
        assertEquals("Page 50 of 100 · 50%", ReaderFormatting.formatProgressionPreview(0.5, 100))
        assertEquals("Page 100 of 100 · 100%", ReaderFormatting.formatProgressionPreview(1.0, 100))
        assertEquals("42%", ReaderFormatting.formatProgressionPreview(0.42, 0))
    }
}
