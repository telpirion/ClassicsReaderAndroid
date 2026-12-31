package com.ericmschmidt.classicsreader

import android.app.Application
import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.text.font.FontFamily
import com.ericmschmidt.classicsreader.data.Library
import com.ericmschmidt.classicsreader.utilities.ITextConverter

/**
 * Base Application holding the lazily constructed language library, theme scheme,
 * optional text converter, and optional script font supplied by each language flavor.
 */
open class MyApplication(
    libraryFactory: () -> Library,
    val themeColors: ColorScheme,
    converterFactory: (() -> ITextConverter)? = null,
    fontFamilyFactory: (() -> FontFamily?)? = null,
) : Application() {

    /**
     * Lazy accessor snapshot so callers reading only [context] (for example `getResourceStream()`
     * inside `TextConverter`'s constructor) never re-enter [library] or [converter] initialization.
     */
    class ApplicationInstance internal constructor(
        val context: Context,
        private val libraryProvider: () -> Library,
        val isNonRomanChar: Boolean,
        private val converterProvider: () -> ITextConverter?,
    ) {
        constructor(
            context: Context,
            library: Library,
            isNonRomanChar: Boolean,
            textConverter: ITextConverter?,
        ) : this(context, { library }, isNonRomanChar, { textConverter })

        val library: Library get() = libraryProvider()
        val textConverter: ITextConverter? get() = converterProvider()
    }

    val library: Library by lazy(libraryFactory)
    val isNonRomanChar: Boolean = converterFactory != null
    val converter: ITextConverter? by lazy { converterFactory?.invoke() }
    val customFontFamily: FontFamily? by lazy { fontFamilyFactory?.invoke() }

    init {
        instance = this
    }

    companion object Factory {
        lateinit var instance: MyApplication
            private set

        fun applicationInstance(): ApplicationInstance = ApplicationInstance(
            context = instance,
            libraryProvider = { instance.library },
            isNonRomanChar = instance.isNonRomanChar,
            converterProvider = { instance.converter },
        )
    }
}
