package com.ericmschmidt.classicsreader.info

import android.content.Context
import java.io.BufferedReader

/** Loads the Markdown help document bundled with `:info`. */
object HelpContentLoader {
    fun buildHelpString(context: Context): String {
        return context.resources
            .openRawResource(R.raw.help)
            .bufferedReader()
            .use(BufferedReader::readText)
    }
}
