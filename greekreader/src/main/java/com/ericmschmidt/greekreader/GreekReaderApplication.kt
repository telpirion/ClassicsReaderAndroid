package com.ericmschmidt.greekreader

import com.ericmschmidt.classicsreader.MyApplication
import com.ericmschmidt.greekreader.data.GreekReaderLibrary
import com.ericmschmidt.greekreader.theme.GreekReaderThemeObj
import com.ericmschmidt.greekreader.utilities.TextConverter

class GreekReaderApplication : MyApplication(
    libraryFactory = ::GreekReaderLibrary,
    themeColors = GreekReaderThemeObj.lightScheme,
    converterFactory = ::TextConverter,
)
