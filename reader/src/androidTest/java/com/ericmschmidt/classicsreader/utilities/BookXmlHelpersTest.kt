package com.ericmschmidt.classicsreader.utilities

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ericmschmidt.classicsreader.xmlString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BookXmlHelpersTest {

    @Test
    fun getBook() {
        val inputStream = xmlString.byteInputStream()
        val book = getBook(1, inputStream)
        assertNotNull(book)
        assertEquals(1, book!!.getLineCount())
        assertEquals("this is a line in the second book", book.getLine(0))
    }

    @Test
    fun getBookCount() {
        val inputStream = xmlString.byteInputStream()
        val bookCount = getBookCount(inputStream)
        assertEquals(3, bookCount)
    }
}
