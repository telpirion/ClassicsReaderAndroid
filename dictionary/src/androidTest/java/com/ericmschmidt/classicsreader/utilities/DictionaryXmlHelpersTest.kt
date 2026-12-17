package com.ericmschmidt.classicsreader.utilities

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DictionaryXmlHelpersTest {

    private val sampleDictionaryXml = """<?xml version="1.0"?>
        <work><text><body><div0 n="A">
        <entry id="n2" type="main" key="abactus">
            <form><orth extent="full" lang="la">abactus</orth></form>
            <sense id="n2.0"><trans><tr>driven away, driven off</tr></trans></sense>
        </entry>
        </div0></body></text></work>
    """.trimIndent()

    @Test
    fun getEntry() {
        val entry = getEntry(sampleDictionaryXml.byteInputStream(), "abactus", null)
        assertNotNull(entry)
        assertTrue(entry.contains("driven away, driven off"))
    }
}
