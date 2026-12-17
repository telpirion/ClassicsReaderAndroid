package com.ericmschmidt.greekreader.utilities

import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.Normalizer

class TextConverterTest {

    private val converter = TextConverter(
        mapOf(
            "a/" to "\u03ac",
            "*(/h" to "\u1f2d",
            "o/" to "\u03cc",
            "a(/|" to "\u1f85",
        ),
    )

    @Test
    fun handlesNullEmptySingleSigmaAndLeadingDiacriticsWithoutCrashing() {
        assertEquals("", converter.convertSourceToTargetCharacters(null))
        assertEquals("", converter.convertSourceToTargetCharacters(""))
        assertEquals("ς", converter.convertSourceToTargetCharacters("s"))
        assertEquals("ς", converter.convertSourceToTargetCharacters("σ"))
        assertEquals("σ-", converter.convertSourceToTargetCharacters("s-"))
        assertEquals("σ-", converter.convertSourceToTargetCharacters("σ-"))
        assertEquals("/", converter.convertSourceToTargetCharacters("/"))
        assertEquals("*", converter.convertSourceToTargetCharacters("*"))
        assertEquals("*/", converter.convertSourceToTargetCharacters("*/"))
    }

    @Test
    fun convertsBetaCodeToSingleCodepointNfcAndHandlesBothCapitalOrders() {
        assertEquals("λόγος", converter.convertSourceToTargetCharacters("lo/gos"))
        assertEquals("λόγος.", converter.convertSourceToTargetCharacters("lo/gos."))
        assertEquals("ἁμός1", converter.convertSourceToTargetCharacters("a(mo/s1"))
        assertEquals("δυσ-", converter.convertSourceToTargetCharacters("dus-"))
        assertEquals("δύσ-", converter.convertSourceToTargetCharacters("du/s-"))
        assertEquals("θεοῖσιν·", converter.convertSourceToTargetCharacters("qeoi=sin:"))
        assertEquals("δ’", converter.convertSourceToTargetCharacters("d'"))

        // Both Perseus *(/h and alternate *h(/ map to U+1F2D (Ἥ).
        assertEquals("\u1f2d", converter.convertSourceToTargetCharacters("*(/h"))
        assertEquals("\u1f2d", converter.convertSourceToTargetCharacters("*h(/"))
        assertEquals("\u1f25", converter.convertSourceToTargetCharacters("h(/"))
        assertEquals(1, converter.convertSourceToTargetCharacters("h(/").length)

        // Bare acute normalizes to NFC tonos (U+03AC), not oxia (U+1F71).
        val alpha = converter.convertSourceToTargetCharacters("a/")
        assertEquals("\u03ac", alpha)
        assertEquals(Normalizer.normalize(alpha, Normalizer.Form.NFC), alpha)
    }

    @Test
    fun revertsUnicodeGreekIncludingOxiaAndFinalSigma() {
        assertEquals("", converter.convertTargetToSourceCharacters(null))
        assertEquals("lo/gos", converter.convertTargetToSourceCharacters("λόγος"))
        // Greek Extended oxia (U+1F79) normalizes to tonos (U+03CC) before lookup.
        assertEquals("lo/gos", converter.convertTargetToSourceCharacters("λ\u1f79γος"))
        assertEquals("s", converter.convertTargetToSourceCharacters("ς"))
        assertEquals("*(/h", converter.convertTargetToSourceCharacters("\u1f2d"))
    }
}
