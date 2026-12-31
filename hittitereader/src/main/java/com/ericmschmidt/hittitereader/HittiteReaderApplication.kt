package com.ericmschmidt.hittitereader

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.ericmschmidt.classicsreader.MyApplication
import com.ericmschmidt.hittitereader.data.HittiteReaderLibrary
import com.ericmschmidt.hittitereader.theme.HittiteReaderThemeObj
import com.ericmschmidt.hittitereader.utilities.HittiteTextConverter

class HittiteReaderApplication : MyApplication(
    libraryFactory = ::HittiteReaderLibrary,
    themeColors = HittiteReaderThemeObj.lightScheme,
    converterFactory = ::HittiteTextConverter,
    fontFamilyFactory = { FontFamily(Font(R.font.noto_sans_cuneiform)) },
)
