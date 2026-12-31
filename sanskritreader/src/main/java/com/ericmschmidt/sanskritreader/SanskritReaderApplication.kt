package com.ericmschmidt.sanskritreader

import com.ericmschmidt.classicsreader.MyApplication
import com.ericmschmidt.sanskritreader.data.SanskritReaderLibrary
import com.ericmschmidt.sanskritreader.theme.SanskritReaderThemeObj
import com.ericmschmidt.sanskritreader.utilities.SanskritTextConverter

class SanskritReaderApplication : MyApplication(
    libraryFactory = ::SanskritReaderLibrary,
    themeColors = SanskritReaderThemeObj.lightScheme,
    converterFactory = ::SanskritTextConverter,
)
