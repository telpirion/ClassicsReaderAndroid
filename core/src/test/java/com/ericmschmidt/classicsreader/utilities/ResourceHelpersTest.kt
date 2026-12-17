package com.ericmschmidt.classicsreader.utilities

import org.junit.Assert.assertEquals
import org.junit.Test

class ResourceHelpersTest {

    @Test
    fun removeExtraneousCharacters() {
        val startingString = "This  is   a    test."
        val expectedString = "This is a test."
        val actualString = removeExtraneousCharacters(startingString)
        assertEquals(expectedString, actualString)
    }
}
