package com.telpirion.compose.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionaryHtmlTextTest {

    @Test
    fun formatsDictionaryHtmlTagsAndDecodesEntities() {
        val html = """<b class="orth">λόγος</b> <i>ὁ</i>, <span class="etym">λέγω</span> <div class="sense"><b class="sn">I.</b> <span class="tr">word &amp; speech</span>, &#x27;reason&#39; <span class="usg">Hom.</span></div> <div class="sense"><b class="sn">II.</b> <span class="grc">λόγον</span><br />line two</div>"""
        val styled = formatDictionaryHtml(
            html = html,
            primaryColor = Color.Blue.value,
            secondaryColor = Color.Green.value,
            mutedColor = Color.Gray.value,
        )
        val text = styled.text
        assertTrue(text.contains("λόγος ὁ, λέγω"))
        assertTrue(text.contains("I. word & speech, 'reason' Hom."))
        assertTrue(text.contains("II. λόγον\nline two"))
        assertFalse(text.contains("<"))
        assertFalse(text.contains("&amp;"))
        assertFalse(text.contains("&#x27;"))
        assertTrue(styled.spanStyles.isNotEmpty())
    }

    @Test
    fun decodesEntitiesAndSurvivesUnclosedTags() {
        assertEquals("a < b & c > \"d\" 'e'", decodeHtmlEntities("a &lt; b &amp; c &gt; &quot;d&quot; &apos;e&#x27;"))
        val styled = formatDictionaryHtml(
            html = "<b>unclosed <i>text",
            primaryColor = Color.Blue.value,
            secondaryColor = Color.Green.value,
            mutedColor = Color.Gray.value,
        )
        assertEquals("unclosed text", styled.text)
    }
}
