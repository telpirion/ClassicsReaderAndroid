package com.ericmschmidt.classicsreader.utilities

import com.ericmschmidt.classicsreader.logError
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream
import javax.xml.parsers.DocumentBuilderFactory

data object DictionaryResourceConstants {
    const val LINE_TAG = "entry"
    const val KEY_ATTRIBUTE = "key"
    const val LANG_ATTRIBUTE = "lang"
}

/**
 * Reads the list of dictionary entry headers from the XML resource.
 */
fun getEntryHeaders(stream: InputStream): ArrayList<String> {
    val headers = ArrayList<String>()
    try {
        stream.use {
            val factory = DocumentBuilderFactory.newInstance()
            val builder = factory.newDocumentBuilder()
            val dom = builder.parse(it)
            val list = dom.getElementsByTagName("entry")

            for (i in 0 until list.length) {
                headers.add(list.item(i).textContent)
            }
        }
    } catch (ex: Exception) {
        logError(ex.message)
    }
    return headers
}

fun getEntry(stream: InputStream, searchEntry: String, converter: ITextConverter?): String {
    var definition: String? = null
    try {
        stream.use {
            val parser = initParser(it)
            while (nextSection(parser, DictionaryResourceConstants.LINE_TAG)) {
                parser.require(XmlPullParser.START_TAG, ns, DictionaryResourceConstants.LINE_TAG)
                val keyAttributeValue = parser.getAttributeValue(ns, DictionaryResourceConstants.KEY_ATTRIBUTE)
                if (keyAttributeValue != null && searchEntry == keyAttributeValue) {
                    break
                }
            }
            definition = getDictionaryLine(parser, DictionaryResourceConstants.LINE_TAG, converter)
        }
    } catch (ex: Exception) {
        logError(ex.message)
    }
    return removeExtraneousCharacters(definition as String)
}

@Throws(XmlPullParserException::class, IOException::class)
fun getDictionaryLine(
    parser: XmlPullParser,
    lineTag: String,
    converter: ITextConverter?,
): String {
    val line = StringBuilder()
    var isNonLatin = false
    parser.require(XmlPullParser.START_TAG, ns, lineTag)
    while (!checkTag(lineTag, parser, XmlPullParser.END_TAG)) {
        parser.next()
        if (parser.eventType == XmlPullParser.START_TAG && hasAttribute(parser)) {
            isNonLatin = true
        }
        if (parser.eventType == XmlPullParser.TEXT) {
            val currentSubLine = if (isNonLatin) {
                converter?.convertSourceToTargetCharacters(parser.text)
            } else {
                parser.text
            }!!
            line.append(removeExtraneousCharacters(currentSubLine))
            isNonLatin = false
        }
    }
    return line.toString()
}

private fun hasAttribute(parser: XmlPullParser): Boolean {
    val attributeValue = parser.getAttributeValue(ns, DictionaryResourceConstants.LANG_ATTRIBUTE)
    return attributeValue != null && attributeValue == DictionaryResourceConstants.LANG_ATTRIBUTE
}
