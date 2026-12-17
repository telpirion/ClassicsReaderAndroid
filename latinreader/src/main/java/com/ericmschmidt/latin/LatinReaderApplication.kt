package com.ericmschmidt.latin

import com.ericmschmidt.classicsreader.MyApplication
import com.ericmschmidt.latin.data.LatinReaderLibrary
import com.ericmschmidt.latin.theme.LatinReaderThemeObj

class LatinReaderApplication : MyApplication(
    libraryFactory = ::LatinReaderLibrary,
    themeColors = LatinReaderThemeObj.lightScheme,
)
