package com.ericmschmidt.classicsreader.utilities

import com.ericmschmidt.classicsreader.MyApplication.Factory.applicationInstance
import com.ericmschmidt.classicsreader.logError
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import java.io.IOException
import java.io.InputStream

/** Shared helper functions for opening raw resources and driving XML pull parsers. */
val ns: String? = null // Why? Because we strip out the namespace when cleaning up resources.

private val MULTIPLE_WHITESPACE_REGEX = Regex("\\s\\s+")

fun getResourceStream(resourceID: Int): InputStream {
    val applicationInstance = applicationInstance()
    val context = applicationInstance.context
    return context.resources.openRawResource(resourceID)
}

@Throws(XmlPullParserException::class, IOException::class)
fun nextSection(parser: XmlPullParser, sectionTag: String?): Boolean {
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
        if (checkTag(sectionTag, parser, XmlPullParser.START_TAG)) {
            return true
        }
    }
    return false
}

// Check an XmlPullParser event against a tag name.
fun checkTag(tagName: String?, parser: XmlPullParser, xmlParserEvent: Int): Boolean {
    try {
        val currentTag = parser.name
        return currentTag != null && currentTag == tagName && parser.eventType == xmlParserEvent
    } catch (ex: Exception) {
        logError(message = "checkTag: ${ex.message}")
    }
    return false
}

// Instantiate an XML parser with the given stream.
@Throws(XmlPullParserException::class, IOException::class)
fun initParser(stream: InputStream?): XmlPullParser {
    val parserFactory = XmlPullParserFactory.newInstance()
    val parser = parserFactory.newPullParser()

    parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
    parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)

    parser.setInput(stream, null)

    return parser
}

// Removes extraneous characters from a line.
fun removeExtraneousCharacters(line: String): String {
    return line.replace(MULTIPLE_WHITESPACE_REGEX, " ")
}
