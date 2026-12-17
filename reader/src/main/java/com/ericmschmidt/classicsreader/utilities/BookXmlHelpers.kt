package com.ericmschmidt.classicsreader.utilities

import com.ericmschmidt.classicsreader.data.Book
import com.ericmschmidt.classicsreader.logError
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream

/**
 * Legacy XML work parser helpers (scheduled for removal once all works move to EPUB 3).
 */
data object ResourceConstants {
    const val BOOK_TAG: String = "div1"
    const val LINE_TAG: String = "p"
}

// Determine how many books are contained in the work.
@Throws(XmlPullParserException::class, IOException::class)
fun countSections(parser: XmlPullParser, sectionTag: String?): Int {
    var count = 0
    try {
        while (nextSection(parser, sectionTag)) {
            count++
        }
    } catch (ex: Exception) {
        logError(ex.message)
    }
    return count
}

// Get the lines of the section out of the text.
@Throws(XmlPullParserException::class, IOException::class)
fun parseLines(
    parser: XmlPullParser,
    id: Int,
    sectionTag: String?,
    lineTag: String?,
): Book {
    val book = Book(id)
    parser.require(XmlPullParser.START_TAG, ns, sectionTag)

    while (!checkTag(sectionTag, parser, XmlPullParser.END_TAG)) {
        parser.next()

        if (checkTag(lineTag, parser, XmlPullParser.START_TAG)) {
            book.addLines(getLine(parser, lineTag))
        }
    }

    return book
}

// Get all of the text out of the current line.
// This assumes that there aren't nested line tags within line tags.
@Throws(XmlPullParserException::class, IOException::class)
fun getLine(parser: XmlPullParser, lineTag: String?): String {
    val line = StringBuilder()
    parser.require(XmlPullParser.START_TAG, ns, lineTag)

    while (!checkTag(lineTag, parser, XmlPullParser.END_TAG)) {
        parser.next()

        if (parser.eventType == XmlPullParser.TEXT) {
            line.append(removeExtraneousCharacters(parser.text))
        }
    }

    return line.toString()
}

/**
 * Gets the number of books in this work.
 */
@Throws(XmlPullParserException::class, IOException::class)
fun getBookCount(stream: InputStream): Int {
    var bookCount = 0

    try {
        val parser = initParser(stream)
        bookCount = countSections(parser, ResourceConstants.BOOK_TAG)
    } catch (ex: Exception) {
        logError(ex.message)
    } finally {
        stream.close()
    }
    return bookCount
}

/**
 * Gets the specified book from the XML resource.
 */
@Throws(XmlPullParserException::class, IOException::class)
fun getBook(bookIndex: Int, stream: InputStream): Book? {
    var bookToGet: Book? = null
    var count = 0

    try {
        val parser = initParser(stream)

        while (nextSection(parser, ResourceConstants.BOOK_TAG)) {
            if (count == bookIndex) {
                break
            } else {
                count++
            }
        }

        bookToGet = parseLines(
            parser,
            bookIndex,
            ResourceConstants.BOOK_TAG,
            ResourceConstants.LINE_TAG,
        )
    } catch (ex: Exception) {
        logError(ex.message)
    } finally {
        stream.close()
    }
    return bookToGet
}
