package com.ericmschmidt.classicsreader.utilities

/** Interface for converter that changes one orthography for another. */
interface ITextConverter {
    fun convertSourceToTargetCharacters(source: String?): String?
    fun convertTargetToSourceCharacters(target: String?): String?
    fun getLang(): String?
}
